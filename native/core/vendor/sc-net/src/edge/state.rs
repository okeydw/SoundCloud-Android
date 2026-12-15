use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use super::Tier;
use super::calm::Calm;
use super::event::{Change, Event, Via};
use super::name;
use super::relay_log::RelayLog;

pub const REVALIDATE: Duration = Duration::from_secs(600);
pub const PROVEN_BYTES: u64 = 64 * 1024;
pub const BOOTSTRAP_NODE: &str = "r1";

pub const BOOTSTRAP_PRO_NODE: &str = "p1";
const DIRECT_FAIL_THRESHOLD: u8 = 2;
const RELAY_WIN_THRESHOLD: u8 = 2;
const RELAY_FAIL_THRESHOLD: usize = 3;
const RELAY_DEAD_AFTER: Duration = Duration::from_secs(5);
const PRO_FAIL_THRESHOLD: u8 = 3;
const NODE_PENALTY: Duration = Duration::from_secs(60);

pub const INHERIT: &[(&str, &str)] = &[("storage", "stream"), ("storage-star", "stream-star")];

pub fn base_of(label: &str) -> Tier {
    if name::has_direct(label) {
        Tier::Direct
    } else {
        Tier::Relay
    }
}

pub struct OriginState {
    pub tier: Tier,
    pub base: Tier,
    pub until: Instant,
    pub direct_fails: u8,
    relay_wins: u8,
    relay_log: RelayLog,
    pro_fails: u8,
    pro_silent: u8,
    pub why: String,
    last_at: Instant,
}

impl OriginState {
    fn new(base: Tier, now: Instant) -> Self {
        Self {
            tier: base,
            base,
            until: now,
            direct_fails: 0,
            relay_wins: 0,
            relay_log: RelayLog::default(),
            pro_fails: 0,
            pro_silent: 0,
            why: String::new(),
            last_at: now,
        }
    }

    pub fn pinned_until(base: Tier, tier: Tier, until: Instant, now: Instant) -> Self {
        Self {
            tier,
            until,
            ..Self::new(base, now)
        }
    }

    pub fn level(&self, now: Instant) -> Tier {
        if now < self.until {
            self.tier
        } else {
            self.base
        }
    }

    pub fn pinned(&self, now: Instant) -> bool {
        self.level(now) != self.base
    }

    fn refresh(&mut self, now: Instant) {
        if self.tier != self.base && now >= self.until {
            self.tier = self.base;
            self.clear();
        } else if now.saturating_duration_since(self.last_at) >= REVALIDATE {
            self.clear();
        }
        self.last_at = now;
    }

    fn clear(&mut self) {
        self.direct_fails = 0;
        self.relay_wins = 0;
        self.relay_log.clear();
        self.pro_fails = 0;
        self.pro_silent = 0;
    }

    fn pin(&mut self, now: Instant, why: &str) -> Change {
        self.tier = Tier::Relay;
        self.until = now + REVALIDATE;
        self.clear();
        self.why = why.to_string();
        Change::Pinned
    }

    fn escalate(&mut self, now: Instant, why: &str) -> Change {
        self.tier = Tier::Pro;
        self.until = now + REVALIDATE;
        self.clear();
        self.why = why.to_string();
        Change::Escalated
    }

    fn unpin(&mut self, why: &str) -> Change {
        self.tier = self.base;
        self.clear();
        self.why = why.to_string();
        Change::Unpinned
    }

    fn relay_is_dead(&self, now: Instant, nodes: &[String]) -> bool {
        self.relay_log.len() >= RELAY_FAIL_THRESHOLD
            && self.relay_log.lasting(now, RELAY_DEAD_AFTER)
            && self.relay_log.covers(nodes)
    }

    fn due(&self) -> bool {
        self.direct_fails >= DIRECT_FAIL_THRESHOLD || self.relay_wins >= RELAY_WIN_THRESHOLD
    }
}

#[derive(Default)]
pub struct Pool {
    pub relays: Vec<String>,
    pub calls: Vec<(String, f64)>,
    pub pros: Vec<String>,
}

