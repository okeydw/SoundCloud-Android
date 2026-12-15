use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, UdpSocket};
use std::sync::Arc;
use std::time::{Duration, SystemTime};

use tokio::sync::Notify;

use crate::edge::{Edge, overslept};

const POLL_INTERVAL: Duration = Duration::from_secs(10);
const ROUTE_TARGET_V4: SocketAddr = SocketAddr::new(IpAddr::V4(Ipv4Addr::new(1, 1, 1, 1)), 443);
const ROUTE_TARGET_V6: SocketAddr = SocketAddr::new(
    IpAddr::V6(Ipv6Addr::new(0x2606, 0x4700, 0x4700, 0, 0, 0, 0, 0x1111)),
    443,
);

pub async fn run(nudge: Arc<Notify>, edge: Edge) {
    watch(nudge, edge, primary_route).await
}

async fn watch(nudge: Arc<Notify>, edge: Edge, route: impl Fn() -> Option<IpAddr>) {
    let mut watch = Watch::new(route());
    let mut interval = tokio::time::interval(POLL_INTERVAL);
    interval.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Delay);
    let mut last = SystemTime::now();
    let mut was_up = route().is_some();

    loop {
        interval.tick().await;
        let now = SystemTime::now();
        let current = route();
        if current.is_some() != was_up {
            was_up = current.is_some();
            edge.route_up(was_up);
        }
        if overslept(last, now, POLL_INTERVAL) {
            tracing::info!("[Net] woke from sleep, failures do not count for a while");
            edge.settle_network();
            nudge.notify_one();
        }
        last = now;
        if watch.moved(current) {
            edge.settle_network();
            nudge.notify_one();
        }
    }
}

fn primary_route() -> Option<IpAddr> {
    local_address(Ipv4Addr::UNSPECIFIED.into(), ROUTE_TARGET_V4)
        .or_else(|| local_address(Ipv6Addr::UNSPECIFIED.into(), ROUTE_TARGET_V6))
}

fn local_address(bind: IpAddr, target: SocketAddr) -> Option<IpAddr> {
    let socket = UdpSocket::bind((bind, 0)).ok()?;
    socket.connect(target).ok()?;
    let local = socket.local_addr().ok()?.ip();
    (!local.is_unspecified()).then_some(local)
}

struct Watch {
    settled: Option<IpAddr>,
    seen: Option<IpAddr>,
}

impl Watch {
    fn new(route: Option<IpAddr>) -> Self {
        Self {
            settled: route,
            seen: route,
        }
    }

    fn moved(&mut self, route: Option<IpAddr>) -> bool {
        let moved = route == self.seen && route != self.settled;
        if moved {
            self.settled = route;
        }
        self.seen = route;
        moved
    }
}

#[cfg(test)]
mod tests {
    use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
    use std::sync::Arc;
    use std::sync::atomic::{AtomicUsize, Ordering};

    use tokio::sync::Notify;

    use super::{POLL_INTERVAL, Watch, primary_route, watch};
    use crate::edge::Edge;

    const HOME: Option<IpAddr> = Some(IpAddr::V4(Ipv4Addr::new(192, 168, 1, 23)));
    const VPN: Option<IpAddr> = Some(IpAddr::V4(Ipv4Addr::new(10, 8, 0, 2)));
    const V6_ONLY: Option<IpAddr> =
        Some(IpAddr::V6(Ipv6Addr::new(0x2001, 0xdb8, 0, 0, 0, 0, 0, 2)));

    #[test]
    fn a_steady_route_never_moves() {
        let mut watch = Watch::new(HOME);
        assert!((0..100).all(|_| !watch.moved(HOME)));
    }

    #[test]
    fn an_ipv6_only_route_is_a_route_and_moves_like_any_other() {
        let mut watch = Watch::new(V6_ONLY);
        assert!((0..20).all(|_| !watch.moved(V6_ONLY)));
        assert!(!watch.moved(HOME));
        assert!(watch.moved(HOME));
    }

    #[test]
    fn a_route_that_drops_for_one_poll_is_not_a_network_change() {
        let mut watch = Watch::new(HOME);
        for _ in 0..50 {
            assert!(!watch.moved(None));
            assert!(!watch.moved(HOME));
        }
    }

    #[test]
    fn a_route_that_flips_every_poll_never_settles() {
        let mut watch = Watch::new(HOME);
        for _ in 0..50 {
            assert!(!watch.moved(VPN));
            assert!(!watch.moved(HOME));
        }
    }

    #[test]
    fn a_new_route_moves_once_it_holds_for_two_polls() {
        let mut watch = Watch::new(HOME);
        assert!(!watch.moved(VPN));
        assert!(watch.moved(VPN));
        assert!(!watch.moved(VPN));
        assert!(!watch.moved(None));
        assert!(watch.moved(None));
        assert!(!watch.moved(HOME));
        assert!(watch.moved(HOME));
    }

    #[test]
    fn the_route_is_a_stable_address_of_this_machine() {
        let Some(route) = primary_route() else {
            return;
        };
        let interfaces = if_addrs::get_if_addrs().unwrap();
        assert!(
            interfaces
                .iter()
                .any(|interface| !interface.is_loopback() && interface.ip() == route)
        );
        assert!((0..20).all(|_| primary_route() == Some(route)));
    }

    #[tokio::test(start_paused = true)]
    async fn a_blinking_route_sends_no_nudge() {
        let nudge = Arc::new(Notify::new());
        let polls = Arc::new(AtomicUsize::new(0));
        let counter = polls.clone();
        tokio::spawn(watch(nudge.clone(), Edge::default(), move || {
            let poll = counter.fetch_add(1, Ordering::SeqCst);
            if poll.is_multiple_of(2) { HOME } else { None }
        }));

        let nudged = tokio::time::timeout(POLL_INTERVAL * 60, nudge.notified()).await;
        assert!(nudged.is_err());
        assert!(polls.load(Ordering::SeqCst) >= 60);
    }

    #[tokio::test(start_paused = true)]
    async fn a_real_route_change_sends_one_nudge() {
        let nudge = Arc::new(Notify::new());
        let polls = Arc::new(AtomicUsize::new(0));
        let counter = polls.clone();
        tokio::spawn(watch(nudge.clone(), Edge::default(), move || {
            if counter.fetch_add(1, Ordering::SeqCst) < 5 {
                HOME
            } else {
                VPN
            }
        }));

        let nudged = tokio::time::timeout(POLL_INTERVAL * 10, nudge.notified()).await;
        assert!(nudged.is_ok());
        let again = tokio::time::timeout(POLL_INTERVAL * 60, nudge.notified()).await;
        assert!(again.is_err());
    }
}
