use std::time::Instant;

use super::event::{Change, Event, Via};
use super::state::{Inner, REVALIDATE};
use super::{Edge, Hop, Tier, has_direct, label_of, name, persist, plain_host};
use crate::events::NetEvent;

const MEDIA: [&str; 5] = ["stream", "stream-star", "storage", "storage-star", "s3"];

impl Edge {
    pub fn note(&self, origin: &str, tier: Tier, ok: bool) {
        self.note_via(origin, tier, ok, Via::default());
    }

    pub fn note_hop(&self, hop: &Hop, ok: bool) {
        self.note_hop_kind(hop, ok, "");
    }

    pub fn note_hop_kind(&self, hop: &Hop, ok: bool, kind: &str) {
        let node = name::relay_node(&hop.url);
        let via = Via {
            node: node.as_deref(),
            kind,
        };
        self.note_via(&hop.origin, hop.tier, ok, via);
    }

    fn note_via(&self, origin: &str, tier: Tier, ok: bool, via: Via) {
        let event = Event::of(tier, ok);
        let failed = matches!(event, Event::DirectFailed);
        self.record(origin, failed, |inner, now| {
            inner.apply_via(origin, event, via, now)
        });
        if failed
            && has_direct(origin)
            && let Some(hook) = self.0.on_direct_fail.get()
        {
            hook(&plain_host(origin));
        }
    }

    pub fn note_delivered(&self, origin: &str, tier: Tier, bytes: u64) {
        let event = match tier {
            Tier::Direct => Event::DirectDelivered(bytes),
            Tier::Pro => Event::ProDelivered(bytes),
            Tier::Relay => return,
        };
        self.record(origin, false, |inner, now| inner.apply(origin, event, now));
    }

    pub fn note_hop_delivered(&self, hop: &Hop, bytes: u64) {
        self.note_delivered(&hop.origin, hop.tier, bytes);
    }

    pub fn note_media_silent(&self) {
        for label in MEDIA {
            self.record(label, false, |inner, now| {
                inner.apply(label, Event::ProSilent, now)
            });
        }
    }

    pub fn settle_network(&self) {
        self.lock().calm.settle(Instant::now());
    }

    pub fn route_up(&self, up: bool) {
        self.lock().calm.route(up, Instant::now());
    }

    pub fn settling(&self) -> bool {
        self.lock().calm.settling(Instant::now())
    }

    pub fn note_url(&self, url: &str, tier: Tier, ok: bool) {
        if let Some(label) = label_of(url) {
            self.note(label, tier, ok);
        }
    }

    pub fn note_url_delivered(&self, url: &str, tier: Tier, bytes: u64) {
        if let Some(label) = label_of(url) {
            self.note_delivered(label, tier, bytes);
        }
    }

    fn settle(&self, origin: &str, tier: Tier) {
        self.record(origin, true, |inner, now| inner.conclude(origin, tier, now));
    }

    fn record(&self, origin: &str, failed: bool, step: impl FnOnce(&mut Inner, Instant) -> Change) {
        if !name::SERVICES.contains(&origin) {
            return;
        }
        let (change, why) = {
            let mut inner = self.lock();
            let change = step(&mut inner, Instant::now());
            let mut why = String::new();
            if change != Change::None {
                persist::save(&mut inner);
                why = inner
                    .origins
                    .get(origin)
                    .map(|state| state.why.clone())
                    .unwrap_or_default();
            }
            (change, why)
        };
        let why = if why.is_empty() {
            String::new()
        } else {
            format!(": {why}")
        };
        let minutes = REVALIDATE.as_secs() / 60;
        match change {
            Change::Pinned => {
                tracing::info!("[Edge] {origin} -> relay for {minutes} min{why}");
                if failed {
                    let _ = self.0.events.send(NetEvent::AutoCheckRequested {
                        reason: "edge-pin".to_string(),
                    });
                }
            }
            Change::Escalated => {
                tracing::info!("[Edge] {origin} -> pro for {minutes} min{why}");
            }
            Change::Unpinned => {
                let back = if has_direct(origin) {
                    "direct"
                } else {
                    "relay"
                };
                tracing::info!("[Edge] {origin} -> {back}{why}");
            }
            Change::None => {}
        }
        if change != Change::None {
            self.announce();
        }
    }

    pub fn escalate_all(&self, why: &str) {
        for label in name::SERVICES {
            self.record(label, false, |inner, now| {
                inner.conclude_why(label, Tier::Pro, why, now)
            });
        }
    }

    pub fn escalate_relayed(&self, why: &str) {
        let relayed = self.lock().relayed(Instant::now());
        for label in relayed {
            self.record(label, false, |inner, now| {
                inner.conclude_why(label, Tier::Pro, why, now)
            });
        }
    }

    pub fn edge_note(&self, origin: &str, tier: Tier, ok: bool) {
        if ok && tier != Tier::Pro {
            self.settle(origin, tier);
        } else {
            self.note(origin, tier, ok);
        }
    }
}
