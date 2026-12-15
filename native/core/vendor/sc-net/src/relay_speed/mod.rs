mod meter;
mod probe;

#[cfg(test)]
mod tests;

use std::collections::HashMap;
use std::sync::{Arc, Mutex, MutexGuard};
use std::time::{Duration, Instant};

use wreq::Client;

use crate::edge::{self, Edge, Hop, Tier};

pub use self::meter::Meter;

const SLOW_SPEED: u64 = 96 * 1024;
const SLOW_IN_A_ROW: u8 = 2;
const CHECK_GAP: Duration = Duration::from_secs(120);
const EVEN_GAP: Duration = Duration::from_secs(600);
const PENALTY: Duration = Duration::from_secs(600);
const FASTER: f64 = 1.5;
const PROBE_BYTES: u64 = 512 * 1024;
const PROBE_TIMEOUT: Duration = Duration::from_secs(10);

#[derive(Default)]
struct Speed {
    slow_samples: HashMap<String, u8>,
    quiet_until: Option<Instant>,
}

impl Speed {
    fn sampled(&mut self, node: &str, speed: u64) -> bool {
        let in_a_row = self.slow_samples.entry(node.to_string()).or_default();
        *in_a_row = if speed < SLOW_SPEED { *in_a_row + 1 } else { 0 };
        if *in_a_row < SLOW_IN_A_ROW {
            return false;
        }
        *in_a_row = 0;
        true
    }

    fn check_due(&mut self, node: &str, pool: &[String], now: Instant) -> bool {
        let first = pool.len() >= 2 && pool[0] == node;
        if !first || self.quiet_until.is_some_and(|until| now < until) {
            return false;
        }
        self.quiet_until = Some(now + CHECK_GAP);
        true
    }

    fn even(&mut self, now: Instant) {
        self.quiet_until = Some(now + EVEN_GAP);
    }
}

struct Shared {
    speed: Mutex<Speed>,
    edge: Edge,
    client: Option<Client>,
}

#[derive(Clone)]
pub struct RelaySpeed(Arc<Shared>);

impl RelaySpeed {
    pub fn new(edge: Edge, probe_client: Option<Client>) -> Self {
        Self(Arc::new(Shared {
            speed: Mutex::new(Speed::default()),
            edge,
            client: probe_client,
        }))
    }

    fn lock(&self) -> MutexGuard<'_, Speed> {
        self.0
            .speed
            .lock()
            .unwrap_or_else(|poison| poison.into_inner())
    }

    pub fn meter(&self, hop: &Hop) -> Meter {
        Meter::of(hop, Some(self.clone()))
    }

    pub fn failed(&self, hop: &Hop) {
        if let Some(node) = node_of(hop) {
            self.slow(&node);
        }
    }

    pub(super) fn sampled(&self, node: &str, speed: u64) {
        let turned_slow = self.lock().sampled(node, speed);
        if turned_slow {
            self.slow(node);
        }
    }

    pub(super) fn slow(&self, node: &str) {
        let Some(client) = self.0.client.clone() else {
            return;
        };
        let pool = self.0.edge.relay_pool();
        let due = self.lock().check_due(node, &pool, Instant::now());
        if due {
            let this = self.clone();
            let current = node.to_string();
            tokio::spawn(async move {
                this.check(client, current, pool).await;
            });
        }
    }

    async fn check(&self, client: Client, current: String, pool: Vec<String>) {
        let speeds = probe::measure(&client, &pool).await;
        let slower = probe::slower(&current, &speeds);
        let measured = speeds
            .iter()
            .map(|(node, speed)| format!("{node}={}", speed / 1024))
            .collect::<Vec<_>>()
            .join(" ");
        if slower.is_empty() {
            self.lock().even(Instant::now());
            tracing::info!(
                "[RelaySpeed] {current} slow, {measured} KB/s: about even, no check for {} min",
                EVEN_GAP.as_secs() / 60
            );
            return;
        }
        self.0.edge.demote_relays(&slower, PENALTY);
        let first = self
            .0
            .edge
            .relay_pool()
            .into_iter()
            .next()
            .unwrap_or_default();
        tracing::info!(
            "[RelaySpeed] {current} slow, {measured} KB/s: {first} first, {} back for {} min",
            slower.join(","),
            PENALTY.as_secs() / 60
        );
    }
}

fn node_of(hop: &Hop) -> Option<String> {
    if hop.tier != Tier::Relay {
        return None;
    }
    let url = url::Url::parse(&hop.url).ok()?;
    let rest = url
        .host_str()?
        .strip_suffix(edge::relay_zone())?
        .strip_suffix('.')?;
    let (_, node) = rest.split_once('.')?;
    Some(node.to_string())
}
