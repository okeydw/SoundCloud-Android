use std::collections::VecDeque;
use std::sync::{Arc, Mutex};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use sc_diag::diag::Service;
use serde::{Deserialize, Serialize};
use ts_rs::TS;

use crate::edge::Tier;
use crate::fail::FailKind;

pub const CAPACITY: usize = 300;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub enum Role {
    Primary,
    Failover,
    Hedge,
}

impl Role {
    pub fn of_index(index: usize) -> Self {
        if index == 0 {
            Self::Primary
        } else {
            Self::Failover
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            Self::Primary => "primary",
            Self::Failover => "failover",
            Self::Hedge => "hedge",
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct PathEvent {
    #[ts(type = "number")]
    pub at_ms: u64,
    pub origin: String,
    pub tier: Tier,
    pub role: Role,
    pub ok: bool,
    pub status: Option<u16>,
    pub fail: Option<FailKind>,
    pub ms: Option<u32>,
    pub source: String,
}

#[derive(Clone, Debug)]
pub struct Attempt {
    pub at_ms: u64,
    pub trace: String,
    pub span: String,
    pub debug: bool,
    pub service: Service,
    pub method: String,
    pub path: String,
    pub hop: String,
    pub origin: String,
    pub tier: Tier,
    pub role: Role,
    pub source: &'static str,
    pub status: u16,
    pub ms: u32,
    pub error: Option<String>,
    pub fail: Option<FailKind>,
    pub bytes: u64,
}

impl Attempt {
    pub fn ok(&self) -> bool {
        self.fail.is_none() && self.status < 500 && self.status != 421
    }

    pub fn to_path_event(&self) -> PathEvent {
        PathEvent {
            at_ms: self.at_ms,
            ok: self.ok(),
            origin: self.origin.clone(),
            tier: self.tier,
            role: self.role,
            status: (self.status != 0).then_some(self.status),
            fail: self.fail,
            ms: Some(self.ms),
            source: self.source.to_string(),
        }
    }
}

#[derive(Clone, Default)]
pub struct AttemptRing(Arc<Mutex<VecDeque<Attempt>>>);

impl AttemptRing {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn record(&self, attempt: Attempt) {
        let mut ring = self.0.lock().unwrap_or_else(|poison| poison.into_inner());
        if ring.len() >= CAPACITY {
            ring.pop_front();
        }
        ring.push_back(attempt);
    }

    pub fn newest_first(&self, limit: usize) -> Vec<Attempt> {
        self.0
            .lock()
            .unwrap_or_else(|poison| poison.into_inner())
            .iter()
            .rev()
            .take(limit)
            .cloned()
            .collect()
    }

    pub fn oldest_first(&self) -> Vec<Attempt> {
        self.0
            .lock()
            .unwrap_or_else(|poison| poison.into_inner())
            .iter()
            .cloned()
            .collect()
    }

    pub fn recent_paths(&self, limit: usize) -> Vec<PathEvent> {
        self.newest_first(CAPACITY)
            .into_iter()
            .filter(|attempt| !attempt.origin.is_empty())
            .take(limit)
            .map(|attempt| attempt.to_path_event())
            .collect()
    }
}

pub fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_or(0, |elapsed| elapsed.as_millis() as u64)
}

pub fn millis(elapsed: Duration) -> u32 {
    elapsed.as_millis().min(u32::MAX as u128) as u32
}

pub fn service_of(host: &str) -> Service {
    let first = host.split('.').next().unwrap_or(host);
    if first.starts_with("api") {
        Service::Api
    } else if first.starts_with("stream") {
        Service::Stream
    } else if first.starts_with("storage") || first.starts_with("s3") {
        Service::Storage
    } else if first.starts_with("pay") {
        Service::Pay
    } else if first.starts_with("images") {
        Service::Images
    } else {
        Service::Other
    }
}

pub fn hop_label(host: &str, tier: Tier) -> String {
    match tier {
        Tier::Direct => "direct".to_string(),
        Tier::Relay => node_label(host, 'r').unwrap_or("relay").to_string(),
        Tier::Pro => node_label(host, 'p').unwrap_or("pro").to_string(),
    }
}

fn node_label(host: &str, prefix: char) -> Option<&str> {
    host.split('.').find(|label| {
        label.strip_prefix(prefix).is_some_and(|digits| {
            !digits.is_empty() && digits.bytes().all(|byte| byte.is_ascii_digit())
        })
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample(origin: &str, status: u16, fail: Option<FailKind>) -> Attempt {
        Attempt {
            at_ms: 1,
            trace: "t".repeat(32),
            span: "s".repeat(16),
            debug: false,
            service: Service::Api,
            method: "GET".to_string(),
            path: "/me".to_string(),
            hop: "direct".to_string(),
            origin: origin.to_string(),
            tier: Tier::Direct,
            role: Role::Primary,
            source: "api",
            status,
            ms: 5,
            error: None,
            fail,
            bytes: 0,
        }
    }

    #[test]
    fn the_ring_keeps_the_newest_three_hundred() {
        let ring = AttemptRing::new();
        for status in 0..(CAPACITY as u16 + 20) {
            ring.record(sample("attempt-ring.scnative.dev", status, None));
        }
        let all = ring.oldest_first();
        assert_eq!(all.len(), CAPACITY);
        assert!(all.iter().all(|attempt| attempt.status >= 20));
        assert_eq!(all.last().unwrap().status, CAPACITY as u16 + 19);
        assert_eq!(ring.newest_first(5).len(), 5);
    }

    #[test]
    fn services_and_hops_are_named_from_hosts() {
        assert_eq!(service_of("api-star.scnative.dev"), Service::Api);
        assert_eq!(service_of("stream.r2.relay.scnative.dev"), Service::Stream);
        assert_eq!(service_of("s3.scnative.dev"), Service::Storage);
        assert_eq!(service_of("example.com"), Service::Other);
        assert_eq!(hop_label("stream.r2.relay.scnative.dev", Tier::Relay), "r2");
        assert_eq!(hop_label("p1.pro.scnative.dev", Tier::Pro), "p1");
        assert_eq!(hop_label("api.scnative.dev", Tier::Direct), "direct");
        assert_eq!(hop_label("r2.relay.scnative.dev", Tier::Relay), "r2");
        assert_eq!(hop_label("stream.relay.scnative.dev", Tier::Relay), "relay");
        assert_eq!(hop_label("pro.scnative.dev", Tier::Pro), "pro");
    }

    #[test]
    fn ok_follows_the_net_check_rule() {
        assert!(sample("api", 200, None).ok());
        assert!(!sample("api", 502, None).ok());
        assert!(!sample("api", 421, None).ok());
        assert!(!sample("api", 0, Some(FailKind::Reset)).ok());
    }

    #[test]
    fn the_net_check_reads_the_attempt_ring() {
        let ring = AttemptRing::new();
        let origin = "paths-view.scnative.dev";
        let mut first = sample(origin, 0, Some(FailKind::Reset));
        first.tier = Tier::Relay;
        first.role = Role::Hedge;
        first.source = "audio";
        first.ms = 12;
        ring.record(first);
        let mut second = sample(origin, 502, None);
        second.tier = Tier::Relay;
        second.role = Role::Hedge;
        second.source = "audio";
        second.ms = 12;
        ring.record(second);
        ring.record(sample("", 200, None));
        let mine = ring.recent_paths(300);
        assert_eq!(mine.len(), 2);
        assert_eq!(mine[0].status, Some(502));
        assert!(!mine[0].ok);
        assert_eq!(mine[1].fail, Some(FailKind::Reset));
        assert_eq!(mine[1].status, None);
        assert_eq!(mine[1].ms, Some(12));
        assert_eq!(mine[1].role, Role::Hedge);
        assert!(mine.iter().all(|event| !event.origin.is_empty()));
    }
}
