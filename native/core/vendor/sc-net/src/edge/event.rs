use super::Tier;

#[derive(Clone, Copy, Debug)]
pub enum Event {
    DirectFailed,
    DirectAnswered,
    DirectDelivered(u64),
    RelayWon,
    RelayFailed,
    ProWon,
    ProFailed,
    ProSilent,
    ProDelivered(u64),
}

#[derive(Clone, Copy, Default)]
pub struct Via<'a> {
    pub node: Option<&'a str>,
    pub kind: &'a str,
}

impl Event {
    pub fn of(tier: Tier, ok: bool) -> Self {
        match (tier, ok) {
            (Tier::Direct, false) => Self::DirectFailed,
            (Tier::Direct, true) => Self::DirectAnswered,
            (Tier::Relay, true) => Self::RelayWon,
            (Tier::Relay, false) => Self::RelayFailed,
            (Tier::Pro, true) => Self::ProWon,
            (Tier::Pro, false) => Self::ProFailed,
        }
    }

    pub(super) fn failure(self) -> bool {
        matches!(
            self,
            Self::DirectFailed | Self::RelayFailed | Self::ProFailed | Self::ProSilent
        )
    }

    pub(super) fn counts(self, base: Tier) -> bool {
        match base {
            Tier::Direct => matches!(self, Self::DirectFailed | Self::RelayWon),
            Tier::Relay | Tier::Pro => matches!(self, Self::RelayFailed),
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Change {
    None,
    Pinned,
    Escalated,
    Unpinned,
}
