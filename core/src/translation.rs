use serde::{Deserialize, Serialize};

use crate::error::{CoreError, Result};
use crate::providers::ChatMessage;

pub const MAX_BATCH_CHARS: usize = 4_000;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TranslationRequest {
    pub text: String,
    #[serde(default)]
    pub source_language: Option<String>,
    pub target_language: String,
}

pub fn build_messages(request: &TranslationRequest) -> Result<Vec<ChatMessage>> {
    let text = request.text.trim();
    if text.is_empty() {
        return Err(CoreError::Invalid("nothing to translate".into()));
    }
    let target = request.target_language.trim();
    if target.is_empty() {
        return Err(CoreError::Invalid("target language is required".into()));
    }
    let source = request
        .source_language
        .as_deref()
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("auto-detect");
    let system = format!(
        "You are a translation engine. Translate the user's text from {source} into {target}. \
         Preserve meaning, tone, formatting and line breaks. Do not add explanations, notes or quotes. \
         Return only the translated text. Keep names, code and URLs unchanged."
    );
    Ok(vec![
        ChatMessage::new("system", system),
        ChatMessage::new("user", text),
    ])
}

/// Remove wrapping code fences or quotes some models add around translations.
pub fn clean_response(text: &str) -> String {
    let trimmed = text.trim();
    let without_fence = if trimmed.starts_with("```") {
        let inner = trimmed.trim_start_matches("```");
        let inner = inner.strip_prefix("markdown").unwrap_or(inner);
        inner.trim_start_matches(|c: char| c.is_alphabetic()).trim()
    } else {
        trimmed
    };
    let without_fence = without_fence.strip_suffix("```").unwrap_or(without_fence).trim();
    let unquoted = if without_fence.len() > 2
        && ((without_fence.starts_with('"') && without_fence.ends_with('"'))
            || (without_fence.starts_with('“') && without_fence.ends_with('”')))
    {
        &without_fence[1..without_fence.len() - 1]
    } else {
        without_fence
    };
    unquoted.trim().to_string()
}

/// Split long text on line boundaries so each batch fits the model's budget.
pub fn split_batches(text: &str, max_chars: usize) -> Vec<String> {
    let max = max_chars.max(200);
    if text.chars().count() <= max {
        return vec![text.to_string()];
    }
    let mut batches = Vec::new();
    let mut current = String::new();
    for line in text.lines() {
        if !current.is_empty() && current.chars().count() + line.chars().count() + 1 > max {
            batches.push(current.trim_end().to_string());
            current = String::new();
        }
        if line.chars().count() > max {
            for chunk in line.chars().collect::<Vec<_>>().chunks(max) {
                if !current.is_empty() {
                    batches.push(current.trim_end().to_string());
                    current = String::new();
                }
                batches.push(chunk.iter().collect());
            }
            continue;
        }
        current.push_str(line);
        current.push('\n');
    }
    if !current.trim().is_empty() {
        batches.push(current.trim_end().to_string());
    }
    batches
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn builds_system_and_user_messages() {
        let messages = build_messages(&TranslationRequest {
            text: "Halo dunia".into(),
            source_language: Some("Indonesian".into()),
            target_language: "English".into(),
        })
        .unwrap();
        assert_eq!(messages.len(), 2);
        assert!(messages[0].content.contains("into English"));
        assert_eq!(messages[1].content, "Halo dunia");
    }

    #[test]
    fn rejects_blank_input() {
        assert!(build_messages(&TranslationRequest {
            text: "  ".into(),
            source_language: None,
            target_language: "English".into(),
        })
        .is_err());
    }

    #[test]
    fn cleans_fences_and_quotes() {
        assert_eq!(clean_response("```\nHello\n```"), "Hello");
        assert_eq!(clean_response("\"Hello there\""), "Hello there");
        assert_eq!(clean_response("Hello"), "Hello");
    }

    #[test]
    fn splits_long_text_without_losing_lines() {
        let text = (0..50).map(|i| format!("line {i}")).collect::<Vec<_>>().join("\n");
        let batches = split_batches(&text, 200);
        assert!(batches.len() > 1);
        assert!(batches.iter().all(|b| b.chars().count() <= 200));
        let rejoined = batches.join("\n");
        assert_eq!(rejoined.lines().count(), 50);
    }
}
