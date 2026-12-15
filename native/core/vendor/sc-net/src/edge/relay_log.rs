use std::collections::BTreeMap;
use std::time::{Duration, Instant};

const WINDOW: Duration = Duration::from_secs(30);
const KEEP: usize = 32;
const ANY_NODE: &str = "*";

struct Failure {
    node: String,
    kind: String,
    at: Instant,
}

#[derive(Default)]
pub struct RelayLog(Vec<Failure>);

impl RelayLog {
    pub fn push(&mut self, node: Option<&str>, kind: &str, now: Instant) {
        self.0
            .retain(|failure| now.saturating_duration_since(failure.at) < WINDOW);
        if self.0.len() == KEEP {
            self.0.remove(0);
        }
        self.0.push(Failure {
            node: node.unwrap_or(ANY_NODE).to_string(),
            kind: if kind.is_empty() { "failed" } else { kind }.to_string(),
            at: now,
        });
    }

    pub fn clear(&mut self) {
        self.0.clear();
    }

    pub fn len(&self) -> usize {
        self.0.len()
    }

    pub fn lasting(&self, now: Instant, span: Duration) -> bool {
        self.0
            .first()
            .is_some_and(|first| now.saturating_duration_since(first.at) >= span)
    }

    pub fn covers(&self, nodes: &[String]) -> bool {
        self.0.iter().any(|failure| failure.node == ANY_NODE)
            || nodes
                .iter()
                .all(|node| self.0.iter().any(|failure| &failure.node == node))
    }

    pub fn summary(&self) -> String {
        let mut counted: BTreeMap<(&str, &str), usize> = BTreeMap::new();
        for failure in &self.0 {
            *counted
                .entry((failure.node.as_str(), failure.kind.as_str()))
                .or_default() += 1;
        }
        counted
            .iter()
            .map(|((node, kind), count)| format!("{node}/{kind} x{count}"))
            .collect::<Vec<_>>()
            .join(", ")
    }
}
