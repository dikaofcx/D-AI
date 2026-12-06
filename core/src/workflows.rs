use std::collections::HashSet;

use serde::{Deserialize, Serialize};

use crate::error::{CoreError, Result};
use crate::protocol::{ActionKind, ActionSpec, TaskState};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct WorkflowStep {
    pub id: String,
    pub description: String,
    pub action: ActionSpec,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Workflow {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub description: String,
    pub steps: Vec<WorkflowStep>,
    #[serde(default)]
    pub created_at: i64,
    #[serde(default)]
    pub updated_at: i64,
    #[serde(default)]
    pub run_count: u32,
    #[serde(default)]
    pub last_run_at: Option<i64>,
}

pub fn validate(workflow: &Workflow) -> Result<()> {
    if workflow.name.trim().is_empty() {
        return Err(CoreError::Invalid("workflow name is empty".into()));
    }
    if workflow.steps.is_empty() {
        return Err(CoreError::Invalid("workflow needs at least one step".into()));
    }
    if workflow.steps.len() > 50 {
        return Err(CoreError::Invalid("workflow has too many steps".into()));
    }
    let mut ids = HashSet::new();
    let mut finish = 0;
    for (index, step) in workflow.steps.iter().enumerate() {
        if step.id.trim().is_empty() {
            return Err(CoreError::Invalid(format!("step {} has no id", index + 1)));
        }
        if !ids.insert(step.id.clone()) {
            return Err(CoreError::Invalid(format!("duplicate step id {}", step.id)));
        }
        if step.description.trim().is_empty() {
            return Err(CoreError::Invalid(format!("step {} has no description", index + 1)));
        }
        if step.action.kind == ActionKind::Finish {
            finish += 1;
        }
        if step.action.kind == ActionKind::Fail {
            return Err(CoreError::Invalid("a saved workflow cannot contain a fail step".into()));
        }
    }
    if finish > 1 {
        return Err(CoreError::Invalid("workflow has more than one finish step".into()));
    }
    Ok(())
}

/// Turn the action history of a completed task into a replayable workflow.
/// Only executed (succeeded) steps are captured, so replays never include
/// steps that were skipped or failed.
pub fn from_task(task: &TaskState, id: &str, name: &str, now: i64) -> Result<Workflow> {
    let steps: Vec<WorkflowStep> = task
        .steps
        .iter()
        .filter(|s| s.status == crate::protocol::StepStatus::Succeeded)
        .filter(|s| s.action.kind != ActionKind::Finish)
        .map(|s| WorkflowStep {
            id: s.id.clone(),
            description: s.description.clone(),
            action: s.action.clone(),
        })
        .collect();
    let workflow = Workflow {
        id: id.to_string(),
        name: if name.trim().is_empty() {
            task.objective.clone()
        } else {
            name.to_string()
        },
        description: format!("Saved from task: {}", task.instruction),
        steps,
        created_at: now,
        updated_at: now,
        run_count: 0,
        last_run_at: None,
    };
    validate(&workflow)?;
    Ok(workflow)
}

pub fn to_markdown(workflow: &Workflow) -> String {
    let mut out = format!("# {}\n\n{}\n\n", workflow.name, workflow.description);
    for (i, step) in workflow.steps.iter().enumerate() {
        out.push_str(&format!(
            "{}. {} (`{}`{})\n",
            i + 1,
            step.description,
            step.action.kind.as_str(),
            step.action
                .text
                .as_deref()
                .or(step.action.url.as_deref())
                .map(|v| format!(": {v}"))
                .unwrap_or_default()
        ));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::protocol::{PlanStep, StepStatus, TaskStatus};

    fn workflow() -> Workflow {
        Workflow {
            id: "w1".into(),
            name: "Morning check".into(),
            description: String::new(),
            steps: vec![
                WorkflowStep {
                    id: "s1".into(),
                    description: "Open browser".into(),
                    action: ActionSpec {
                        kind: ActionKind::OpenUrl,
                        url: Some("https://example.com".into()),
                        ..Default::default()
                    },
                },
                WorkflowStep {
                    id: "s2".into(),
                    description: "Read page".into(),
                    action: ActionSpec {
                        kind: ActionKind::ExtractPage,
                        ..Default::default()
                    },
                },
            ],
            created_at: 0,
            updated_at: 0,
            run_count: 0,
            last_run_at: None,
        }
    }

    #[test]
    fn valid_workflow_passes() {
        assert!(validate(&workflow()).is_ok());
    }

    #[test]
    fn duplicate_step_ids_fail() {
        let mut wf = workflow();
        wf.steps[1].id = "s1".into();
        assert!(validate(&wf).is_err());
    }

    #[test]
    fn empty_workflow_fails() {
        let mut wf = workflow();
        wf.steps.clear();
        assert!(validate(&wf).is_err());
    }

    #[test]
    fn fail_steps_are_rejected() {
        let mut wf = workflow();
        wf.steps.push(WorkflowStep {
            id: "s3".into(),
            description: "give up".into(),
            action: ActionSpec {
                kind: ActionKind::Fail,
                ..Default::default()
            },
        });
        assert!(validate(&wf).is_err());
    }

    #[test]
    fn task_history_becomes_workflow() {
        let task = TaskState {
            task_id: "t1".into(),
            instruction: "open example".into(),
            objective: "open example".into(),
            status: TaskStatus::Completed,
            steps: vec![
                PlanStep {
                    id: "s1".into(),
                    index: 0,
                    description: "Open browser".into(),
                    action: ActionSpec {
                        kind: ActionKind::OpenUrl,
                        url: Some("https://example.com".into()),
                        ..Default::default()
                    },
                    expected_outcome: "loaded".into(),
                    status: StepStatus::Succeeded,
                    risk: Default::default(),
                },
                PlanStep {
                    id: "s2".into(),
                    index: 1,
                    description: "finish".into(),
                    action: ActionSpec {
                        kind: ActionKind::Finish,
                        ..Default::default()
                    },
                    expected_outcome: String::new(),
                    status: StepStatus::Succeeded,
                    risk: Default::default(),
                },
            ],
            current_step: 2,
            retry_count: 0,
            created_at: 0,
            updated_at: 0,
            last_error: None,
            observation_ref: None,
            pending_confirmation: None,
            result_summary: None,
        };
        let wf = from_task(&task, "w1", "", 5).unwrap();
        assert_eq!(wf.name, "open example");
        assert_eq!(wf.steps.len(), 1);
        assert!(to_markdown(&wf).contains("Open browser"));
    }
}
