const SECRET_PREFIXES: &[&str] = &[
    "sk-", "sk-ant-", "sk-or-", "AIza", "ghp_", "gho_", "github_pat_", "xoxb-", "xoxp-", "eyJ",
];

pub fn is_sensitive_key(key: &str) -> bool {
    let key = key.to_lowercase();
    ["key", "token", "secret", "password", "sandi", "authorization", "credential"]
        .iter()
        .any(|needle| key.contains(needle))
}

fn looks_like_secret(token: &str) -> bool {
    let trimmed = token.trim_matches(|c: char| !c.is_ascii_alphanumeric() && c != '-' && c != '_');
    if trimmed.len() < 12 {
        return false;
    }
    SECRET_PREFIXES
        .iter()
        .any(|prefix| trimmed.starts_with(prefix))
        || (trimmed.len() >= 32
            && trimmed.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_')
            && trimmed.chars().any(|c| c.is_ascii_digit())
            && trimmed.chars().any(|c| c.is_ascii_uppercase()))
}

fn is_email(token: &str) -> bool {
    let trimmed = token.trim_matches(|c: char| !c.is_ascii_alphanumeric() && c != '@' && c != '.' && c != '_' && c != '-' && c != '+');
    match trimmed.split_once('@') {
        Some((local, domain)) => {
            !local.is_empty() && domain.contains('.') && domain.len() > 3 && !local.contains(' ')
        }
        None => false,
    }
}

fn is_phone(token: &str) -> bool {
    let digits = token.chars().filter(|c| c.is_ascii_digit()).count();
    let other = token
        .chars()
        .filter(|c| !c.is_ascii_digit() && !matches!(c, '+' | '-' | ' ' | '(' | ')'))
        .count();
    digits >= 9 && digits <= 15 && other == 0 && (token.starts_with('+') || digits >= 10)
}

/// Replace credentials and personal identifiers with stable placeholders so
/// text can be logged or sent to a model without leaking them.
pub fn redact(text: &str) -> String {
    text.split_whitespace()
        .map(|token| {
            if looks_like_secret(token) {
                "[REDACTED_SECRET]"
            } else if is_email(token) {
                "[REDACTED_EMAIL]"
            } else if is_phone(token) {
                "[REDACTED_PHONE]"
            } else {
                token
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

pub fn redact_pairs(value: &serde_json::Value) -> serde_json::Value {
    match value {
        serde_json::Value::Object(map) => {
            let mut out = serde_json::Map::new();
            for (key, val) in map {
                if is_sensitive_key(key) {
                    out.insert(key.clone(), serde_json::Value::String("[REDACTED]".into()));
                } else {
                    out.insert(key.clone(), redact_pairs(val));
                }
            }
            serde_json::Value::Object(out)
        }
        serde_json::Value::Array(items) => {
            serde_json::Value::Array(items.iter().map(redact_pairs).collect())
        }
        serde_json::Value::String(s) => serde_json::Value::String(redact(s)),
        other => other.clone(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn redacts_api_keys() {
        assert_eq!(redact("key sk-proj-abcdefghijklmnop"), "key [REDACTED_SECRET]");
        assert_eq!(redact("use AIzaSyA1234567890abcdefg"), "use [REDACTED_SECRET]");
    }

    #[test]
    fn redacts_email_and_phone() {
        assert_eq!(redact("mail me at dika@example.com"), "mail me at [REDACTED_EMAIL]");
        assert_eq!(redact("call +6281234567890 now"), "call [REDACTED_PHONE] now");
    }

    #[test]
    fn keeps_normal_words() {
        assert_eq!(redact("open the settings app"), "open the settings app");
    }

    #[test]
    fn sensitive_keys_are_detected() {
        assert!(is_sensitive_key("api_key"));
        assert!(is_sensitive_key("Authorization"));
        assert!(!is_sensitive_key("display_name"));
    }

    #[test]
    fn redacts_nested_json() {
        let value = serde_json::json!({"api_key": "sk-x", "nested": {"note": "tok sk-proj-aaaaaaaaaaaa"}});
        let out = redact_pairs(&value);
        assert_eq!(out["api_key"], "[REDACTED]");
    }
}
