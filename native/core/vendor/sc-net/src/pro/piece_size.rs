use std::sync::Mutex;
use std::sync::atomic::{AtomicUsize, Ordering};
use std::time::Duration;

use tokio::time::Instant;

pub const START_PIECE: usize = 8 * 1024;
pub const MAX_PIECE: usize = 64 * 1024;
pub const SMALLEST_PIECE: usize = 3 * 1024;
pub const GROW_AFTER: usize = 16;
pub const CEILING_HOLDS: Duration = Duration::from_secs(600);

struct Ceiling {
    size: usize,
    until: Option<Instant>,
}

pub struct PieceSize {
    size: AtomicUsize,
    ceiling: Mutex<Ceiling>,
    landed: AtomicUsize,
}

impl PieceSize {
    pub fn new() -> Self {
        Self {
            size: AtomicUsize::new(START_PIECE),
            ceiling: Mutex::new(Ceiling {
                size: MAX_PIECE,
                until: None,
            }),
            landed: AtomicUsize::new(0),
        }
    }

    pub fn get(&self) -> usize {
        self.size.load(Ordering::Relaxed)
    }

    pub fn failed(&self, size: usize) {
        self.landed.store(0, Ordering::Relaxed);
        let smaller = (size / 2).max(SMALLEST_PIECE);
        let mut ceiling = self.ceiling();
        ceiling.size = ceiling.size.min(smaller);
        ceiling.until = Some(Instant::now() + CEILING_HOLDS);
        drop(ceiling);
        self.size.fetch_min(smaller, Ordering::Relaxed);
    }

    fn ceiling(&self) -> std::sync::MutexGuard<'_, Ceiling> {
        self.ceiling
            .lock()
            .unwrap_or_else(|poison| poison.into_inner())
    }

    fn probed_ceiling(&self) -> usize {
        let mut ceiling = self.ceiling();
        let now = Instant::now();
        if ceiling.until.is_some_and(|until| now >= until) {
            ceiling.size = (ceiling.size * 2).min(MAX_PIECE);
            ceiling.until = (ceiling.size < MAX_PIECE).then_some(now + CEILING_HOLDS);
        }
        ceiling.size
    }

    pub fn landed(&self, size: usize) {
        let ceiling = self.probed_ceiling();
        if size != self.get() || size >= ceiling {
            return;
        }
        if self.landed.fetch_add(1, Ordering::Relaxed) + 1 < GROW_AFTER {
            return;
        }
        self.landed.store(0, Ordering::Relaxed);
        let _ = self.size.compare_exchange(
            size,
            (size * 2).min(ceiling),
            Ordering::Relaxed,
            Ordering::Relaxed,
        );
    }
}

impl Default for PieceSize {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn grow_fully(sizes: &PieceSize) {
        for _ in 0..16 * GROW_AFTER {
            sizes.landed(sizes.get());
        }
    }

    #[tokio::test(start_paused = true)]
    async fn a_cut_holds_the_ceiling_for_ten_minutes_then_one_step_may_be_probed() {
        let sizes = PieceSize::new();
        grow_fully(&sizes);
        assert_eq!(sizes.get(), MAX_PIECE);
        sizes.failed(MAX_PIECE);
        assert_eq!(sizes.get(), 32 * 1024);
        grow_fully(&sizes);
        assert_eq!(sizes.get(), 32 * 1024);

        tokio::time::advance(CEILING_HOLDS - Duration::from_secs(1)).await;
        grow_fully(&sizes);
        assert_eq!(sizes.get(), 32 * 1024);

        tokio::time::advance(Duration::from_secs(2)).await;
        grow_fully(&sizes);
        assert_eq!(sizes.get(), MAX_PIECE);
    }

    #[tokio::test(start_paused = true)]
    async fn a_network_that_keeps_cutting_stays_small() {
        let sizes = PieceSize::new();
        sizes.failed(16 * 1024);
        assert_eq!(sizes.get(), 8 * 1024);
        for _ in 0..5 {
            tokio::time::advance(CEILING_HOLDS + Duration::from_secs(1)).await;
            grow_fully(&sizes);
            assert_eq!(sizes.get(), 16 * 1024);
            sizes.failed(16 * 1024);
            assert_eq!(sizes.get(), 8 * 1024);
        }
        grow_fully(&sizes);
        assert_eq!(sizes.get(), 8 * 1024);
    }
}
