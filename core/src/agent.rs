use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ToolKind {
    ObserveScreen,
    AccessibilityTap,
    AccessibilityScroll,
    AccessibilityInput,
    AccessibilityBack,
    BrowserOpen,
    BrowserExtract,
    BrowserClick,
    BrowserFill,
    TranslateScreen,
    SummarizeContext,
    SaveMemory,
    CompleteTask,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ActionRisk {
    Low,
    Medium,
    HighImpact,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum StepStatus {
    Pending,
    Running,
    Verified,
    Failed,
    Skipped,
    AwaitingConfirmation,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlanStep {
    pub step_id: String,
    pub title: String,
    pub tool: ToolKind,
    pub target: String,
    pub parameters_json: String,
    pub expected_outcome: String,
    pub risk: ActionRisk,
    pub status: StepStatus,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum TaskStatus {
    Idle,
    Planning,
    Observing,
    Executing,
    AwaitingConfirmation,
    Paused,
    Completed,
    Failed,
    Cancelled,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct TaskState {
    pub task_id: String,
    pub original_instruction: String,
    pub current_objective: String,
    pub plan_steps: Vec<PlanStep>,
    pub current_step_index: usize,
    pub observation_reference: Option<String>,
    pub status: TaskStatus,
    pub retry_count: u32,
    pub max_retries: u32,
    pub cancelled: bool,
    pub created_at: i64,
    pub updated_at: i64,
}

impl TaskState {
    pub fn new(task_id: String, instruction: String, now: i64) -> Self {
        Self {
            task_id,
            original_instruction: instruction.clone(),
            current_objective: instruction,
            plan_steps: Vec::new(),
            current_step_index: 0,
            observation_reference: None,
            status: TaskStatus::Planning,
            retry_count: 0,
            max_retries: 2,
            cancelled: false,
            created_at: now,
            updated_at: now,
        }
    }

    pub fn can_resume(&self) -> bool {
        !self.cancelled && self.status == TaskStatus::Paused
    }

    pub fn pause(&mut self, now: i64) -> bool {
        if matches!(
            self.status,
            TaskStatus::Planning | TaskStatus::Observing | TaskStatus::Executing
        ) {
            self.status = TaskStatus::Paused;
            self.updated_at = now;
            true
        } else {
            false
        }
    }

    pub fn resume(&mut self, now: i64) -> bool {
        if self.can_resume() {
            self.status = TaskStatus::Executing;
            self.updated_at = now;
            true
        } else {
            false
        }
    }

    pub fn cancel(&mut self, now: i64) {
        self.cancelled = true;
        self.status = TaskStatus::Cancelled;
        self.updated_at = now;
    }
}
