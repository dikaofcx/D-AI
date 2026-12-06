use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
pub struct Bounds {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

impl Bounds {
    pub fn width(&self) -> i32 {
        (self.right - self.left).max(0)
    }

    pub fn height(&self) -> i32 {
        (self.bottom - self.top).max(0)
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct TextItem {
    pub text: String,
    #[serde(default)]
    pub bounds: Option<Bounds>,
    #[serde(default)]
    pub source: String,
    #[serde(default)]
    pub clickable: bool,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub node_id: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub content_description: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub editable: Option<bool>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct Observation {
    #[serde(default)]
    pub observation_id: String,
    #[serde(default)]
    pub timestamp: i64,
    #[serde(default)]
    pub display_width: i32,
    #[serde(default)]
    pub display_height: i32,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub package_name: Option<String>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub window_title: Option<String>,
    #[serde(default)]
    pub source_types: Vec<String>,
    #[serde(default)]
    pub texts: Vec<TextItem>,
    #[serde(default)]
    pub limitations: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct Capabilities {
    #[serde(default)]
    pub accessibility: bool,
    #[serde(default)]
    pub overlay: bool,
    #[serde(default)]
    pub capture: bool,
    #[serde(default)]
    pub internet: bool,
    #[serde(default)]
    pub notifications: bool,
}

impl Observation {
    pub fn visible_text(&self) -> String {
        self.texts
            .iter()
            .map(|item| item.text.trim())
            .filter(|text| !text.is_empty())
            .collect::<Vec<_>>()
            .join("\n")
    }

    pub fn normalized_text(&self) -> String {
        normalize(&self.visible_text())
    }

    pub fn find_by_node(&self, node_id: &str) -> Option<&TextItem> {
        self.texts.iter().find(|item| item.node_id.as_deref() == Some(node_id))
    }

    pub fn find_by_text(&self, needle: &str) -> Option<&TextItem> {
        let needle = normalize(needle);
        self.texts.iter().find(|item| normalize(&item.text) == needle)
    }

    pub fn editable_targets(&self) -> Vec<&TextItem> {
        self.texts
            .iter()
            .filter(|item| item.editable.unwrap_or(false) && item.node_id.is_some())
            .collect()
    }

    /// A cheap fingerprint used to detect that the screen changed between
    /// observation and action execution.
    pub fn signature(&self) -> u64 {
        let mut hash: u64 = 0xcbf2_9ce4_8422_2325;
        for item in &self.texts {
            for byte in normalize(&item.text).bytes() {
                hash ^= byte as u64;
                hash = hash.wrapping_mul(0x0000_0100_0000_01b3);
            }
        }
        if let Some(package) = &self.package_name {
            for byte in package.bytes() {
                hash ^= byte as u64;
                hash = hash.wrapping_mul(0x0000_0100_0000_01b3);
            }
        }
        hash
    }

    pub fn compact(&self) -> serde_json::Value {
        serde_json::json!({
            "observation_id": self.observation_id,
            "package": self.package_name,
            "window_title": self.window_title,
            "display": [self.display_width, self.display_height],
            "sources": self.source_types,
            "text_count": self.texts.len(),
            "limitations": self.limitations,
            "texts": self.texts.iter().take(80).collect::<Vec<_>>(),
        })
    }
}

/// Lowercase, strip punctuation and collapse whitespace so verification and
/// search can compare screen text robustly.
pub fn normalize(text: &str) -> String {
    let mut out = String::with_capacity(text.len());
    let mut space = false;
    for ch in text.chars() {
        if ch.is_alphanumeric() {
            out.extend(ch.to_lowercase());
            space = false;
        } else if !space {
            out.push(' ');
            space = true;
        }
    }
    out.trim().to_string()
}

pub fn significant_tokens(text: &str) -> Vec<String> {
    const STOPWORDS: &[&str] = &[
        "the", "a", "an", "and", "or", "to", "of", "in", "on", "is", "are", "be", "with", "for",
        "that", "this", "it", "as", "at", "by", "from", "dan", "yang", "di", "ke", "untuk", "dengan",
        "adalah", "ini", "itu", "atau", "pada", "akan", "telah", "sudah",
    ];
    normalize(text)
        .split_whitespace()
        .filter(|word| word.len() > 2 && !STOPWORDS.contains(word))
        .map(|word| word.to_string())
        .collect()
}
