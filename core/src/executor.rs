use serde::{Deserialize, Serialize};

use crate::observation::{normalize, significant_tokens, Observation};
use crate::planner::ModelDecision;
use crate::protocol::{
    ActionKind, AgentEvent, PlanStep, RiskLevel, StepStatus, TaskState, TaskStatus, MAX_RETRIES,
};

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ActionResultInput {
    #[serde(default)]
    pub status: String,
    #[serde(default)]
    pub detail: String,
    #[serde(default)]
    pub changed: bool,
}

impl ActionResultInput {
    pub fn succeeded(&self) -> bool {
        matches!(self.status.as_str(), "success" | "succeeded" | "ok")
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Verification {
    pub verified: bool,
    pub confidence: f64,
    pub evidence: Vec<String>,
    pub note: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StepOutcome {
    pub state: TaskState,
    pub verification: Verification,
    pub events: Vec<AgentEvent>,
}

/// Compare the expected outcome with what is actually visible now. A step is
/// only verified when the action reported success and the new observation
/// contains evidence for the expectation.
pub fn verify(
    decision: &ModelDecision,
    result: &ActionResultInput,
    observation: &Observation,
) -> Verification {
    if !result.succeeded() {
        return Verification {
            verified: false,
            confidence: 0.0,
            evidence: vec![],
            note: format!("action reported {}", if result.status.is_empty() { "no result" } else { result.status.as_str() }),
        };
    }

    let expected = decision.expected_outcome.trim();
    if expected.is_empty() {
        return Verification {
            verified: true,
            confidence: 0.5,
            evidence: vec![format!("action {} reported success", decision.action.kind.as_str())],
            note: "no explicit expectation was given for this action".into(),
        };
    }

    let visible = observation.normalized_text();
    let expected_norm = normalize(expected);
    if !expected_norm.is_empty() && visible.contains(&expected_norm) {
        return Verification {
            verified: true,
            confidence: 0.95,
            evidence: vec![format!("screen contains \"{expected}\"")],
            note: "expected text is visible".into(),
        };
    }

    let expected_tokens = significant_tokens(expected);
    if expected_tokens.is_empty() {
        return Verification {
            verified: true,
            confidence: 0.5,
            evidence: vec!["action reported success".into()],
            note: "expectation had no comparable tokens".into(),
        };
    }
    let matched: Vec<String> = expected_tokens
        .iter()
        .filter(|token| visible.contains(token.as_str()))
        .cloned()
        .collect();
    let ratio = matched.len() as f64 / expected_tokens.len() as f64;
    if ratio >= 0.5 {
        return Verification {
            verified: true,
            confidence: ratio.min(0.9),
            evidence: matched.into_iter().map(|t| format!("screen contains \"{t}\"")).collect(),
            note: "most expected terms are visible".into(),
        };
    }

    Verification {
        verified: false,
        confidence: ratio,
        evidence: matched,
        note: format!("expected \"{expected}\" is not visible on the new screen"),
    }
}

fn push_step(state: &mut TaskState, decision: &ModelDecision, status: StepStatus, risk: RiskLevel) {
    let index = state.steps.len() as u32;
    state.steps.push(PlanStep {
        id: format!("step-{}", index + 1),
        index,
        description: decision
            .reasoning
            .clone()
            .unwrap_or_else(|| decision.action.kind.as_str().to_string()),
        action: decision.action.clone(),
        expected_outcome: decision.expected_outcome.clone(),
        status,
        risk,
    });
    state.current_step = state.steps.len();
}

pub fn apply_result(
    mut state: TaskState,
    decision: &ModelDecision,
    result: &ActionResultInput,
    observation: &Observation,
    now: i64,
) -> StepOutcome {
    let verification = verify(decision, result, observation);
    let mut events = Vec::new();
    state.updated_at = now;
    state.observation_ref = Some(observation.observation_id.clone());

    if decision.action.kind == ActionKind::Finish {
        state.status = TaskStatus::Completed;
        state.result_summary = decision
            .summary
            .clone()
            .or_else(|| decision.action.text.clone())
            .or_else(|| Some("task finished".into()));
        push_step(&mut state, decision, StepStatus::Succeeded, RiskLevel::Low);
        events.push(AgentEvent::new(
            "task_completed",
            &state.task_id,
            None,
            now,
            state.result_summary.clone().unwrap_or_default().as_str(),
        ));
        return StepOutcome { state, verification, events };
    }

    if decision.action.kind == ActionKind::Fail {
        state.status = TaskStatus::Failed;
        state.last_error = Some(
            decision
                .action
                .reason
                .clone()
                .unwrap_or_else(|| "the agent reported it cannot continue".into()),
        );
        push_step(&mut state, decision, StepStatus::Failed, RiskLevel::Low);
        events.push(AgentEvent::new(
            "action_failed",
            &state.task_id,
            None,
            now,
            state.last_error.clone().unwrap_or_default().as_str(),
        ));
        return StepOutcome { state, verification, events };
    }

    if decision.action.kind == ActionKind::AskUser {
        state.status = TaskStatus::WaitingConfirmation;
        state.last_error = Some(format!(
            "waiting for user input: {}",
            decision.action.reason.clone().unwrap_or_default()
        ));
        push_step(&mut state, decision, StepStatus::Pending, RiskLevel::Medium);
        events.push(AgentEvent::new(
            "task_paused",
            &state.task_id,
            None,
            now,
            "waiting for user input",
        ));
        return StepOutcome { state, verification, events };
    }

    if verification.verified {
        push_step(&mut state, decision, StepStatus::Succeeded, RiskLevel::Low);
        state.status = TaskStatus::Running;
        state.retry_count = 0;
        state.last_error = None;
        events.push(AgentEvent::new(
            "action_finished",
            &state.task_id,
            None,
            now,
            &format!(
                "{} verified: {}",
                decision.action.kind.as_str(),
                verification.evidence.join("; ")
            ),
        ));
    } else {
        state.retry_count += 1;
        state.last_error = Some(verification.note.clone());
        if state.retry_count >= MAX_RETRIES {
            state.status = TaskStatus::Failed;
            push_step(&mut state, decision, StepStatus::Failed, RiskLevel::Low);
            events.push(AgentEvent::new(
                "action_failed",
                &state.task_id,
                None,
                now,
                &format!("retry limit reached: {}", verification.note),
            ));
        } else {
            state.status = TaskStatus::Running;
            events.push(AgentEvent::new(
                "action_failed",
                &state.task_id,
                None,
                now,
                &format!("not verified, will re-observe: {}", verification.note),
            ));
        }
    }

    StepOutcome { state, verification, events }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::observation::TextItem;
    use crate::protocol::ActionSpec;

    fn task() -> TaskState {
        TaskState {
            task_id: "t1".into(),
            instruction: "do the thing".into(),
            objective: "do the thing".into(),
            status: TaskStatus::Running,
            steps: vec![],
            current_step: 0,
            retry_count: 0,
            created_at: 0,
            updated_at: 0,
            last_error: None,
            observation_ref: None,
            pending_confirmation: None,
            result_summary: None,
        }
    }

    fn decision(expected: &str) -> ModelDecision {
        ModelDecision {
            action: ActionSpec {
                kind: ActionKind::ClickText,
                text: Some("Open".into()),
                ..Default::default()
            },
            expected_outcome: expected.into(),
            reasoning: None,
            summary: None,
        }
    }

    fn observation(texts: &[&str]) -> Observation {
        Observation {
            observation_id: "o1".into(),
            texts: texts
                .iter()
                .map(|t| TextItem {
                    text: t.to_string(),
                    ..Default::default()
                })
                .collect(),
            ..Default::default()
        }
    }

    #[test]
    fn verifies_when_expected_text_is_visible() {
        let result = ActionResultInput {
            status: "success".into(),
            ..Default::default()
        };
        let v = verify(&decision("Settings screen"), &result, &observation(&["Settings"]));
        assert!(v.verified);
    }

    #[test]
    fn refuses_success_without_evidence() {
        let result = ActionResultInput {
            status: "success".into(),
            ..Default::default()
        };
        let v = verify(&decision("payment confirmed"), &result, &observation(&["Home"]));
        assert!(!v.verified);
    }

    #[test]
    fn failed_action_is_never_verified() {
        let result = ActionResultInput {
            status: "failed".into(),
            detail: "node gone".into(),
            changed: false,
        };
        let v = verify(&decision("anything"), &result, &observation(&["anything"]));
        assert!(!v.verified);
    }

    #[test]
    fn unverified_step_retries_then_fails() {
        let result = ActionResultInput {
            status: "success".into(),
            ..Default::default()
        };
        let mut state = task();
        for _ in 0..MAX_RETRIES {
            let outcome = apply_result(state, &decision("won't appear"), &result, &observation(&["x"]), 1);
            state = outcome.state;
        }
        assert_eq!(state.status, TaskStatus::Failed);
    }

    #[test]
    fn finish_completes_task() {
        let result = ActionResultInput {
            status: "success".into(),
            ..Default::default()
        };
        let mut d = decision("");
        d.action.kind = ActionKind::Finish;
        d.action.text = Some("opened settings".into());
        let outcome = apply_result(task(), &d, &result, &observation(&["x"]), 5);
        assert_eq!(outcome.state.status, TaskStatus::Completed);
        assert_eq!(outcome.state.result_summary.as_deref(), Some("opened settings"));
    }

    #[test]
    fn high_retry_count_resets_after_verified_step() {
        let result = ActionResultInput {
            status: "success".into(),
            ..Default::default()
        };
        let mut state = task();
        state.retry_count = 2;
        let outcome = apply_result(state, &decision("home"), &result, &observation(&["home"]), 9);
        assert_eq!(outcome.state.status, TaskStatus::Running);
        assert_eq!(outcome.state.retry_count, 0);
    }
}
