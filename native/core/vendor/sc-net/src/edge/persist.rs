use std::collections::HashMap;
use std::path::Path;
use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};

use super::Tier;
use super::name::SERVICES;
use super::state::{Inner, OriginState, REVALIDATE, base_of};

const STATE_FILE: &str = "edge_state.json";

static TMP_SEQ: AtomicU64 = AtomicU64::new(0);

#[derive(Serialize, Deserialize, Default, Debug, PartialEq, Eq)]
pub struct Persisted {
    #[serde(default)]
    pub pins: HashMap<String, u64>,
    #[serde(default)]
    pub pro: Vec<String>,
}

pub fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |elapsed| elapsed.as_millis() as u64)
}

pub fn snapshot(inner: &Inner, now: Instant, now_ms: u64) -> Persisted {
    let pinned = || inner.origins.iter().filter(|(_, s)| s.pinned(now));
    let pins = pinned()
        .map(|(label, s)| {
            let left = s.until.saturating_duration_since(now).as_millis() as u64;
            (label.clone(), now_ms.saturating_add(left))
        })
        .collect();
    let mut pro: Vec<String> = pinned()
        .filter(|(_, s)| s.tier == Tier::Pro)
        .map(|(label, _)| label.clone())
        .collect();
    pro.sort();
    Persisted { pins, pro }
}

pub fn restore(inner: &mut Inner, persisted: Persisted, now: Instant, now_ms: u64) {
    for (label, until_ms) in persisted.pins {
        if until_ms <= now_ms || !SERVICES.contains(&label.as_str()) {
            continue;
        }
        let tier = if persisted.pro.contains(&label) {
            Tier::Pro
        } else {
            Tier::Relay
        };
        let base = base_of(&label);
        if tier <= base {
            continue;
        }
        let left = Duration::from_millis(until_ms - now_ms).min(REVALIDATE);
        inner.origins.insert(
            label,
            OriginState::pinned_until(base, tier, now + left, now),
        );
    }
}

pub fn load(dir: &Path) -> Persisted {
    std::fs::read(dir.join(STATE_FILE))
        .ok()
        .and_then(|bytes| serde_json::from_slice(&bytes).ok())
        .unwrap_or_default()
}

pub fn save(inner: &mut Inner) {
    let Some(dir) = inner.dir.clone() else { return };
    let Ok(bytes) = serde_json::to_vec(&snapshot(inner, Instant::now(), now_ms())) else {
        return;
    };
    inner.save_seq += 1;
    let save_seq = inner.save_seq;
    let save_lock = inner.save_lock.clone();
    let seq = TMP_SEQ.fetch_add(1, Ordering::Relaxed);
    std::thread::spawn(move || {
        if !dir.is_dir() {
            return;
        }
        let mut last = save_lock.lock().unwrap_or_else(|e| e.into_inner());
        if save_seq < *last {
            return;
        }
        let path = dir.join(STATE_FILE);
        let tmp = dir.join(format!("{STATE_FILE}.tmp-{}-{seq}", std::process::id()));
        if std::fs::write(&tmp, &bytes).is_ok() {
            if std::fs::rename(&tmp, &path).is_ok() {
                *last = save_seq;
            } else {
                let _ = std::fs::remove_file(&tmp);
            }
        }
    });
}
