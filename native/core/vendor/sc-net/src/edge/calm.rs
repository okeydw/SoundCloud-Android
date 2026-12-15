use std::time::{Duration, Instant, SystemTime};

use super::event::Event;

pub const SETTLE: Duration = Duration::from_secs(45);
pub const WAKE_SLACK: Duration = Duration::from_secs(20);
const OFFLINE_WINDOW: Duration = Duration::from_secs(15);

pub fn overslept(last: SystemTime, now: SystemTime, expected: Duration) -> bool {
    now.duration_since(last)
        .is_ok_and(|gap| gap > expected + WAKE_SLACK)
}

#[derive(Default)]
pub struct Calm {
    until: Option<Instant>,
    route_down: bool,
    ok_at: Option<Instant>,
    relay_failed_at: Option<Instant>,
    pro_failed_at: Option<Instant>,
}

impl Calm {
    pub fn settle(&mut self, now: Instant) {
        self.until = Some(now + SETTLE);
    }

    pub fn route(&mut self, up: bool, now: Instant) {
        if !up {
            self.route_down = true;
        } else if self.route_down {
            self.route_down = false;
            self.settle(now);
        }
    }

    pub fn observe(&mut self, event: Event, now: Instant) {
        match event {
            Event::DirectAnswered
            | Event::DirectDelivered(_)
            | Event::RelayWon
            | Event::ProWon
            | Event::ProDelivered(_) => {
                self.ok_at = Some(now);
                self.route_down = false;
            }
            Event::RelayFailed => self.relay_failed_at = Some(now),
            Event::ProFailed | Event::ProSilent => self.pro_failed_at = Some(now),
            Event::DirectFailed => {}
        }
    }

    pub fn settling(&self, now: Instant) -> bool {
        self.route_down || self.until.is_some_and(|until| now < until)
    }

    pub fn quiet(&self, now: Instant) -> bool {
        self.settling(now) || self.offline(now)
    }

    fn offline(&self, now: Instant) -> bool {
        let recent = |at: Option<Instant>| {
            at.is_some_and(|at| now.saturating_duration_since(at) < OFFLINE_WINDOW)
        };
        recent(self.relay_failed_at) && recent(self.pro_failed_at) && !recent(self.ok_at)
    }
}
