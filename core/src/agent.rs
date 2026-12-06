use serde_json::{json, Value};

use crate::error::{CoreError, Result};
use crate::planner::{derive_objective, fallback_steps};
use crate::protocol::{ActionSpec, AgentEvent, TaskState, TaskStatus};

pub fn create_task(task_id: &str, instruction: &str, now: i64) -> Result<TaskState> {
    let instruction = instruction.trim();
    if instruction.is_empty() {
        return Err(CoreError::Invalid("instruction is empty".into()));
    }
    if task_id.trim().is_empty() {
        return Err(CoreError::Invalid("task id is empty".into()));
    }
    Ok(TaskState {
        task_id: task_id.to_string(),
        instruction: instruction.to_string(),
        objective: derive_objective(instruction),
        status: TaskStatus::Planning,
        steps: fallback_steps(instruction),
        current_step: 0,
        retry_count: 0,
        created_at: now,
        updated_at: now,
        last_error: None,
        observation_ref: None,
        pending_confirmation: None,
        result_summary: None,
    })
}

pub fn pause(state: &mut TaskState, now: i64) -> Result<()> {
    match state.status {
        TaskStatus::Running | TaskStatus::Planning | TaskStatus::Verifying => {
            state.status = TaskStatus::Paused;
            state.updated_at = now;
            Ok(())
        }
        TaskStatus::Paused => Ok(()),
        _ => Err(CoreError::State(format!(
            "cannot pause a task in state {:?}",
            state.status
        ))),
    }
}

pub fn resume(state: &mut TaskState, now: i64) -> Result<()> {
    match state.status {
        TaskStatus::Paused => {
            state.status = TaskStatus::Running;
            state.updated_at = now;
            Ok(())
        }
        TaskStatus::WaitingConfirmation if state.pending_confirmation.is_none() => {
            state.status = TaskStatus::Running;
            state.updated_at = now;
            Ok(())
        }
        TaskStatus::WaitingConfirmation => Err(CoreError::State(
            "the pending action must be confirmed or rejected first".into(),
        )),
        TaskStatus::Running => Ok(()),
        _ => Err(CoreError::State(format!(
            "cannot resume a task in state {:?}",
            state.status
        ))),
    }
}

pub fn cancel(state: &mut TaskState, now: i64, reason: &str) -> Result<()> {
    if !state.status.is_active() {
        return Err(CoreError::State(format!("task is already {:?}", state.status)));
    }
    state.status = TaskStatus::Cancelled;
    state.pending_confirmation = None;
    state.last_error = Some(reason.to_string());
    state.updated_at = now;
    Ok(())
}

pub fn request_confirmation(state: &mut TaskState, action: ActionSpec, now: i64) {
    state.pending_confirmation = Some(action);
    state.status = TaskStatus::WaitingConfirmation;
    state.updated_at = now;
}

/// Resolve the confirmation gate. Denying cancels the task so the agent never
/// continues a step the user refused.
pub fn confirm(state: &mut TaskState, approve: bool, now: i64) -> Result<()> {
    state
        .pending_confirmation
        .take()
        .ok_or_else(|| CoreError::State("there is no pending action to confirm".into()))?;
    state.updated_at = now;
    if approve {
        state.status = TaskStatus::Running;
        state.last_error = None;
    } else {
        state.status = TaskStatus::Cancelled;
        state.last_error = Some("user rejected the action".into());
    }
    Ok(())
}

pub fn emergency_stop(state: &mut TaskState, now: i64) {
    state.status = TaskStatus::Cancelled;
    state.pending_confirmation = None;
    state.last_error = Some("emergency stop was triggered".into());
    state.updated_at = now;
}

pub fn status_payload(state: &TaskState) -> Value {
    json!({
        "task_id": state.task_id,
        "objective": state.objective,
        "status": state.status,
        "current_step": state.current_step,
        "total_steps": state.steps.len(),
        "retry_count": state.retry_count,
        "last_error": state.last_error,
        "pending_confirmation": state.pending_confirmation,
        "result_summary": state.result_summary,
        "steps": state.steps,
    })
}

pub fn record(state: &TaskState, event_type: &str, detail: &str, now: i64) -> AgentEvent {
    let step_id = state
        .steps
        .get(state.current_step.min(state.steps.len().saturating_sub(1)))
        .map(|s| s.id.as_str());
    AgentEvent::new(event_type, &state.task_id, step_id, now, detail)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn creates_task_with_plan() {
        let task = create_task("t1", "  ringkas halaman ini ", 10).unwrap();
        assert_eq!(task.objective, "ringkas halaman ini");
        assert_eq!(task.status, TaskStatus::Planning);
        assert!(task.steps.len() >= 2);
    }

    #[test]
    fn rejects_empty_instruction() {
        assert!(create_task("t1", "   ", 0).is_err());
    }

    #[test]
    fn pause_resume_cancel_cycle() {
        let mut task = create_task("t1", "open settings", 0).unwrap();
        task.status = TaskStatus::Running;
        pause(&mut task, 1).unwrap();
        assert_eq!(task.status, TaskStatus::Paused);
        resume(&mut task, 2).unwrap();
        assert_eq!(task.status, TaskStatus::Running);
        cancel(&mut task, 3, "user cancelled").unwrap();
        assert_eq!(task.status, TaskStatus::Cancelled);
        assert!(resume(&mut task, 4).is_err());
    }

    #[test]
    fn emergency_stop_always_cancels() {
        let mut task = create_task("t1", "open settings", 0).unwrap();
        task.status = TaskStatus::WaitingConfirmation;
        emergency_stop(&mut task, 5);
        assert_eq!(task.status, TaskStatus::Cancelled);
        assert!(task.pending_confirmation.is_none());
    }

    #[test]
    fn rejected_confirmation_cancels() {
        let mut task = create_task("t1", "send message", 0).unwrap();
        request_confirmation(
            &mut task,
            ActionSpec {
                kind: crate::protocol::ActionKind::ClickText,
                text: Some("Send".into()),
                ..Default::default()
            },
            1,
        );
        assert_eq!(task.status, TaskStatus::WaitingConfirmation);
        assert!(resume(&mut task, 2).is_err());
        confirm(&mut task, false, 3).unwrap();
        assert_eq!(task.status, TaskStatus::Cancelled);
    }

    #[test]
    fn approved_confirmation_resumes() {
        let mut task = create_task("t1", "send message", 0).unwrap();
        request_confirmation(&mut task, ActionSpec::default(), 1);
        confirm(&mut task, true, 2).unwrap();
        assert_eq!(task.status, TaskStatus::Running);
        assert!(task.pending_confirmation.is_none());
    }
}
