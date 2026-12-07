use crate::agent::{ActionRisk, PlanStep, ToolKind};
use crate::protocol::BridgeErrorCode;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PermissionSnapshot {
    pub overlay_granted: bool,
    pub accessibility_enabled: bool,
    pub capture_consented: bool,
    pub browser_ready: bool,
    pub user_confirmed_high_impact: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ValidationOutcome {
    pub allowed: bool,
    pub error_code: Option<BridgeErrorCode>,
    pub reason: String,
}

pub fn validate_step(step: &PlanStep, perms: &PermissionSnapshot) -> ValidationOutcome {
    if step.target.trim().is_empty() {
        return ValidationOutcome {
            allowed: false,
            error_code: Some(BridgeErrorCode::ActionBlocked),
            reason: "Action target cannot be empty".to_string(),
        };
    }

    match step.tool {
        ToolKind::AccessibilityTap
        | ToolKind::AccessibilityScroll
        | ToolKind::AccessibilityInput
        | ToolKind::AccessibilityBack => {
            if !perms.accessibility_enabled {
                return ValidationOutcome {
                    allowed: false,
                    error_code: Some(BridgeErrorCode::PermissionMissing),
                    reason: "AccessibilityService permission is required".to_string(),
                };
            }
        }
        ToolKind::BrowserOpen | ToolKind::BrowserExtract | ToolKind::BrowserClick | ToolKind::BrowserFill => {
            if !perms.browser_ready {
                return ValidationOutcome {
                    allowed: false,
                    error_code: Some(BridgeErrorCode::ActionBlocked),
                    reason: "Browser adapter is not initialized".to_string(),
                };
            }
        }
        ToolKind::ObserveScreen | ToolKind::TranslateScreen | ToolKind::SummarizeContext | ToolKind::SaveMemory | ToolKind::CompleteTask => {}
    }

    if step.risk == ActionRisk::HighImpact && !perms.user_confirmed_high_impact {
        return ValidationOutcome {
            allowed: false,
            error_code: Some(BridgeErrorCode::HighImpactConfirmationRequired),
            reason: "Explicit user confirmation required for high-impact action".to_string(),
        };
    }

    ValidationOutcome {
        allowed: true,
        error_code: None,
        reason: "Action validated".to_string(),
    }
}
