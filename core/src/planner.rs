use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

use crate::error::{CoreError, Result};
use crate::observation::{normalize, Capabilities, Observation};
use crate::protocol::{ActionKind, ActionSpec, AgentEvent, PlanStep, StepStatus, TaskState};

#[derive(Debug, Clone)]
pub struct PlanningRequest {
    pub system: String,
    pub user: String,
    pub output_format: String,
    pub tools: Value,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModelDecision {
    pub action: ActionSpec,
    #[serde(default)]
    pub expected_outcome: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub reasoning: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub summary: Option<String>,
}

pub fn tools() -> Value {
    json!([
        {"name": "observe", "description": "Re-read the current screen before acting."},
        {"name": "click", "description": "Click a clickable node by node id.", "fields": ["target"]},
        {"name": "click_text", "description": "Click the element showing exact visible text.", "fields": ["text"]},
        {"name": "set_text", "description": "Focus an editable field and type text into it.", "fields": ["target", "value"]},
        {"name": "scroll", "description": "Scroll the current screen.", "fields": ["direction"]},
        {"name": "back", "description": "Press the system back button."},
        {"name": "home", "description": "Go to the Android home screen."},
        {"name": "open_app", "description": "Launch an installed app by package name.", "fields": ["package_name"]},
        {"name": "open_url", "description": "Open a URL in the in-app browser.", "fields": ["url"]},
        {"name": "extract_page", "description": "Read the current browser page content as text."},
        {"name": "translate", "description": "Translate visible text into the target language.", "fields": ["language"]},
        {"name": "wait", "description": "Wait briefly for the screen to settle before observing again."},
        {"name": "ask_user", "description": "Stop and ask the user for missing information.", "fields": ["reason"]},
        {"name": "finish", "description": "Finish when the objective is verified complete.", "fields": ["summary"]},
        {"name": "fail", "description": "Give up with a truthful reason.", "fields": ["reason"]}
    ])
}

pub fn system_prompt() -> String {
    [
        "You are the planner inside D.A.I, an Android assistant that operates the screen through the user's enabled permissions.",
        "",
        "Rules:",
        "- Work one action at a time and only use the listed tools.",
        "- Ground every action in the observation. Never invent node ids or page content.",
        "- Never claim a result you did not verify on the next observation.",
        "- Do not bypass login, CAPTCHA, paywalls or app protections. If a step requires that, choose fail.",
        "- Prefer the fewest steps. Use observe again when the screen may have changed.",
        "- High-impact actions (send, buy, delete, post, call, change credentials) require user confirmation; propose them but explain why.",
        "- Reply with ONE JSON object and nothing else.",
        "",
        "Output contract:",
        "{\"action\": {\"type\": \"<tool>\", ...fields}, \"expected_outcome\": \"what must be visible after the action\", \"reasoning\": \"short why\"}",
        "When the objective is complete and verified: {\"action\": {\"type\": \"finish\", \"text\": \"summary of what was achieved\"}, \"expected_outcome\": \"\"}",
        "If it cannot be done: {\"action\": {\"type\": \"fail\", \"reason\": \"why\"}, \"expected_outcome\": \"\"}",
    ]
    .join("\n")
}

/// Builds the planning prompt and appends the user's stored memory so the
/// planner can honour remembered preferences without leaking them into the task.
pub fn build_prompt_with_memory(
    task: &TaskState,
    observation: &Observation,
    recent: &[AgentEvent],
    capabilities: &Capabilities,
    memories: &[String],
) -> PlanningRequest {
    let mut request = build_prompt(task, observation, recent, capabilities);
    if !memories.is_empty() {
        request.user.push_str("\nRelevant memory from earlier sessions (apply when it matters):\n");
        for memory in memories.iter().take(20) {
            request.user.push_str("- ");
            request.user.push_str(memory);
            request.user.push('\n');
        }
    }
    request
}

pub fn build_prompt(
    task: &TaskState,
    observation: &Observation,
    recent: &[AgentEvent],
    capabilities: &Capabilities,
) -> PlanningRequest {
    let mut lines = Vec::new();
    lines.push(format!("Objective: {}", task.objective));
    lines.push(format!("Original instruction: {}", task.instruction));
    lines.push(format!("Task status: {:?}", task.status));
    if let Some(err) = &task.last_error {
        lines.push(format!("Last error: {err}"));
    }
    lines.push(format!(
        "Available capabilities: accessibility={}, capture={}, overlay={}, internet={}",
        capabilities.accessibility, capabilities.capture, capabilities.overlay, capabilities.internet
    ));
    if let Some(pkg) = &observation.package_name {
        lines.push(format!(
            "Current app: {} ({})",
            pkg,
            observation.window_title.clone().unwrap_or_default()
        ));
    }
    lines.push(format!(
        "Screen {}x{}:",
        observation.display_width, observation.display_height
    ));
    for item in observation.texts.iter().take(120) {
        let mut line = String::from("- ");
        if let Some(id) = &item.node_id {
            line.push_str(&format!("[#{id}] "));
        }
        line.push('"');
        line.push_str(&item.text.replace('\n', " "));
        line.push('"');
        if item.clickable {
            line.push_str(" (clickable)");
        }
        if item.editable.unwrap_or(false) {
            line.push_str(" (editable)");
        }
        if let Some(bounds) = item.bounds {
            line.push_str(&format!(
                " at {},{},{}x{}",
                bounds.left,
                bounds.top,
                bounds.width(),
                bounds.height()
            ));
        }
        lines.push(line);
    }
    if !observation.limitations.is_empty() {
        lines.push(format!(
            "Observation limitations: {}",
            observation.limitations.join(", ")
        ));
    }
    if !recent.is_empty() {
        lines.push("Recent steps:".to_string());
        for event in recent.iter().rev().take(8).rev() {
            lines.push(format!("- {} {}", event.event_type, event.detail));
        }
    }
    let output_format = "Return exactly one JSON object matching the output contract.".to_string();
    PlanningRequest {
        system: system_prompt(),
        user: lines.join("\n"),
        output_format,
        tools: tools(),
    }
}

/// Extract the first balanced JSON object from model output. Handles fenced
/// blocks, leading prose, and nested braces inside strings.
pub fn extract_json_object(text: &str) -> Option<&str> {
    let bytes = text.as_bytes();
    let start = text.find('{')?;
    let mut depth = 0usize;
    let mut in_string = false;
    let mut escaped = false;
    for i in start..bytes.len() {
        let ch = bytes[i] as char;
        if in_string {
            if escaped {
                escaped = false;
            } else if ch == '\\' {
                escaped = true;
            } else if ch == '"' {
                in_string = false;
            }
            continue;
        }
        match ch {
            '"' => in_string = true,
            '{' => depth += 1,
            '}' => {
                depth -= 1;
                if depth == 0 {
                    return Some(&text[start..=i]);
                }
            }
            _ => {}
        }
    }
    None
}

pub fn parse_decision(text: &str) -> Result<ModelDecision> {
    let candidate = extract_json_object(text)
        .ok_or_else(|| CoreError::Invalid("model reply did not contain a JSON object".into()))?;
    let value: Value = serde_json::from_str(candidate)?;

    if let Some(done) = value.get("done").and_then(Value::as_bool) {
        if done {
            return Ok(ModelDecision {
                action: ActionSpec {
                    kind: ActionKind::Finish,
                    text: value.get("summary").and_then(Value::as_str).map(str::to_string),
                    ..Default::default()
                },
                expected_outcome: String::new(),
                reasoning: None,
                summary: value.get("summary").and_then(Value::as_str).map(str::to_string),
            });
        }
    }

    let action_value = value
        .get("action")
        .cloned()
        .unwrap_or_else(|| value.clone());
    let action: ActionSpec = serde_json::from_value(action_value)
        .map_err(|e| CoreError::Invalid(format!("unsupported action: {e}")))?;

    if action.kind == ActionKind::Fail && action.reason.as_deref().unwrap_or("").trim().is_empty() {
        return Err(CoreError::Invalid("fail action needs a reason".into()));
    }

    Ok(ModelDecision {
        expected_outcome: value
            .get("expected_outcome")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string(),
        reasoning: value.get("reasoning").and_then(Value::as_str).map(str::to_string),
        summary: value.get("summary").and_then(Value::as_str).map(str::to_string),
        action,
    })
}

pub fn derive_objective(instruction: &str) -> String {
    let trimmed = instruction.trim();
    let lowered = trimmed.to_lowercase();
    for prefix in ["tolong ", "please ", "bisa ", "coba "] {
        if lowered.starts_with(prefix) {
            return trimmed[prefix.len()..].trim().to_string();
        }
    }
    trimmed.to_string()
}

fn looks_like(instruction: &str, words: &[&str]) -> bool {
    let normalized = normalize(instruction);
    words.iter().any(|w| normalized.contains(w))
}

fn find_url(instruction: &str) -> Option<String> {
    instruction
        .split_whitespace()
        .find(|word| word.starts_with("http://") || word.starts_with("https://") || word.contains(".com") || word.contains(".id"))
        .map(|word| word.trim_matches(|c: char| c == ',' || c == '.').to_string())
}

/// Deterministic first plan shown before the model proposes individual steps.
/// It is a template of measurable steps, never a claim that they succeeded.
pub fn fallback_steps(instruction: &str) -> Vec<PlanStep> {
    let mut steps = Vec::new();
    steps.push(PlanStep {
        id: "step-observe".into(),
        index: 0,
        description: "Observe the current screen".into(),
        action: ActionSpec {
            kind: ActionKind::Observe,
            ..Default::default()
        },
        expected_outcome: "the visible screen text is available".into(),
        status: StepStatus::Pending,
        risk: Default::default(),
    });

    let second = if let Some(url) = find_url(instruction) {
        Some((
            "Open the requested page".to_string(),
            ActionSpec {
                kind: ActionKind::OpenUrl,
                url: Some(if url.contains("://") {
                    url
                } else {
                    format!("https://{url}")
                }),
                ..Default::default()
            },
            "the page is loaded in the browser".to_string(),
        ))
    } else if looks_like(instruction, &["translate", "terjemah"]) {
        Some((
            "Translate the visible text".to_string(),
            ActionSpec {
                kind: ActionKind::Translate,
                ..Default::default()
            },
            "translated text is shown".to_string(),
        ))
    } else if looks_like(instruction, &["summar", "ringkas", "baca", "read"]) {
        Some((
            "Read the visible content".to_string(),
            ActionSpec {
                kind: ActionKind::ExtractPage,
                ..Default::default()
            },
            "page text is extracted".to_string(),
        ))
    } else {
        None
    };

    if let Some((description, action, expected)) = second {
        steps.push(PlanStep {
            id: "step-action".into(),
            index: 1,
            description,
            action,
            expected_outcome: expected,
            status: StepStatus::Pending,
            risk: Default::default(),
        });
    }

    steps.push(PlanStep {
        id: "step-finish".into(),
        index: steps.len() as u32,
        description: "Verify the outcome and finish".into(),
        action: ActionSpec {
            kind: ActionKind::Finish,
            ..Default::default()
        },
        expected_outcome: "the requested result is visible".into(),
        status: StepStatus::Pending,
        risk: Default::default(),
    });
    for (i, step) in steps.iter_mut().enumerate() {
        step.index = i as u32;
    }
    steps
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_fenced_decision() {
        let text = "Here is the step:\n```json\n{\"action\":{\"type\":\"click_text\",\"text\":\"Sign in\"},\"expected_outcome\":\"home screen\"}\n```";
        let decision = parse_decision(text).unwrap();
        assert_eq!(decision.action.kind, ActionKind::ClickText);
        assert_eq!(decision.action.text.as_deref(), Some("Sign in"));
        assert_eq!(decision.expected_outcome, "home screen");
    }

    #[test]
    fn parses_done_completion() {
        let decision = parse_decision(r#"{"done":true,"summary":"summary shown"}"#).unwrap();
        assert_eq!(decision.action.kind, ActionKind::Finish);
        assert_eq!(decision.summary.as_deref(), Some("summary shown"));
    }

    #[test]
    fn rejects_non_json() {
        assert!(parse_decision("I cannot do that").is_err());
    }

    #[test]
    fn rejects_unknown_action_type() {
        assert!(parse_decision(r#"{"action":{"type":"explode"}}"#).is_err());
    }

    #[test]
    fn prompt_contains_grounded_observation() {
        let task = TaskState {
            task_id: "t1".into(),
            instruction: "Open settings".into(),
            objective: "Open settings".into(),
            status: Default::default(),
            steps: vec![],
            current_step: 0,
            retry_count: 0,
            created_at: 0,
            updated_at: 0,
            last_error: None,
            observation_ref: None,
            pending_confirmation: None,
            result_summary: None,
        };
        let observation = Observation {
            texts: vec![crate::observation::TextItem {
                text: "Settings".into(),
                clickable: true,
                node_id: Some("n3".into()),
                ..Default::default()
            }],
            ..Default::default()
        };
        let request = build_prompt(&task, &observation, &[], &Capabilities::default());
        assert!(request.user.contains("[#n3] \"Settings\" (clickable)"));
        assert!(request.system.contains("JSON object"));
    }

    #[test]
    fn fallback_plan_opens_url() {
        let steps = fallback_steps("ringkas https://example.com/article");
        assert!(steps.iter().any(|s| s.action.kind == ActionKind::OpenUrl));
        assert_eq!(steps.last().unwrap().action.kind, ActionKind::Finish);
    }
}
