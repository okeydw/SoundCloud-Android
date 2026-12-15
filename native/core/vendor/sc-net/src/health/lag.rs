const ROUNDS_TO_ESCALATE: u8 = 2;

#[derive(Default)]
pub struct Lag {
    streak: u8,
}

impl Lag {
    pub fn round(&mut self, lagging: bool, settling: bool) -> bool {
        if !lagging || settling {
            self.streak = 0;
            return false;
        }
        self.streak = self.streak.saturating_add(1);
        self.streak >= ROUNDS_TO_ESCALATE
    }

    pub fn reset(&mut self) {
        self.streak = 0;
    }
}

#[cfg(test)]
mod tests {
    use std::time::{Duration, SystemTime};

    use super::Lag;
    use crate::edge::{Edge, overslept};

    const INTERVAL: Duration = Duration::from_secs(300);

    #[test]
    fn one_lagging_round_does_not_escalate_two_in_a_row_do() {
        let mut lag = Lag::default();
        assert!(!lag.round(true, false));
        assert!(lag.round(true, false));
    }

    #[test]
    fn a_good_round_between_forgives_the_first() {
        let mut lag = Lag::default();
        assert!(!lag.round(true, false));
        assert!(!lag.round(false, false));
        assert!(!lag.round(true, false));
    }

    #[test]
    fn rounds_inside_the_settle_window_never_count() {
        let mut lag = Lag::default();
        for _ in 0..10 {
            assert!(!lag.round(true, true));
        }
        assert!(!lag.round(true, false));
    }

    #[test]
    fn a_round_that_starts_far_after_the_last_one_is_a_wake_and_settles_the_edge() {
        let edge = Edge::default();
        let mut lag = Lag::default();
        let last = SystemTime::now();
        assert!(!lag.round(true, edge.settling()));

        let woke = last + INTERVAL + Duration::from_secs(3600);
        assert!(overslept(last, woke, INTERVAL));
        edge.settle_network();
        lag.reset();
        assert!(edge.settling());
        assert!(!lag.round(true, edge.settling()));
        assert!(!lag.round(true, edge.settling()));
        assert!(!lag.round(true, edge.settling()));
    }

    #[test]
    fn a_round_on_time_is_not_a_wake() {
        let last = SystemTime::now();
        assert!(!overslept(last, last + INTERVAL, INTERVAL));
        assert!(!overslept(
            last,
            last + INTERVAL + Duration::from_secs(10),
            INTERVAL
        ));
    }
}
