use serde::{Deserialize, Serialize};

pub const BRIDGE_SCHEMA_VERSION: u32 = 1;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum MessageType {
    StartTask,
    SubmitObservation,
    ConfirmAction,
    PauseTask,
    ResumeTask,
    CancelTask,
    EmergencyStop,
    ValidateWorkflow,
    RouteModel,
    EventStream,
    ErrorResponse,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BridgeEnvelope {
    pub request_id: String,
    pub task_id: String,
    pub message_type: MessageType,
    pub payload: String,
    pub created_at: i64,
    pub schema_version: u32,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum BridgeErrorCode {
    InvalidSchema,
    UnknownMessage,
    PermissionMissing,
    ActionBlocked,
    HighImpactConfirmationRequired,
    ProviderUnavailable,
    StateTransitionInvalid,
    Cancelled,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "event_type", rename_all = "SCREAMING_SNAKE_CASE")]
pub enum AgentEvent {
    AgentStarted {
        task_id: String,
        objective: String,
        timestamp: i64,
    },
    ObservationReady {
        task_id: String,
        observation_id: String,
        timestamp: i64,
    },
    PlanUpdated {
        task_id: String,
        step_count: usize,
        current_step_index: usize,
        timestamp: i64,
    },
    ActionStarted {
        task_id: String,
        step_id: String,
        tool: String,
        timestamp: i64,
    },
    ActionFinished {
        task_id: String,
        step_id: String,
        evidence: String,
        timestamp: i64,
    },
    ActionFailed {
        task_id: String,
        step_id: String,
        reason: String,
        recoverable: bool,
        timestamp: i64,
    },
    TaskPaused {
        task_id: String,
        reason: String,
        timestamp: i64,
    },
    TaskResumed {
        task_id: String,
        timestamp: i64,
    },
    TaskCancelled {
        task_id: String,
        emergency: bool,
        timestamp: i64,
    },
    TaskCompleted {
        task_id: String,
        summary: String,
        timestamp: i64,
    },
    AgentError {
        task_id: String,
        code: BridgeErrorCode,
        message: String,
        timestamp: i64,
    },
}
