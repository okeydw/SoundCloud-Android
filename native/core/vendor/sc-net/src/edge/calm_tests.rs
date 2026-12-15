use std::time::{Duration, Instant};

use super::Edge;
use super::Tier;
use super::calm::SETTLE;
use super::event::{Change, Event, Via};
use super::state::{Inner, PROVEN_BYTES};

const STREAM: &str = "stream";

fn secs(n: u64) -> Duration {
    Duration::from_secs(n)
}

fn on(node: &str) -> Via<'_> {
    Via {
        node: Some(node),
        kind: "tls",
    }
}

fn pooled() -> Inner {
    let mut inner = Inner::default();
    inner.pool.relays = ["r1", "r2", "r3"].map(String::from).to_vec();
    inner
}

fn failures(inner: &mut Inner, nodes: &[&str], start: Instant, gap: u64) -> Vec<Change> {
    nodes
        .iter()
        .enumerate()
        .map(|(at, node)| {
            let now = start + secs(gap * at as u64);
            inner.apply_via(STREAM, Event::RelayFailed, on(node), now)
        })
        .collect()
}

#[test]
fn failures_while_the_route_is_gone_do_not_count() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.calm.route(false, now);
    let burst = failures(&mut inner, &["r1", "r2", "r3", "r1", "r2", "r3"], now, 2);
    assert!(burst.iter().all(|change| *change == Change::None));
    assert_eq!(inner.level(STREAM, now + secs(20)), Tier::Relay);
}

#[test]
fn failures_in_the_settle_window_after_a_wake_do_not_count() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.calm.settle(now);
    let burst = failures(&mut inner, &["r1", "r2", "r3", "r1", "r2", "r3"], now, 5);
    assert!(burst.iter().all(|change| *change == Change::None));
    assert_eq!(inner.level(STREAM, now + secs(30)), Tier::Relay);
}

#[test]
fn a_route_coming_back_opens_a_settle_window() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.calm.route(false, now);
    inner.calm.route(true, now + secs(10));
    let late = now + secs(20);
    assert!(inner.calm.settling(late));
    let burst = failures(&mut inner, &["r1", "r2", "r3"], late, 3);
    assert!(burst.iter().all(|change| *change == Change::None));
    assert!(!inner.calm.settling(now + secs(10) + SETTLE));
}

#[test]
fn after_the_settle_window_failures_count_again() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.calm.settle(now);
    let later = now + SETTLE + secs(1);
    let burst = failures(&mut inner, &["r1", "r2", "r3"], later, 3);
    assert_eq!(burst.last(), Some(&Change::Escalated));
}

#[test]
fn every_tier_failing_at_once_is_a_dead_network_not_a_dead_relay() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.apply_via(STREAM, Event::ProFailed, Via::default(), now);
    let burst = failures(&mut inner, &["r1", "r2", "r3"], now, 3);
    assert!(burst.iter().all(|change| *change == Change::None));
    assert_eq!(inner.level(STREAM, now + secs(8)), Tier::Relay);
}

#[test]
fn a_success_anywhere_means_the_network_is_alive() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.apply_via(STREAM, Event::ProFailed, Via::default(), now);
    inner.apply_via("api", Event::ProWon, Via::default(), now + secs(1));
    let burst = failures(&mut inner, &["r1", "r2", "r3"], now + secs(1), 3);
    assert_eq!(burst.last(), Some(&Change::Escalated));
}

#[test]
fn failures_on_one_node_demote_it_and_keep_the_service_on_the_relays() {
    let now = Instant::now();
    let mut inner = pooled();
    let burst = failures(&mut inner, &["r1", "r1", "r1", "r1", "r1", "r1"], now, 2);
    assert!(burst.iter().all(|change| *change == Change::None));
    let later = now + secs(12);
    assert_eq!(inner.level(STREAM, later), Tier::Relay);
    assert_eq!(inner.relay_nodes(later), ["r2", "r3", "r1"]);
}

