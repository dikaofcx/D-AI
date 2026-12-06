use serde::{Deserialize, Serialize};

use crate::observation::{normalize, Capabilities};
use crate::protocol::{ActionKind, ActionSpec, RiskLevel};

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ValidationResult {
    pub allowed: bool,
    pub requires_confirmation: bool,
    pub risk: RiskLevel,
    pub reason: String,
}

impl ValidationResult {
    fn deny(reason: impl Into<String>, risk: RiskLevel) -> Self {
        ValidationResult {
            allowed: false,
            requires_confirmation: false,
            risk,
            reason: reason.into(),
        }
    }

    fn allow(risk: RiskLevel, reason: impl Into<String>) -> Self {
        ValidationResult {
            allowed: true,
            requires_confirmation: matches!(risk, RiskLevel::High),
            risk,
            reason: reason.into(),
        }
    }
}

/// Actions that change the outside world in a way that is hard to undo.
pub fn is_high_impact(action: &ActionSpec) -> bool {
    if !matches!(
        action.kind,
        ActionKind::Click | ActionKind::ClickText | ActionKind::SetText
    ) {
        return false;
    }
    const RISKY: &[&str] = &[
        "send", "submit", "pay", "purchase", "buy", "checkout", "transfer", "order", "delete",
        "remove", "uninstall", "block", "report", "post", "publish", "share", "upload", "subscribe",
        "unsubscribe", "call", "dial", "confirm", "logout", "reset", "password", "kirim", "bayar",
        "beli", "hapus", "transfer", "pesan", "unggah", "unggah", "bagikan", "langganan", "telepon",
        "konfirmasi", "keluar", "sandi", "kata sandi",
    ];
    let haystack = normalize(&format!(
        "{} {} {}",
        action.target.clone().unwrap_or_default(),
        action.text.clone().unwrap_or_default(),
        action.value.clone().unwrap_or_default()
    ));
    RISKY
        .iter()
        .any(|needle| haystack.split_whitespace().any(|word| word == *needle))
}

pub fn validate(action: &ActionSpec, caps: &Capabilities) -> ValidationResult {
    let needs_accessibility = matches!(
        action.kind,
        ActionKind::Click
            | ActionKind::ClickText
            | ActionKind::SetText
            | ActionKind::Scroll
            | ActionKind::Back
            | ActionKind::Home
            | ActionKind::OpenApp
    );
    if needs_accessibility && !caps.accessibility {
        return ValidationResult::deny("accessibility service is not enabled", RiskLevel::Low);
    }

    let needs_internet = matches!(
        action.kind,
        ActionKind::OpenUrl | ActionKind::ExtractPage | ActionKind::Translate
    );
    if needs_internet && !caps.internet {
        return ValidationResult::deny("no network connection for this action", RiskLevel::Low);
    }

    if action.kind == ActionKind::Observe && !caps.accessibility && !caps.capture {
        return ValidationResult::deny(
            "screen observation needs accessibility or capture permission",
            RiskLevel::Low,
        );
    }

    match action.kind {
        ActionKind::Click => {
            if action.target.as_deref().unwrap_or("").trim().is_empty() {
                return ValidationResult::deny("click needs a target node", RiskLevel::Low);
            }
        }
        ActionKind::ClickText => {
            if action.text.as_deref().unwrap_or("").trim().is_empty() {
                return ValidationResult::deny("click_text needs visible text", RiskLevel::Low);
            }
        }
        ActionKind::SetText => {
            if action.target.as_deref().unwrap_or("").trim().is_empty() {
                return ValidationResult::deny("set_text needs a target field", RiskLevel::Low);
            }
            if action.value.is_none() && action.text.is_none() {
                return ValidationResult::deny("set_text needs a value", RiskLevel::Low);
            }
        }
        ActionKind::OpenUrl => {
            let url = action.url.as_deref().unwrap_or("").trim();
            if !(url.starts_with("https://") || url.starts_with("http://")) {
                return ValidationResult::deny("open_url needs an http(s) URL", RiskLevel::Low);
            }
        }
        ActionKind::OpenApp => {
            if action.package_name.as_deref().unwrap_or("").trim().is_empty() {
                return ValidationResult::deny("open_app needs a package name", RiskLevel::Low);
            }
        }
        ActionKind::Scroll => {
            if let Some(direction) = &action.direction {
                if !matches!(direction.as_str(), "up" | "down" | "left" | "right") {
                    return ValidationResult::deny("scroll direction must be up, down, left or right", RiskLevel::Low);
                }
            }
        }
        _ => {}
    }

    if is_high_impact(action) {
        ValidationResult::allow(
            RiskLevel::High,
            "high-impact action needs explicit user confirmation",
        )
    } else {
        ValidationResult::allow(RiskLevel::Low, "action allowed")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn caps(accessibility: bool) -> Capabilities {
        Capabilities {
            accessibility,
            internet: true,
            ..Default::default()
        }
    }

    #[test]
    fn click_without_accessibility_is_rejected() {
        let action = ActionSpec {
            kind: ActionKind::Click,
            target: Some("n1".into()),
            ..Default::default()
        };
        let result = validate(&action, &caps(false));
        assert!(!result.allowed);
        assert_eq!(result.reason.contains("accessibility"), true);
    }

    #[test]
    fn click_without_target_is_rejected() {
        let action = ActionSpec {
            kind: ActionKind::Click,
            ..Default::default()
        };
        assert!(!validate(&action, &caps(true)).allowed);
    }

    #[test]
    fn high_impact_click_needs_confirmation() {
        let action = ActionSpec {
            kind: ActionKind::ClickText,
            text: Some("Send message".into()),
            ..Default::default()
        };
        let result = validate(&action, &caps(true));
        assert!(result.allowed);
        assert!(result.requires_confirmation);
        assert_eq!(result.risk, RiskLevel::High);
    }

    #[test]
    fn open_url_requires_http_scheme() {
        let action = ActionSpec {
            kind: ActionKind::OpenUrl,
            url: Some("javascript:alert(1)".into()),
            ..Default::default()
        };
        assert!(!validate(&action, &caps(true)).allowed);
    }

    #[test]
    fn ordinary_click_is_allowed_without_confirmation() {
        let action = ActionSpec {
            kind: ActionKind::ClickText,
            text: Some("Settings".into()),
            ..Default::default()
        };
        let result = validate(&action, &caps(true));
        assert!(result.allowed);
        assert!(!result.requires_confirmation);
    }
}
