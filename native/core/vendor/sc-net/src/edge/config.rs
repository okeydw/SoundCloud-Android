use std::collections::HashMap;
use std::time::Instant;

use serde::{Deserialize, Serialize};
use ts_rs::TS;

use super::Tier;
use super::name::{self, SERVICES};
use super::state::{Inner, REVALIDATE};

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct EdgeConfig {
    pub keys: HashMap<String, String>,
    pub relays: HashMap<String, Vec<String>>,
    pub origins: HashMap<String, String>,
    pub direct: Vec<String>,
    pub zones: Vec<String>,
    pub pro: Vec<String>,
    pub hints: HashMap<String, Tier>,
    #[ts(type = "Record<string, number>")]
    pub revalidate_in_ms: HashMap<String, u64>,
    #[ts(type = "number")]
    pub revalidate_ms: u64,
}

pub fn of(inner: &Inner, now: Instant) -> EdgeConfig {
    let nodes = inner.relay_nodes(now);
    EdgeConfig {
        keys: SERVICES
            .into_iter()
            .flat_map(|label| name::key_hosts(label).map(move |host| (host, label.to_string())))
            .collect(),
        relays: SERVICES
            .into_iter()
            .map(|label| {
                let hosts = nodes.iter().map(|node| name::relay_host(label, node));
                (label.to_string(), hosts.collect())
            })
            .collect(),
        origins: SERVICES
            .into_iter()
            .map(|label| (label.to_string(), name::plain_host(label)))
            .collect(),
        direct: SERVICES
            .into_iter()
            .filter(|label| name::has_direct(label))
            .map(str::to_string)
            .collect(),
        zones: name::OUR_ZONES.map(str::to_string).to_vec(),
        pro: inner.pro_routes(),
        hints: SERVICES
            .into_iter()
            .map(|label| (label.to_string(), inner.level(label, now)))
            .collect(),
        revalidate_in_ms: inner
            .origins
            .iter()
            .filter(|(_, state)| state.pinned(now))
            .map(|(label, state)| {
                let left = state.until.saturating_duration_since(now);
                (label.clone(), left.as_millis() as u64)
            })
            .collect(),
        revalidate_ms: REVALIDATE.as_millis() as u64,
    }
}
