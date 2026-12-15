use serde::{Deserialize, Serialize};
use ts_rs::TS;

use crate::edge::EdgeConfig;

#[derive(Clone, Debug, Serialize, Deserialize, TS)]
#[serde(rename_all = "camelCase")]
#[ts(rename_all = "camelCase")]
pub struct HealthSummary {
    pub topology_version: u32,
    pub relays: usize,
    pub calls: usize,
    pub samples: usize,
    pub reachable: usize,
    pub relays_down: bool,
    pub relays_lag: bool,
    pub end_to_end: String,
    pub delivered: bool,
    #[ts(type = "number")]
    pub elapsed_ms: u64,
}

#[derive(Clone, Debug)]
pub enum NetEvent {
    EdgeConfigChanged(Box<EdgeConfig>),
    AutoCheckRequested { reason: String },
    HealthRound(HealthSummary),
}
