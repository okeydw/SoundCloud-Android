use std::collections::HashMap;
use std::time::Instant;

use super::Tier;
use super::carried::pro_route;
use super::name::{self, SERVICES};
use super::state::{BOOTSTRAP_NODE, BOOTSTRAP_PRO_NODE, INHERIT, Inner, OriginState, base_of};

impl Inner {
    #[cfg(test)]
    pub fn pinned(&self, origin: &str, now: Instant) -> bool {
        self.level(origin, now) != base_of(origin)
    }

    pub fn level(&self, origin: &str, now: Instant) -> Tier {
        self.resolved(origin)
            .map_or(base_of(origin), |state| state.level(now))
    }

    fn resolved(&self, origin: &str) -> Option<&OriginState> {
        if let Some(state) = self.origins.get(origin) {
            return Some(state);
        }
        let (_, source) = INHERIT.iter().find(|(inherits, _)| *inherits == origin)?;
        self.origins.get(*source)
    }

    pub fn relayed(&self, now: Instant) -> Vec<&'static str> {
        SERVICES
            .into_iter()
            .filter(|label| self.level(label, now) == Tier::Relay)
            .collect()
    }

    pub fn relay_nodes(&self, now: Instant) -> Vec<String> {
        if self.pool.relays.is_empty() {
            return vec![BOOTSTRAP_NODE.to_string()];
        }
        let mut nodes = self.pool.relays.clone();
        let behind = |map: &HashMap<String, Instant>, node: &String| {
            map.get(node).is_some_and(|until| now < *until)
        };
        nodes.sort_by_key(|node| {
            (
                behind(&self.slow_relays, node),
                behind(&self.failed_nodes, node),
            )
        });
        nodes
    }

    pub fn demote_relays(&mut self, nodes: &[String], until: Instant) {
        self.slow_relays = nodes.iter().map(|node| (node.clone(), until)).collect();
    }

    pub fn pro_hosts(&self) -> Vec<String> {
        if self.pool.pros.is_empty() {
            return vec![name::pro_host(BOOTSTRAP_PRO_NODE)];
        }
        self.pool
            .pros
            .iter()
            .map(|node| name::pro_host(node))
            .collect()
    }

    pub fn pro_routes(&self) -> Vec<String> {
        self.pro_hosts()
            .iter()
            .map(|host| pro_route(&format!("https://{host}")))
            .collect()
    }
}
