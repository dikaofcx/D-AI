use std::collections::BTreeMap;

use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::error::{CoreError, Result};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChatMessage {
    pub role: String,
    pub content: String,
    #[serde(default)]
    pub images: Vec<String>,
}

impl ChatMessage {
    pub fn new(role: &str, content: impl Into<String>) -> Self {
        ChatMessage {
            role: role.to_string(),
            content: content.into(),
            images: Vec::new(),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ProviderKind {
    OpenAi,
    Anthropic,
    Gemini,
    OpenRouter,
    OpenAiCompatible,
    Custom,
    Local,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProviderConfig {
    pub id: String,
    pub kind: ProviderKind,
    pub display_name: String,
    pub base_url: String,
    #[serde(default)]
    pub endpoint_path: Option<String>,
    #[serde(default)]
    pub headers: BTreeMap<String, String>,
    #[serde(default = "default_timeout")]
    pub timeout_ms: u64,
    #[serde(default)]
    pub streaming: bool,
    #[serde(default = "default_true")]
    pub enabled: bool,
}

fn default_timeout() -> u64 {
    60_000
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModelConfig {
    pub id: String,
    pub provider_id: String,
    pub display_name: String,
    #[serde(default)]
    pub vision: bool,
    #[serde(default)]
    pub tool_calling: bool,
    #[serde(default)]
    pub context_window: Option<u32>,
    #[serde(default)]
    pub default_category: Option<String>,
    #[serde(default = "default_true")]
    pub enabled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProviderRequest {
    pub method: String,
    pub url: String,
    pub headers: BTreeMap<String, String>,
    pub body: Value,
    pub timeout_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ParsedResponse {
    pub text: String,
    pub model: String,
    pub finish_reason: Option<String>,
    pub usage: Option<Value>,
}

fn join_url(base: &str, path: &str) -> String {
    let base = base.trim().trim_end_matches('/');
    if path.starts_with("http://") || path.starts_with("https://") {
        return path.to_string();
    }
    if path.is_empty() {
        base.to_string()
    } else {
        format!("{}/{}", base, path.trim_start_matches('/'))
    }
}

fn split_data_url(url: &str) -> (String, String) {
    if let Some(rest) = url.strip_prefix("data:") {
        if let Some((mime, data)) = rest.split_once(";base64,") {
            return (mime.to_string(), data.to_string());
        }
    }
    ("image/jpeg".to_string(), url.to_string())
}

fn validate_base(provider: &ProviderConfig) -> Result<()> {
    if !provider.enabled {
        return Err(CoreError::Provider(format!("provider {} is disabled", provider.display_name)));
    }
    let base = provider.base_url.trim();
    if !(base.starts_with("https://") || base.starts_with("http://")) {
        return Err(CoreError::Invalid("base URL must start with http:// or https://".into()));
    }
    Ok(())
}

pub fn build_request(
    provider: &ProviderConfig,
    model: &ModelConfig,
    messages: &[ChatMessage],
    api_key: &str,
) -> Result<ProviderRequest> {
    validate_base(provider)?;
    if model.provider_id != provider.id {
        return Err(CoreError::Invalid("model does not belong to this provider".into()));
    }
    if messages.is_empty() {
        return Err(CoreError::Invalid("at least one message is required".into()));
    }

    let mut headers: BTreeMap<String, String> = provider.headers.clone();
    headers.insert("Content-Type".into(), "application/json".into());
    let key = api_key.trim();
    let path = provider.endpoint_path.clone().unwrap_or_default();

    match provider.kind {
        ProviderKind::Anthropic => {
            let path = if path.is_empty() { "/v1/messages".to_string() } else { path };
            if !key.is_empty() {
                headers.insert("x-api-key".into(), key.to_string());
            }
            headers.insert("anthropic-version".into(), "2023-06-01".into());
            let system: String = messages
                .iter()
                .filter(|m| m.role == "system")
                .map(|m| m.content.clone())
                .collect::<Vec<_>>()
                .join("\n\n");
            let converted: Vec<Value> = messages
                .iter()
                .filter(|m| m.role != "system")
                .map(|m| {
                    let mut blocks = vec![json!({"type": "text", "text": m.content})];
                    for image in &m.images {
                        let (mime, data) = split_data_url(image);
                        blocks.push(json!({
                            "type": "image",
                            "source": {"type": "base64", "media_type": mime, "data": data}
                        }));
                    }
                    json!({"role": if m.role == "assistant" { "assistant" } else { "user" }, "content": blocks})
                })
                .collect();
            let mut body = json!({
                "model": model.id,
                "max_tokens": 2048,
                "temperature": 0,
                "messages": converted,
            });
            if !system.is_empty() {
                body["system"] = json!(system);
            }
            Ok(ProviderRequest {
                method: "POST".into(),
                url: join_url(&provider.base_url, &path),
                headers,
                body,
                timeout_ms: provider.timeout_ms,
            })
        }
        ProviderKind::Gemini => {
            let path = if path.is_empty() {
                format!("/v1beta/models/{}:generateContent", model.id)
            } else {
                path
            };
            let mut url = join_url(&provider.base_url, &path);
            if !key.is_empty() {
                url.push_str(if url.contains('?') { "&key=" } else { "?key=" });
                url.push_str(key);
            }
            let system: String = messages
                .iter()
                .filter(|m| m.role == "system")
                .map(|m| m.content.clone())
                .collect::<Vec<_>>()
                .join("\n\n");
            let contents: Vec<Value> = messages
                .iter()
                .filter(|m| m.role != "system")
                .map(|m| {
                    let mut parts = vec![json!({"text": m.content})];
                    for image in &m.images {
                        let (mime, data) = split_data_url(image);
                        parts.push(json!({"inline_data": {"mime_type": mime, "data": data}}));
                    }
                    json!({"role": if m.role == "assistant" { "model" } else { "user" }, "parts": parts})
                })
                .collect();
            let mut body = json!({"contents": contents, "generationConfig": {"temperature": 0}});
            if !system.is_empty() {
                body["systemInstruction"] = json!({"parts": [{"text": system}]});
            }
            Ok(ProviderRequest {
                method: "POST".into(),
                url,
                headers,
                body,
                timeout_ms: provider.timeout_ms,
            })
        }
        _ => {
            let path = if path.is_empty() { "/chat/completions".to_string() } else { path };
            if !key.is_empty() {
                headers.insert("Authorization".into(), format!("Bearer {key}"));
            }
            let converted: Vec<Value> = messages
                .iter()
                .map(|m| {
                    if m.images.is_empty() {
                        json!({"role": m.role, "content": m.content})
                    } else {
                        let mut parts = vec![json!({"type": "text", "text": m.content})];
                        for image in &m.images {
                            parts.push(json!({"type": "image_url", "image_url": {"url": image}}));
                        }
                        json!({"role": m.role, "content": parts})
                    }
                })
                .collect();
            let body = json!({
                "model": model.id,
                "messages": converted,
                "temperature": 0,
                "stream": false,
            });
            Ok(ProviderRequest {
                method: "POST".into(),
                url: join_url(&provider.base_url, &path),
                headers,
                body,
                timeout_ms: provider.timeout_ms,
            })
        }
    }
}

fn content_to_text(content: &Value) -> String {
    match content {
        Value::String(s) => s.clone(),
        Value::Array(parts) => parts
            .iter()
            .filter_map(|part| {
                part.get("text")
                    .and_then(Value::as_str)
                    .map(str::to_string)
            })
            .collect::<Vec<_>>()
            .join("\n"),
        _ => String::new(),
    }
}

pub fn parse_response(provider: &ProviderConfig, body: &Value) -> Result<ParsedResponse> {
    match provider.kind {
        ProviderKind::Anthropic => {
            let blocks = body
                .get("content")
                .and_then(Value::as_array)
                .ok_or_else(|| CoreError::Provider("response has no content blocks".into()))?;
            let text = blocks
                .iter()
                .filter(|block| block.get("type").and_then(Value::as_str) == Some("text"))
                .filter_map(|block| block.get("text").and_then(Value::as_str))
                .collect::<Vec<_>>()
                .join("\n");
            if text.trim().is_empty() {
                return Err(CoreError::Provider("model returned an empty reply".into()));
            }
            Ok(ParsedResponse {
                text,
                model: body
                    .get("model")
                    .and_then(Value::as_str)
                    .unwrap_or_default()
                    .to_string(),
                finish_reason: body.get("stop_reason").and_then(Value::as_str).map(str::to_string),
                usage: body.get("usage").cloned(),
            })
        }
        ProviderKind::Gemini => {
            let candidate = body
                .get("candidates")
                .and_then(Value::as_array)
                .and_then(|c| c.first())
                .ok_or_else(|| CoreError::Provider("response has no candidates".into()))?;
            let text = candidate
                .get("content")
                .and_then(|c| c.get("parts"))
                .and_then(Value::as_array)
                .map(|parts| {
                    parts
                        .iter()
                        .filter_map(|p| p.get("text").and_then(Value::as_str))
                        .collect::<Vec<_>>()
                        .join("")
                })
                .unwrap_or_default();
            if text.trim().is_empty() {
                return Err(CoreError::Provider("model returned an empty reply".into()));
            }
            Ok(ParsedResponse {
                text,
                model: body
                    .get("modelVersion")
                    .and_then(Value::as_str)
                    .unwrap_or_default()
                    .to_string(),
                finish_reason: candidate
                    .get("finishReason")
                    .and_then(Value::as_str)
                    .map(str::to_string),
                usage: body.get("usageMetadata").cloned(),
            })
        }
        _ => {
            let choice = body
                .get("choices")
                .and_then(Value::as_array)
                .and_then(|c| c.first())
                .ok_or_else(|| CoreError::Provider("response has no choices".into()))?;
            let text = choice
                .get("message")
                .and_then(|m| m.get("content"))
                .map(content_to_text)
                .or_else(|| choice.get("text").and_then(Value::as_str).map(str::to_string))
                .unwrap_or_default();
            if text.trim().is_empty() {
                return Err(CoreError::Provider("model returned an empty reply".into()));
            }
            Ok(ParsedResponse {
                text,
                model: body
                    .get("model")
                    .and_then(Value::as_str)
                    .unwrap_or_default()
                    .to_string(),
                finish_reason: choice
                    .get("finish_reason")
                    .and_then(Value::as_str)
                    .map(str::to_string),
                usage: body.get("usage").cloned(),
            })
        }
    }
}

pub fn build_test_request(provider: &ProviderConfig, model: &ModelConfig, api_key: &str) -> Result<ProviderRequest> {
    build_request(
        provider,
        model,
        &[ChatMessage::new("user", "Reply with the single word: ok")],
        api_key,
    )
}

/// Pick the best enabled model for a task category: prefer a model explicitly
/// tagged for the category, then capability, then context window.
pub fn select_model(models: &[ModelConfig], category: &str, needs_vision: bool) -> Option<ModelConfig> {
    let mut candidates: Vec<&ModelConfig> = models
        .iter()
        .filter(|m| m.enabled && (!needs_vision || m.vision))
        .collect();
    if candidates.is_empty() {
        return None;
    }
    candidates.sort_by(|a, b| {
        let a_tagged = a.default_category.as_deref() == Some(category);
        let b_tagged = b.default_category.as_deref() == Some(category);
        b_tagged
            .cmp(&a_tagged)
            .then_with(|| b.tool_calling.cmp(&a.tool_calling))
            .then_with(|| b.vision.cmp(&a.vision))
            .then_with(|| b.context_window.unwrap_or(0).cmp(&a.context_window.unwrap_or(0)))
    });
    candidates.first().map(|m| (*m).clone())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn provider(kind: ProviderKind, base: &str) -> ProviderConfig {
        ProviderConfig {
            id: "p1".into(),
            kind,
            display_name: "test".into(),
            base_url: base.into(),
            endpoint_path: None,
            headers: BTreeMap::new(),
            timeout_ms: 1000,
            streaming: false,
            enabled: true,
        }
    }

    fn model(id: &str) -> ModelConfig {
        ModelConfig {
            id: id.into(),
            provider_id: "p1".into(),
            display_name: id.into(),
            vision: true,
            tool_calling: false,
            context_window: Some(128_000),
            default_category: None,
            enabled: true,
        }
    }

    #[test]
    fn openai_request_has_bearer_token_and_json_body() {
        let request = build_request(
            &provider(ProviderKind::OpenAi, "https://api.openai.com/v1/"),
            &model("gpt-4o-mini"),
            &[ChatMessage::new("user", "hi")],
            "sk-test",
        )
        .unwrap();
        assert_eq!(request.url, "https://api.openai.com/v1/chat/completions");
        assert_eq!(request.headers.get("Authorization").unwrap(), "Bearer sk-test");
        assert_eq!(request.body["model"], "gpt-4o-mini");
    }

    #[test]
    fn anthropic_request_uses_api_key_header_and_system_field() {
        let request = build_request(
            &provider(ProviderKind::Anthropic, "https://api.anthropic.com"),
            &model("claude-3-5-sonnet-latest"),
            &[ChatMessage::new("system", "be brief"), ChatMessage::new("user", "hi")],
            "sk-ant",
        )
        .unwrap();
        assert_eq!(request.url, "https://api.anthropic.com/v1/messages");
        assert_eq!(request.headers.get("x-api-key").unwrap(), "sk-ant");
        assert!(request.headers.get("Authorization").is_none());
        assert_eq!(request.body["system"], "be brief");
    }

    #[test]
    fn gemini_request_uses_key_query_and_model_path() {
        let request = build_request(
            &provider(ProviderKind::Gemini, "https://generativelanguage.googleapis.com"),
            &model("gemini-1.5-flash"),
            &[ChatMessage::new("user", "hi")],
            "key-1",
        )
        .unwrap();
        assert!(request.url.ends_with("/v1beta/models/gemini-1.5-flash:generateContent?key=key-1"));
        assert!(request.headers.get("Authorization").is_none());
    }

    #[test]
    fn image_messages_become_multimodal_parts() {
        let mut message = ChatMessage::new("user", "what is this?");
        message.images.push("data:image/png;base64,AAAA".into());
        let request = build_request(
            &provider(ProviderKind::OpenAiCompatible, "https://example.com/v1"),
            &model("m"),
            &[message],
            "k",
        )
        .unwrap();
        assert_eq!(request.body["messages"][0]["content"][1]["type"], "image_url");
    }

    #[test]
    fn parses_openai_response() {
        let body = json!({"choices": [{"message": {"content": "ok"}, "finish_reason": "stop"}], "model": "m"});
        let parsed = parse_response(&provider(ProviderKind::OpenAi, "https://x"), &body).unwrap();
        assert_eq!(parsed.text, "ok");
        assert_eq!(parsed.finish_reason.as_deref(), Some("stop"));
    }

    #[test]
    fn parses_anthropic_and_gemini_responses() {
        let body = json!({"content": [{"type": "text", "text": "hello"}], "stop_reason": "end_turn"});
        assert_eq!(
            parse_response(&provider(ProviderKind::Anthropic, "https://x"), &body)
                .unwrap()
                .text,
            "hello"
        );
        let body = json!({"candidates": [{"content": {"parts": [{"text": "hi"}]}, "finishReason": "STOP"}]});
        assert_eq!(
            parse_response(&provider(ProviderKind::Gemini, "https://x"), &body)
                .unwrap()
                .text,
            "hi"
        );
    }

    #[test]
    fn rejects_bad_scheme_and_disabled_provider() {
        assert!(build_request(&provider(ProviderKind::Custom, "file:///etc"), &model("m"), &[ChatMessage::new("user", "x")], "").is_err());
        let mut disabled = provider(ProviderKind::OpenAi, "https://x");
        disabled.enabled = false;
        assert!(build_request(&disabled, &model("m"), &[ChatMessage::new("user", "x")], "").is_err());
    }

    #[test]
    fn selects_tagged_vision_model() {
        let mut a = model("a");
        a.vision = false;
        let mut b = model("b");
        b.default_category = Some("vision".into());
        let chosen = select_model(&[a, b.clone()], "vision", true).unwrap();
        assert_eq!(chosen.id, "b");
        assert!(select_model(&[], "vision", false).is_none());
    }
}
