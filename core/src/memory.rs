use serde::{Deserialize, Serialize};

use crate::error::{CoreError, Result};
use crate::observation::significant_tokens;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum MemoryKind {
    Preference,
    Fact,
    Procedure,
    Note,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MemoryRecord {
    pub id: String,
    pub kind: MemoryKind,
    pub key: String,
    pub value: String,
    #[serde(default)]
    pub tags: Vec<String>,
    #[serde(default = "default_importance")]
    pub importance: f32,
    #[serde(default)]
    pub created_at: i64,
    #[serde(default)]
    pub updated_at: i64,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub source_task_id: Option<String>,
}

fn default_importance() -> f32 {
    0.5
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct MemoryStore {
    #[serde(default)]
    pub records: Vec<MemoryRecord>,
    #[serde(default = "default_capacity")]
    pub capacity: usize,
}

fn default_capacity() -> usize {
    500
}

pub fn search(store: &MemoryStore, query: &str, limit: usize) -> Vec<MemoryRecord> {
    let tokens = significant_tokens(query);
    if tokens.is_empty() {
        return Vec::new();
    }
    let mut scored: Vec<(f64, &MemoryRecord)> = store
        .records
        .iter()
        .filter_map(|record| {
            let haystack = format!(
                "{} {} {} {}",
                record.key,
                record.value,
                record.tags.join(" "),
                format!("{:?}", record.kind)
            )
            .to_lowercase();
            let matches = tokens
                .iter()
                .filter(|token| haystack.contains(token.as_str()))
                .count();
            if matches == 0 {
                return None;
            }
            let coverage = matches as f64 / tokens.len() as f64;
            let recency = record.updated_at as f64 / 1e12;
            Some((coverage * 0.7 + record.importance as f64 * 0.3 + recency, record))
        })
        .collect();
    scored.sort_by(|a, b| b.0.partial_cmp(&a.0).unwrap_or(std::cmp::Ordering::Equal));
    scored
        .into_iter()
        .take(limit.max(1))
        .map(|(_, record)| record.clone())
        .collect()
}

pub fn upsert(store: &mut MemoryStore, record: MemoryRecord, now: i64) -> Result<MemoryRecord> {
    if record.key.trim().is_empty() {
        return Err(CoreError::Invalid("memory key is empty".into()));
    }
    if record.value.trim().is_empty() {
        return Err(CoreError::Invalid("memory value is empty".into()));
    }
    let mut record = record;
    if record.id.trim().is_empty() {
        record.id = uuid::Uuid::new_v4().to_string();
    }
    if record.created_at == 0 {
        record.created_at = now;
    }
    record.updated_at = now;
    record.importance = record.importance.clamp(0.0, 1.0);

    if let Some(existing) = store
        .records
        .iter_mut()
        .find(|r| r.kind == record.kind && r.key.eq_ignore_ascii_case(&record.key))
    {
        existing.value = record.value.clone();
        existing.tags = record.tags.clone();
        existing.importance = record.importance.max(existing.importance);
        existing.updated_at = now;
        if record.source_task_id.is_some() {
            existing.source_task_id = record.source_task_id.clone();
        }
        let saved = existing.clone();
        return Ok(saved);
    }

    store.records.push(record.clone());
    enforce_capacity(store);
    Ok(record)
}

pub fn forget(store: &mut MemoryStore, id: &str) -> bool {
    let before = store.records.len();
    store.records.retain(|r| r.id != id);
    before != store.records.len()
}

/// Keep the store bounded: drop the lowest-value, oldest records first.
pub fn enforce_capacity(store: &mut MemoryStore) {
    let capacity = store.capacity.max(10);
    if store.records.len() <= capacity {
        return;
    }
    store.records.sort_by(|a, b| {
        let av = a.importance + (a.updated_at as f64 / 1e13) as f32;
        let bv = b.importance + (b.updated_at as f64 / 1e13) as f32;
        bv.partial_cmp(&av).unwrap_or(std::cmp::Ordering::Equal)
    });
    store.records.truncate(capacity);
}

#[cfg(test)]
mod tests {
    use super::*;

    fn record(key: &str, value: &str) -> MemoryRecord {
        MemoryRecord {
            id: String::new(),
            kind: MemoryKind::Fact,
            key: key.into(),
            value: value.into(),
            tags: vec!["profile".into()],
            importance: 0.5,
            created_at: 0,
            updated_at: 0,
            source_task_id: None,
        }
    }

    #[test]
    fn upsert_replaces_same_key_instead_of_duplicating() {
        let mut store = MemoryStore::default();
        upsert(&mut store, record("home city", "Bandung"), 1).unwrap();
        upsert(&mut store, record("home city", "Jakarta"), 2).unwrap();
        assert_eq!(store.records.len(), 1);
        assert_eq!(store.records[0].value, "Jakarta");
    }

    #[test]
    fn search_finds_by_value_and_tags() {
        let mut store = MemoryStore::default();
        upsert(&mut store, record("meeting time", "every monday 9am"), 1).unwrap();
        upsert(&mut store, record("coffee", "oat milk latte"), 2).unwrap();
        let hits = search(&store, "when is my meeting", 5);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].key, "meeting time");
    }

    #[test]
    fn empty_query_returns_nothing() {
        let mut store = MemoryStore::default();
        upsert(&mut store, record("k", "v"), 1).unwrap();
        assert!(search(&store, "  ", 5).is_empty());
    }

    #[test]
    fn rejects_blank_values() {
        let mut store = MemoryStore::default();
        assert!(upsert(&mut store, record("k", "   "), 1).is_err());
    }

    #[test]
    fn capacity_keeps_important_records() {
        let mut store = MemoryStore {
            records: Vec::new(),
            capacity: 10,
        };
        for i in 0..20 {
            let mut r = record(&format!("k{i}"), "v");
            r.importance = if i == 3 { 1.0 } else { 0.1 };
            upsert(&mut store, r, i as i64).unwrap();
        }
        assert!(store.records.len() <= 10);
        assert!(store.records.iter().any(|r| r.key == "k3"));
    }

    #[test]
    fn forget_removes_by_id() {
        let mut store = MemoryStore::default();
        let saved = upsert(&mut store, record("k", "v"), 1).unwrap();
        assert!(forget(&mut store, &saved.id));
        assert!(store.records.is_empty());
    }
}
