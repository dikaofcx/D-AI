//! D.A.I agent core.
//!
//! Every module is pure Rust and unit-tested on the host. The JNI exports at
//! the bottom of this file are thin adapters: they read Java strings, call the
//! pure functions, and return a JSON envelope. No state lives in the Rust
//! layer, so an app restart cannot leave a half-executed plan behind.

pub mod agent;
pub mod error;
pub mod executor;
pub mod memory;
pub mod observation;
pub mod planner;
pub mod protocol;
pub mod providers;
pub mod redact;
pub mod retry;
pub mod translation;
pub mod validator;
pub mod workflows;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jlong, jstring};
use jni::JNIEnv;
use serde_json::{json, Value};

use crate::error::{CoreError, Result};

pub const CORE_VERSION: &str = env!("CARGO_PKG_VERSION");

fn decode<T: serde::de::DeserializeOwned>(label: &str, input: &str) -> Result<T> {
    serde_json::from_str(input)
        .map_err(|e| CoreError::Invalid(format!("{label} is not valid JSON: {e}")))
}

pub fn envelope(result: Result<Value>) -> String {
    match result {
        Ok(data) => json!({"ok": true, "schema": protocol::SCHEMA_VERSION, "data": data}).to_string(),
        Err(err) => json!({
            "ok": false,
            "schema": protocol::SCHEMA_VERSION,
            "error": {"code": err.code(), "message": err.to_string()}
        })
        .to_string(),
    }
}

fn read_str(env: &mut JNIEnv, value: &JString) -> Result<String> {
    env.get_string(value)
        .map(|s| s.into())
        .map_err(|e| CoreError::Invalid(format!("could not read JNI string: {e}")))
}

fn to_jstring(env: &mut JNIEnv, text: String) -> jstring {
    match env.new_string(text) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn respond(env: &mut JNIEnv, result: Result<Value>) -> jstring {
    to_jstring(env, envelope(result))
}

macro_rules! jni_fn {
    ($name:ident, |$env:ident, $($arg:ident: $ty:ty),*| $body:block) => {
        #[no_mangle]
        pub extern "system" fn $name(
            mut $env: JNIEnv,
            _class: JClass,
            $($arg: $ty),*
        ) -> jstring {
            let outcome = (|| -> Result<Value> { $body })();
            respond(&mut $env, outcome)
        }
    };
}

jni_fn!(Java_ai_dika_dai_core_NativeBridge_nativeVersion, |env,| {
    Ok(json!({"version": CORE_VERSION, "schema": protocol::SCHEMA_VERSION}))
});

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeCreateTask,
    |env, task_id: JString, instruction: JString, now: jlong| {
        let task_id = read_str(&mut env, &task_id)?;
        let instruction = read_str(&mut env, &instruction)?;
        let task = agent::create_task(&task_id, &instruction, now)?;
        Ok(serde_json::to_value(task)?)
    }
);