#[test]
fn a_demoted_node_comes_back_after_a_win_or_its_penalty() {
    let now = Instant::now();
    let mut inner = pooled();
    inner.apply_via(STREAM, Event::RelayFailed, on("r1"), now);
    assert_eq!(inner.relay_nodes(now), ["r2", "r3", "r1"]);
    inner.apply_via(STREAM, Event::RelayWon, on("r1"), now + secs(1));
    assert_eq!(inner.relay_nodes(now + secs(1)), ["r1", "r2", "r3"]);
    inner.apply_via(STREAM, Event::RelayFailed, on("r2"), now + secs(2));
    assert_eq!(inner.relay_nodes(now + secs(2)), ["r1", "r3", "r2"]);
    assert_eq!(inner.relay_nodes(now + secs(70)), ["r1", "r2", "r3"]);
}

#[test]
fn a_win_on_any_node_clears_the_failures_of_the_others() {
    let now = Instant::now();
    let mut inner = pooled();
    failures(&mut inner, &["r1", "r2"], now, 3);
    inner.apply_via(STREAM, Event::RelayWon, on("r3"), now + secs(6));
    let more = failures(&mut inner, &["r1", "r2"], now + secs(7), 3);
    assert!(more.iter().all(|change| *change == Change::None));
}

#[test]
fn every_node_failing_in_the_window_escalates_and_the_log_names_them() {
    let now = Instant::now();
    let mut inner = pooled();
    let burst = failures(&mut inner, &["r1", "r2", "r3"], now, 3);
    assert_eq!(burst.last(), Some(&Change::Escalated));
    let why = &inner.origins[STREAM].why;
    for node in ["r1/tls", "r2/tls", "r3/tls"] {
        assert!(why.contains(node), "{why}");
    }
    assert_eq!(inner.level(STREAM, now + secs(7)), Tier::Pro);
}

#[test]
fn failures_that_spread_over_more_than_the_window_do_not_add_up() {
    let now = Instant::now();
    let mut inner = pooled();
    let burst = failures(&mut inner, &["r1", "r2", "r3"], now, 40);
    assert!(burst.iter().all(|change| *change == Change::None));
}

#[test]
fn silent_media_on_pro_rolls_the_tier_back_after_the_threshold() {
    let now = Instant::now();
    let mut inner = Inner::default();
    inner.conclude_why(STREAM, Tier::Pro, "test", now);
    let mut changes = Vec::new();
    for turn in 0..3 {
        inner.apply(STREAM, Event::ProWon, now);
        changes.push(inner.apply(STREAM, Event::ProSilent, now + secs(turn)));
    }
    assert_eq!(changes, [Change::None, Change::None, Change::Unpinned]);
    assert_eq!(inner.level(STREAM, now + secs(3)), Tier::Relay);
    assert!(inner.origins[STREAM].why.contains("silent"));
}

#[test]
fn bytes_that_arrive_on_pro_forgive_the_silence() {
    let now = Instant::now();
    let mut inner = Inner::default();
    inner.conclude(STREAM, Tier::Pro, now);
    inner.apply(STREAM, Event::ProSilent, now);
    inner.apply(STREAM, Event::ProSilent, now);
    inner.apply(STREAM, Event::ProDelivered(PROVEN_BYTES), now);
    assert_eq!(inner.apply(STREAM, Event::ProSilent, now), Change::None);
    assert_eq!(inner.level(STREAM, now), Tier::Pro);
}

#[test]
fn silence_on_a_service_that_is_not_on_pro_is_ignored() {
    let now = Instant::now();
    let mut inner = Inner::default();
    for _ in 0..5 {
        assert_eq!(inner.apply(STREAM, Event::ProSilent, now), Change::None);
    }
    assert!(inner.origins.is_empty());
}

#[test]
fn the_edge_reads_the_node_from_the_hop_and_puts_a_failed_one_last() {
    let edge = Edge::default();
    edge.set_pool(vec!["r1".into(), "r2".into()], Vec::new());
    let hops = edge.plan("https://stream.scnative.dev/x");
    let first = hops.iter().find(|hop| hop.tier == Tier::Relay).unwrap();
    assert!(first.url.contains(".r1."));
    edge.note_hop(first, false);
    assert_eq!(edge.relay_pool(), ["r2", "r1"]);
}

#[test]
fn the_edge_settles_on_a_wake_and_reports_it() {
    let edge = Edge::default();
    assert!(!edge.settling());
    edge.settle_network();
    assert!(edge.settling());
    edge.route_up(false);
    assert!(edge.settling());
}
