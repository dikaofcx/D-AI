pub mod agent;
pub mod planner;
pub mod protocol;
pub mod validator;

use agent::TaskState;
use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use planner::build_initial_plan;
use protocol::{BridgeEnvelope, MessageType, BRIDGE_SCHEMA_VERSION};

pub fn process_envelope_json(input_json: &str) -> String {
    let envelope: Result<BridgeEnvelope, _> = serde_json::from_str(input_json);
    match envelope {
        Ok(env) if env.schema_version == BRIDGE_SCHEMA_VERSION => match env.message_type {
            MessageType::StartTask => {
                let mut state = TaskState::new(env.task_id.clone(), env.payload.clone(), env.created_at);
                state.plan_steps = build_initial_plan(&env.payload);
                serde_json::to_string(&state).unwrap_or_else(|_| "{}".to_string())
            }
            _ => serde_json::to_string(&env).unwrap_or_else(|_| "{}".to_string()),
        },
        _ => "{\"error\":\"INVALID_ENVELOPE\"}".to_string(),
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_bridge_NativeRustBridge_nativeDispatchEnvelope<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    envelope_json: JString<'local>,
) -> jstring {
    let input: String = env
        .get_string(&envelope_json)
        .map(|s| s.into())
        .unwrap_or_default();
    let response = process_envelope_json(&input);
    env.new_string(response)
        .expect("Failed to create JNI response string")
        .into_raw()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::agent::ActionRisk;
    use crate::validator::{validate_step, PermissionSnapshot};

    #[test]
    fn test_plan_creation_and_high_impact_gate() {
        let steps = build_initial_plan("Send payment to merchant");
        assert!(steps.len() >= 2);
        let high_step = steps.last().unwrap();
        assert_eq!(high_step.risk, ActionRisk::HighImpact);

        let perms_unconfirmed = PermissionSnapshot {
            overlay_granted: true,
            accessibility_enabled: true,
            capture_consented: true,
            browser_ready: true,
            user_confirmed_high_impact: false,
        };
        let outcome = validate_step(high_step, &perms_unconfirmed);
        assert!(!outcome.allowed);
    }

    #[test]
    fn test_task_pause_resume_cancel() {
        let mut task = TaskState::new("t1".into(), "Summarize page".into(), 1000);
        assert!(task.pause(1001));
        assert!(task.resume(1002));
        task.cancel(1003);
        assert!(!task.resume(1004));
    }
}
