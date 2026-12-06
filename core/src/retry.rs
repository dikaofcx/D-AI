use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ErrorClass {
    Network,
    Timeout,
    RateLimit,
    Provider,
    Permission,
    Unknown,
}

impl ErrorClass {
    pub fn from_status(status: u16) -> Self {
        match status {
            401 | 403 => ErrorClass::Provider,
            408 => ErrorClass::Timeout,
            429 => ErrorClass::RateLimit,
            500..=599 => ErrorClass::Provider,
            _ => ErrorClass::Unknown,
        }
    }
}

/// Retrying is only allowed for transient classes and when repeating the
/// request is safe (reads, not form submissions or payments).
pub fn should_retry(attempt: u32, class: ErrorClass, safe_to_repeat: bool) -> bool {
    const MAX_ATTEMPTS: u32 = 3;
    if attempt + 1 >= MAX_ATTEMPTS || !safe_to_repeat {
        return false;
    }
    matches!(class, ErrorClass::Network | ErrorClass::Timeout | ErrorClass::RateLimit)
}

pub fn backoff_ms(attempt: u32) -> u64 {
    let base = 400u64;
    let cap = 8_000u64;
    (base * 2u64.pow(attempt.min(5))).min(cap)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn network_errors_retry_three_times() {
        assert!(should_retry(0, ErrorClass::Network, true));
        assert!(should_retry(1, ErrorClass::Network, true));
        assert!(!should_retry(2, ErrorClass::Network, true));
    }

    #[test]
    fn unsafe_actions_never_retry() {
        assert!(!should_retry(0, ErrorClass::Network, false));
    }

    #[test]
    fn permission_errors_do_not_retry() {
        assert!(!should_retry(0, ErrorClass::Permission, true));
    }

    #[test]
    fn backoff_is_capped() {
        assert_eq!(backoff_ms(0), 400);
        assert_eq!(backoff_ms(10), 8_000);
    }
}