// Commands: pause, resume, cancel, emergency_stop, confirm, reject.
jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeTaskCommand,
    |env, task_json: JString, command: JString, now: jlong| {
        let mut task: protocol::TaskState = decode("task", &read_str(&mut env, &task_json)?)?;
        let command = read_str(&mut env, &command)?;
        match command.as_str() {
            "pause" => agent::pause(&mut task, now)?,
            "resume" => agent::resume(&mut task, now)?,
            "cancel" => agent::cancel(&mut task, now, "cancelled by user")?,
            "emergency_stop" => agent::emergency_stop(&mut task, now),
            "confirm" => agent::confirm(&mut task, true, now)?,
            "reject" => agent::confirm(&mut task, false, now)?,
            other => return Err(CoreError::Invalid(format!("unknown task command {other}"))),
        }
        Ok(serde_json::to_value(task)?)
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeRequestConfirmation,
    |env, task_json: JString, action_json: JString, now: jlong| {
        let mut task: protocol::TaskState = decode("task", &read_str(&mut env, &task_json)?)?;
        let action: protocol::ActionSpec = decode("action", &read_str(&mut env, &action_json)?)?;
        agent::request_confirmation(&mut task, action, now);
        Ok(serde_json::to_value(task)?)
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeBuildPlanningPrompt,
    |env, task_json: JString, observation_json: JString, events_json: JString, capabilities_json: JString, memory_json: JString| {
        let task: protocol::TaskState = decode("task", &read_str(&mut env, &task_json)?)?;
        let observation: observation::Observation =
            decode("observation", &read_str(&mut env, &observation_json)?)?;
        let events: Vec<protocol::AgentEvent> =
            decode("events", &read_str(&mut env, &events_json)?)?;
        let capabilities: observation::Capabilities =
            decode("capabilities", &read_str(&mut env, &capabilities_json)?)?;
        let memory: Vec<String> = decode("memory", &read_str(&mut env, &memory_json)?)?;
        let request = planner::build_prompt_with_memory(
            &task, &observation, &events, &capabilities, &memory,
        );
        Ok(json!({
            "system": request.system,
            "user": request.user,
            "output_format": request.output_format,
            "tools": request.tools,
        }))
    }
);

jni_fn!(Java_ai_dika_dai_core_NativeBridge_nativeParseDecision, |env, text: JString| {
    let text = read_str(&mut env, &text)?;
    Ok(serde_json::to_value(planner::parse_decision(&text)?)?)
});

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeValidateAction,
    |env, action_json: JString, capabilities_json: JString| {
        let action: protocol::ActionSpec = decode("action", &read_str(&mut env, &action_json)?)?;
        let capabilities: observation::Capabilities =
            decode("capabilities", &read_str(&mut env, &capabilities_json)?)?;
        Ok(serde_json::to_value(validator::validate(&action, &capabilities))?)
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeApplyStepResult,
    |env, task_json: JString, decision_json: JString, result_json: JString, observation_json: JString, now: jlong| {
        let task: protocol::TaskState = decode("task", &read_str(&mut env, &task_json)?)?;
        let decision: planner::ModelDecision = decode("decision", &read_str(&mut env, &decision_json)?)?;
        let result: executor::ActionResultInput =
            decode("result", &read_str(&mut env, &result_json)?)?;
        let observation: observation::Observation =
            decode("observation", &read_str(&mut env, &observation_json)?)?;
        let outcome = executor::apply_result(task, &decision, &result, &observation, now);
        Ok(json!({
            "task": outcome.state,
            "verification": outcome.verification,
            "events": outcome.events,
        }))
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeBuildProviderRequest,
    |env, provider_json: JString, model_json: JString, messages_json: JString, api_key: JString| {
        let provider: providers::ProviderConfig =
            decode("provider", &read_str(&mut env, &provider_json)?)?;
        let model: providers::ModelConfig = decode("model", &read_str(&mut env, &model_json)?)?;
        let messages: Vec<providers::ChatMessage> =
            decode("messages", &read_str(&mut env, &messages_json)?)?;
        let api_key = read_str(&mut env, &api_key)?;
        let request = providers::build_request(&provider, &model, &messages, &api_key)?;
        Ok(serde_json::to_value(request)?)
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeParseProviderResponse,
    |env, provider_json: JString, body_json: JString| {
        let provider: providers::ProviderConfig =
            decode("provider", &read_str(&mut env, &provider_json)?)?;
        let body: Value = decode("response body", &read_str(&mut env, &body_json)?)?;
        Ok(serde_json::to_value(providers::parse_response(&provider, &body)?)?)
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeSelectModel,
    |env, models_json: JString, category: JString, needs_vision: jboolean| {
        let models: Vec<providers::ModelConfig> =
            decode("models", &read_str(&mut env, &models_json)?)?;
        let category = read_str(&mut env, &category)?;
        let chosen = providers::select_model(&models, &category, needs_vision != 0);
        Ok(json!({ "model": chosen }))
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeMemoryUpsert,
    |env, store_json: JString, record_json: JString, now: jlong| {
        let mut store: memory::MemoryStore = decode("memory store", &read_str(&mut env, &store_json)?)?;
        let record: memory::MemoryRecord =
            decode("memory record", &read_str(&mut env, &record_json)?)?;
        let saved = memory::upsert(&mut store, record, now)?;
        Ok(json!({"store": store, "record": saved}))
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeMemorySearch,
    |env, store_json: JString, query: JString, limit: jlong| {
        let store: memory::MemoryStore = decode("memory store", &read_str(&mut env, &store_json)?)?;
        let query = read_str(&mut env, &query)?;
        let results = memory::search(&store, &query, limit.max(1) as usize);
        Ok(json!({"records": results}))
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeValidateWorkflow,
    |env, workflow_json: JString| {
        let workflow: workflows::Workflow =
            decode("workflow", &read_str(&mut env, &workflow_json)?)?;
        workflows::validate(&workflow)?;
        Ok(json!({"valid": true, "step_count": workflow.steps.len()}))
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeWorkflowFromTask,
    |env, task_json: JString, workflow_id: JString, name: JString, now: jlong| {
        let task: protocol::TaskState = decode("task", &read_str(&mut env, &task_json)?)?;
        let workflow_id = read_str(&mut env, &workflow_id)?;
        let name = read_str(&mut env, &name)?;
        let workflow = workflows::from_task(&task, &workflow_id, &name, now)?;
        Ok(json!({"workflow": workflow, "markdown": workflows::to_markdown(&workflow)}))
    }
);

jni_fn!(
    Java_ai_dika_dai_core_NativeBridge_nativeBuildTranslationMessages,
    |env, request_json: JString| {
        let request: translation::TranslationRequest =
            decode("translation request", &read_str(&mut env, &request_json)?)?;
        let messages = translation::build_messages(&request)?;
        Ok(json!({"messages": messages}))
    }
);

jni_fn!(Java_ai_dika_dai_core_NativeBridge_nativeRedact, |env, text: JString| {
    let text = read_str(&mut env, &text)?;
    Ok(json!({"text": redact::redact(&text)}))
});

jni_fn!(Java_ai_dika_dai_core_NativeBridge_nativeRedactJson, |env, value_json: JString| {
    let value: Value = decode("json", &read_str(&mut env, &value_json)?)?;
    Ok(redact::redact_pairs(&value))
});