#[derive(Default)]
pub struct Inner {
    pub origins: HashMap<String, OriginState>,
    pub pool: Pool,
    pub slow_relays: HashMap<String, Instant>,
    pub dir: Option<PathBuf>,
    pub save_seq: u64,
    pub save_lock: Arc<Mutex<u64>>,
    pub failed_nodes: HashMap<String, Instant>,
    pub calm: Calm,
}

impl Inner {
    pub fn apply(&mut self, origin: &str, event: Event, now: Instant) -> Change {
        self.apply_via(origin, event, Via::default(), now)
    }

    pub fn apply_via(&mut self, origin: &str, event: Event, via: Via, now: Instant) -> Change {
        self.calm.observe(event, now);
        if event.failure() && self.calm.quiet(now) {
            return Change::None;
        }
        self.note_node(event, via.node, now);
        let base = base_of(origin);
        if !event.counts(base) && !self.origins.contains_key(origin) {
            return Change::None;
        }
        let nodes = self.relay_nodes(now);
        let state = self
            .origins
            .entry(origin.to_string())
            .or_insert_with(|| OriginState::new(base, now));
        state.refresh(now);
        match event {
            Event::DirectFailed => state.direct_fails = state.direct_fails.saturating_add(1),
            Event::DirectAnswered => state.relay_wins = 0,
            Event::DirectDelivered(bytes) => {
                state.clear();
                if bytes >= PROVEN_BYTES && state.tier != state.base {
                    return state.unpin("direct delivered");
                }
            }
            Event::RelayWon => {
                state.relay_wins = state.relay_wins.saturating_add(1);
                state.relay_log.clear();
            }
            Event::RelayFailed => {
                state.relay_log.push(via.node, via.kind, now);
                if state.tier == Tier::Relay && state.relay_is_dead(now, &nodes) {
                    let why = format!("relays failed: {}", state.relay_log.summary());
                    return state.escalate(now, &why);
                }
            }
            Event::ProWon => state.pro_fails = 0,
            Event::ProFailed => {
                state.pro_fails = state.pro_fails.saturating_add(1);
                if state.tier == Tier::Pro && state.pro_fails >= PRO_FAIL_THRESHOLD {
                    let why = format!("pro failed {} times", state.pro_fails);
                    return state.unpin(&why);
                }
            }
            Event::ProSilent => {
                if state.tier == Tier::Pro {
                    state.pro_silent = state.pro_silent.saturating_add(1);
                    if state.pro_silent >= PRO_FAIL_THRESHOLD {
                        let why = format!("pro media silent {} times", state.pro_silent);
                        return state.unpin(&why);
                    }
                }
            }
            Event::ProDelivered(bytes) => {
                if bytes >= PROVEN_BYTES {
                    state.pro_fails = 0;
                    state.pro_silent = 0;
                }
            }
        }
        if state.tier == Tier::Direct && state.due() {
            return state.pin(now, "relays won over direct");
        }
        Change::None
    }

    fn note_node(&mut self, event: Event, node: Option<&str>, now: Instant) {
        let Some(node) = node else {
            return;
        };
        match event {
            Event::RelayFailed => {
                self.failed_nodes
                    .insert(node.to_string(), now + NODE_PENALTY);
            }
            Event::RelayWon => {
                self.failed_nodes.remove(node);
            }
            _ => {}
        }
    }

    pub fn conclude(&mut self, origin: &str, tier: Tier, now: Instant) -> Change {
        self.conclude_why(origin, tier, "", now)
    }

    pub fn conclude_why(&mut self, origin: &str, tier: Tier, why: &str, now: Instant) -> Change {
        let base = base_of(origin);
        let tier = tier.max(base);
        if tier == base && !self.origins.contains_key(origin) {
            return Change::None;
        }
        let state = self
            .origins
            .entry(origin.to_string())
            .or_insert_with(|| OriginState::new(base, now));
        state.refresh(now);
        match (tier, state.tier) {
            (Tier::Relay, Tier::Direct) => state.pin(now, why),
            (Tier::Direct, Tier::Relay) => state.unpin(why),
            (Tier::Pro, Tier::Direct | Tier::Relay) => state.escalate(now, why),
            _ => Change::None,
        }
    }
}
