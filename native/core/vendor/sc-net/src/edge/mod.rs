mod calm;
mod carried;
mod config;
mod event;
mod name;
mod notes;
mod persist;
pub(crate) mod plan;
mod relay_log;
mod routing;
mod state;

#[cfg(test)]
mod calm_tests;
#[cfg(test)]
mod media_plan_tests;
#[cfg(test)]
mod name_tests;
#[cfg(test)]
mod plan_tests;
#[cfg(test)]
mod state_tests;

use std::path::PathBuf;
use std::sync::{Arc, Mutex, MutexGuard, OnceLock};
use std::time::{Duration, Instant};

use serde::{Deserialize, Serialize};
use tokio::sync::broadcast;
use ts_rs::TS;

use self::plan::Pro;
use self::state::Inner;
use crate::events::NetEvent;
use crate::pro::MOST_BODY;

pub use self::calm::overslept;
pub use self::carried::{Carried, carried, pro_route, through_pro};
pub use self::config::EdgeConfig;
pub use self::name::{
    IMAGES, Key, call_host, has_direct, key_of, key_of_host, label_of, plain_host, relay_host,
};

const STATUS_HOST: &str = "status.getsoundcloud.app";

type SuspectHook = Arc<dyn Fn(&str) + Send + Sync>;

#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Debug, Serialize, Deserialize, TS)]
#[serde(rename_all = "lowercase")]
#[ts(rename_all = "lowercase")]
pub enum Tier {
    Direct,
    Relay,
    Pro,
}

#[derive(Clone, Debug)]
pub struct Hop {
    pub url: String,
    pub tier: Tier,
    pub origin: String,
}

impl Hop {
    pub fn unplanned(url: &str) -> Self {
        Self {
            url: url.to_string(),
            tier: Tier::Direct,
            origin: String::new(),
        }
    }

    pub fn tier_label(&self) -> &'static str {
        match self.tier {
            Tier::Direct => "direct",
            Tier::Relay => "relay",
            Tier::Pro => "pro",
        }
    }
}

struct Shared {
    inner: Mutex<Inner>,
    events: broadcast::Sender<NetEvent>,
    on_direct_fail: OnceLock<SuspectHook>,
}

#[derive(Clone)]
pub struct Edge(Arc<Shared>);

impl Default for Edge {
    fn default() -> Self {
        let (events, _) = broadcast::channel(64);
        Self::new(None, events)
    }
}

impl Edge {
    pub fn new(data_dir: Option<PathBuf>, events: broadcast::Sender<NetEvent>) -> Self {
        let mut inner = Inner::default();
        if let Some(dir) = data_dir {
            let loaded = persist::load(&dir);
            inner.dir = Some(dir);
            persist::restore(&mut inner, loaded, Instant::now(), persist::now_ms());
        }
        Self(Arc::new(Shared {
            inner: Mutex::new(inner),
            events,
            on_direct_fail: OnceLock::new(),
        }))
    }

    pub(crate) fn attach_direct_fail_hook(&self, hook: SuspectHook) {
        let _ = self.0.on_direct_fail.set(hook);
    }

