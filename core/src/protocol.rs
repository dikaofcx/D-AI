use serde::{Deserialize, Serialize};
use serde_json::Value;

pub const SCHEMA_VERSION: u32 = 1;
pub const MAX_RETRIES: u32 = 3;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MessageEnvelope {
    pub request_id: String,
    pub task_id: String,
    pub message_type: String,
    pub payload: Value,
    pub created_at: i64,
    #[serde(default = "default_schema")]
    pub schema_version: u32,
}

fn default_schema() -> u32 {
    SCHEMA_VERSION
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum ActionKind {
    #[default]
    #[serde(alias = "look", alias = "screenshot")]
    Observe,
    #[serde(alias = "tap", alias = "click_node")]
    Click,
    #[serde(alias = "tap_text")]
    ClickText,
    #[serde(alias = "type", alias = "input_text", alias = "fill")]
    SetText,
    #[serde(alias = "swipe")]
    Scroll,
    #[serde(alias = "navigate_back")]
    Back,
    #[serde(alias = "go_home")]
    Home,
    #[serde(alias = "launch_app", alias = "open")]
    OpenApp,
    #[serde(alias = "open_browser", alias = "browse")]
    OpenUrl,
    #[serde(alias = "read_page", alias = "summarize_page")]
    ExtractPage,
    Translate,
    Wait,
    #[serde(alias = "ask")]
    AskUser,
    #[serde(alias = "done", alias = "complete", alias = "success")]
    Finish,
    #[serde(alias = "error", alias = "abort")]
    Fail,
}

impl ActionKind {
    pub fn is_terminal(self) -> bool {
        matches!(self, ActionKind::Finish | ActionKind::Fail)
    }

    pub fn as_str(self) -> &'static str {
        match self {
            ActionKind::Observe => "observe",
            ActionKind::Click => "click",
            ActionKind::ClickText => "click_text",
            ActionKind::SetText => "set_text",
            ActionKind::Scroll => "scroll",
            ActionKind::Back => "back",
            ActionKind::Home => "home",
            ActionKind::OpenApp => "open_app",
            ActionKind::OpenUrl => "open_url",
            ActionKind::ExtractPage => "extract_page",
            ActionKind::Translate => "translate",
            ActionKind::Wait => "wait",
            ActionKind::AskUser => "ask_user",
            ActionKind::Finish => "finish",
            ActionKind::Fail => "fail",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ActionSpec {
    #[serde(rename = "type", alias = "action", alias = "kind")]
    pub kind: ActionKind,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub target: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub text: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub value: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub direction: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub package_name: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub url: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub language: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub reason: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum StepStatus {
    #[default]
    Pending,
    Running,
    Succeeded,
    Failed,
    Skipped,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum RiskLevel {
    #[default]
    Low,
    Medium,
    High,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlanStep {
    pub id: String,
    pub index: u32,
    pub description: String,
    pub action: ActionSpec,
    pub expected_outcome: String,
    #[serde(default)]
    pub status: StepStatus,
    #[serde(default)]
    pub risk: RiskLevel,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "snake_case")]
pub enum TaskStatus {
    #[default]
    Created,
    Planning,
    Running,
    WaitingConfirmation,
    Paused,
    Verifying,
    Completed,
    Failed,
    Cancelled,
}

impl TaskStatus {
    pub fn is_active(self) -> bool {
        matches!(
            self,
            TaskStatus::Created
                | TaskStatus::Planning
                | TaskStatus::Running
                | TaskStatus::WaitingConfirmation
                | TaskStatus::Paused
                | TaskStatus::Verifying
        )
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TaskState {
    pub task_id: String,
    pub instruction: String,
    #[serde(default)]
    pub objective: String,
    #[serde(default)]
    pub status: TaskStatus,
    #[serde(default)]
    pub steps: Vec<PlanStep>,
    #[serde(default)]
    pub current_step: usize,
    #[serde(default)]
    pub retry_count: u32,
    #[serde(default)]
    pub created_at: i64,
    #[serde(default)]
    pub updated_at: i64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub last_error: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub observation_ref: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub pending_confirmation: Option<ActionSpec>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub result_summary: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentEvent {
    pub event_type: String,
    pub task_id: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub step_id: Option<String>,
    pub timestamp: i64,
    #[serde(default)]
    pub detail: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub data: Option<Value>,
}

impl AgentEvent {
    pub fn new(event_type: &str, task_id: &str, step_id: Option<&str>, timestamp: i64, detail: &str) -> Self {
        AgentEvent {
            event_type: event_type.to_string(),
            task_id: task_id.to_string(),
            step_id: step_id.map(|s| s.to_string()),
            timestamp,
            detail: detail.to_string(),
            data: None,
        }
    }
}