    fn lock(&self) -> MutexGuard<'_, Inner> {
        self.0
            .inner
            .lock()
            .unwrap_or_else(|poison| poison.into_inner())
    }

    pub fn set_pool(&self, relays: Vec<String>, calls: Vec<(String, f64)>) {
        let mut inner = self.lock();
        if !relays.is_empty() {
            inner.pool.relays = relays;
        }
        if !calls.is_empty() {
            inner.pool.calls = calls;
        }
    }

    pub fn relay_pool(&self) -> Vec<String> {
        self.lock().relay_nodes(Instant::now())
    }

    pub fn demote_relays(&self, nodes: &[String], penalty: Duration) {
        self.lock().demote_relays(nodes, Instant::now() + penalty);
        self.announce();
    }

    pub fn call_pool(&self) -> Vec<(String, f64)> {
        self.lock().pool.calls.clone()
    }

    pub fn relay_hosts(&self, label: &str) -> Vec<String> {
        self.relay_pool()
            .iter()
            .map(|node| relay_host(label, node))
            .collect()
    }

    pub fn primary_relay_host(&self, label: &str) -> String {
        let nodes = self.relay_pool();
        relay_host(
            label,
            nodes.first().map_or(state::BOOTSTRAP_NODE, String::as_str),
        )
    }

    pub fn set_pros(&self, nodes: Vec<String>) {
        let mut inner = self.lock();
        if !nodes.is_empty() {
            inner.pool.pros = nodes;
        }
    }

    pub fn pro_hosts(&self) -> Vec<String> {
        self.lock().pro_hosts()
    }

    pub fn plan(&self, url: &str) -> Vec<Hop> {
        plan::plan_in(&self.lock(), url, Pro::Last, Instant::now())
    }

    pub fn upload_plan(&self, url: &str) -> Vec<Hop> {
        self.upload_plan_of(url, u64::MAX)
    }

    pub fn upload_plan_of(&self, url: &str, bytes: u64) -> Vec<Hop> {
        let pro = if bytes > MOST_BODY as u64 {
            Pro::Never
        } else {
            Pro::Last
        };
        plan::plan_in(&self.lock(), url, pro, Instant::now())
    }

    pub fn media_plan(&self, url: &str) -> Vec<Hop> {
        plan::media_plan_in(&self.lock(), url, Instant::now())
    }

    pub fn audio_plan(&self, url: &str) -> Vec<Hop> {
        plan::plan_in(&self.lock(), url, Pro::WhenPinned, Instant::now())
    }

    pub fn expand_upstreams(&self, upstreams: &[String]) -> Vec<Hop> {
        upstreams.iter().flat_map(|url| self.plan(url)).collect()
    }

    pub fn zone_hosts(&self) -> Vec<String> {
        let inner = self.lock();
        let nodes = inner.relay_nodes(Instant::now());
        let mut hosts: Vec<String> = nodes
            .iter()
            .flat_map(|node| {
                name::SERVICES
                    .into_iter()
                    .map(move |label| relay_host(label, node))
            })
            .collect();
        hosts.extend(nodes.iter().map(|node| name::node_host(node)));
        hosts.extend(inner.pro_hosts());
        hosts.extend(
            inner
                .pool
                .calls
                .iter()
                .map(|(node, _)| name::call_host(node)),
        );
        hosts.push(plain_host(name::IMAGES));
        hosts.push(STATUS_HOST.to_string());
        hosts
    }

    pub fn is_known_host(&self, host: &str) -> bool {
        if host == STATUS_HOST
            || self.is_named_host(host)
            || self.pro_hosts().iter().any(|known| known == host)
        {
            return true;
        }
        let Some(rest) = host
            .strip_suffix(name::RELAY_ZONE)
            .and_then(|rest| rest.strip_suffix('.'))
        else {
            return false;
        };
        let (label, node) = match rest.split_once('.') {
            Some((label, node)) => (Some(label), node),
            None => (None, rest),
        };
        label.is_none_or(|label| name::SERVICES.contains(&label))
            && self.relay_pool().iter().any(|pooled| pooled == node)
    }

    pub fn is_our_host(&self, host: &str) -> bool {
        let zoned = [name::RELAY_ZONE, name::PRO_ZONE]
            .into_iter()
            .any(|zone| name::in_zone(host, zone));
        zoned || self.is_named_host(host)
    }

    fn is_named_host(&self, host: &str) -> bool {
        host == plain_host(name::IMAGES)
            || self
                .call_pool()
                .iter()
                .any(|(node, _)| name::call_host(node) == host)
    }

    pub fn announce(&self) {
        let _ = self
            .0
            .events
            .send(NetEvent::EdgeConfigChanged(Box::new(self.config())));
    }

    pub fn hop_ok(&self, hop: &Hop, resp: &wreq::Response) -> bool {
        let content_type = resp
            .headers()
            .get(wreq::header::CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("");
        let bad = transport_failure(hop.tier, resp.status().as_u16(), content_type);
        if bad {
            self.note_hop_kind(hop, false, "gateway");
        }
        !bad
    }

    pub fn pins(&self) -> Vec<(String, u64)> {
        let inner = self.lock();
        let now = Instant::now();
        let mut pins: Vec<(String, u64)> = inner
            .origins
            .iter()
            .filter(|(_, s)| s.pinned(now))
            .map(|(label, s)| {
                let left = s.until.saturating_duration_since(now).as_millis() as u64;
                (label.clone(), left)
            })
            .collect();
        pins.sort();
        pins
    }

    pub fn pro_pins(&self) -> Vec<String> {
        let inner = self.lock();
        let now = Instant::now();
        let mut pro: Vec<String> = inner
            .origins
            .iter()
            .filter(|(_, s)| s.level(now) == Tier::Pro)
            .map(|(label, _)| label.clone())
            .collect();
        pro.sort();
        pro
    }

    pub fn config(&self) -> EdgeConfig {
        config::of(&self.lock(), Instant::now())
    }
}

pub fn relay_url(url: &str, node: &str) -> Option<String> {
    name::on_host(url, &relay_host(label_of(url)?, node))
}

pub fn direct_url(url: &str) -> Option<String> {
    let label = label_of(url).filter(|label| has_direct(label))?;
    name::on_host(url, &plain_host(label))
}

pub fn relay_zone() -> &'static str {
    name::RELAY_ZONE
}

pub fn pro_zone() -> &'static str {
    name::PRO_ZONE
}

pub fn is_routed(url: &str) -> bool {
    label_of(url).is_some()
}

pub fn transport_failure(tier: Tier, status: u16, content_type: &str) -> bool {
    let gateway = matches!(status, 502..=504);
    let gateway_page = gateway && content_type.to_ascii_lowercase().contains("text/html");
    match tier {
        Tier::Direct => gateway_page,
        Tier::Relay | Tier::Pro => {
            status == 421 || gateway_page || (gateway && content_type.trim().is_empty())
        }
    }
}
