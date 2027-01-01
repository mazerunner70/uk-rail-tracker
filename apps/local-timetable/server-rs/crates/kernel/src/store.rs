//! `Store` trait and deterministic `MemoryStore` for the pure `no_std + alloc`
//! transform kernel (`BTreeMap` in production/tests, sorted `SmallMap` under `kani`).

use crate::types::{
    AssocIdentityKey, AssocRecord, CifIdentityKey, FeedReceipt, LiveAssocKey, LiveAssocRecord,
    LiveStopKey, LiveStopState, PartitionKey, Rid, RidAlias, RunOverrideKey, RunOverrideState,
    ScheduleRecord, ServiceDayKey, ServiceDayRecord, Tiploc,
};
use crate::StoreMap;

/// Abstract state container used by `apply_cif` and `apply_darwin`.
///
/// The kernel is generic over `Store` so `MemoryStore` (used in tests and
/// `kani` harnesses) and adapter-backed stores share identical transition logic.
pub trait Store: Clone {
    fn tiploc_crs(&self) -> &StoreMap<Tiploc, Option<[u8; 3]>>;
    fn tiploc_crs_mut(&mut self) -> &mut StoreMap<Tiploc, Option<[u8; 3]>>;

    fn schedules(&self) -> &StoreMap<CifIdentityKey, ScheduleRecord>;
    fn schedules_mut(&mut self) -> &mut StoreMap<CifIdentityKey, ScheduleRecord>;

    fn associations(&self) -> &StoreMap<AssocIdentityKey, AssocRecord>;
    fn associations_mut(&mut self) -> &mut StoreMap<AssocIdentityKey, AssocRecord>;

    fn service_days(&self) -> &StoreMap<ServiceDayKey, ServiceDayRecord>;
    fn service_days_mut(&mut self) -> &mut StoreMap<ServiceDayKey, ServiceDayRecord>;

    fn rid_aliases(&self) -> &StoreMap<Rid, RidAlias>;
    fn rid_aliases_mut(&mut self) -> &mut StoreMap<Rid, RidAlias>;

    fn live_stops(&self) -> &StoreMap<LiveStopKey, LiveStopState>;
    fn live_stops_mut(&mut self) -> &mut StoreMap<LiveStopKey, LiveStopState>;

    fn run_overrides(&self) -> &StoreMap<RunOverrideKey, RunOverrideState>;
    fn run_overrides_mut(&mut self) -> &mut StoreMap<RunOverrideKey, RunOverrideState>;

    fn live_associations(&self) -> &StoreMap<LiveAssocKey, LiveAssocRecord>;
    fn live_associations_mut(&mut self) -> &mut StoreMap<LiveAssocKey, LiveAssocRecord>;

    fn feed_receipt(&self) -> &FeedReceipt;
    fn feed_receipt_mut(&mut self) -> &mut FeedReceipt;

    fn kafka_offsets(&self) -> &StoreMap<PartitionKey, i64>;
    fn kafka_offsets_mut(&mut self) -> &mut StoreMap<PartitionKey, i64>;
}

/// Deterministic `StoreMap`-backed store (zero `HashMap` randomness, `no_std + alloc`).
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct MemoryStore {
    pub tiploc_crs: StoreMap<Tiploc, Option<[u8; 3]>>,
    pub schedules: StoreMap<CifIdentityKey, ScheduleRecord>,
    pub associations: StoreMap<AssocIdentityKey, AssocRecord>,
    pub service_days: StoreMap<ServiceDayKey, ServiceDayRecord>,
    pub rid_aliases: StoreMap<Rid, RidAlias>,
    pub live_stops: StoreMap<LiveStopKey, LiveStopState>,
    pub run_overrides: StoreMap<RunOverrideKey, RunOverrideState>,
    pub live_associations: StoreMap<LiveAssocKey, LiveAssocRecord>,
    pub feed_receipt: FeedReceipt,
    pub kafka_offsets: StoreMap<PartitionKey, i64>,
}

impl Store for MemoryStore {
    fn tiploc_crs(&self) -> &StoreMap<Tiploc, Option<[u8; 3]>> {
        &self.tiploc_crs
    }

    fn tiploc_crs_mut(&mut self) -> &mut StoreMap<Tiploc, Option<[u8; 3]>> {
        &mut self.tiploc_crs
    }

    fn schedules(&self) -> &StoreMap<CifIdentityKey, ScheduleRecord> {
        &self.schedules
    }

    fn schedules_mut(&mut self) -> &mut StoreMap<CifIdentityKey, ScheduleRecord> {
        &mut self.schedules
    }

    fn associations(&self) -> &StoreMap<AssocIdentityKey, AssocRecord> {
        &self.associations
    }

    fn associations_mut(&mut self) -> &mut StoreMap<AssocIdentityKey, AssocRecord> {
        &mut self.associations
    }

    fn service_days(&self) -> &StoreMap<ServiceDayKey, ServiceDayRecord> {
        &self.service_days
    }

    fn service_days_mut(&mut self) -> &mut StoreMap<ServiceDayKey, ServiceDayRecord> {
        &mut self.service_days
    }

    fn rid_aliases(&self) -> &StoreMap<Rid, RidAlias> {
        &self.rid_aliases
    }

    fn rid_aliases_mut(&mut self) -> &mut StoreMap<Rid, RidAlias> {
        &mut self.rid_aliases
    }

    fn live_stops(&self) -> &StoreMap<LiveStopKey, LiveStopState> {
        &self.live_stops
    }

    fn live_stops_mut(&mut self) -> &mut StoreMap<LiveStopKey, LiveStopState> {
        &mut self.live_stops
    }

    fn run_overrides(&self) -> &StoreMap<RunOverrideKey, RunOverrideState> {
        &self.run_overrides
    }

    fn run_overrides_mut(&mut self) -> &mut StoreMap<RunOverrideKey, RunOverrideState> {
        &mut self.run_overrides
    }

    fn live_associations(&self) -> &StoreMap<LiveAssocKey, LiveAssocRecord> {
        &self.live_associations
    }

    fn live_associations_mut(&mut self) -> &mut StoreMap<LiveAssocKey, LiveAssocRecord> {
        &mut self.live_associations
    }

    fn feed_receipt(&self) -> &FeedReceipt {
        &self.feed_receipt
    }

    fn feed_receipt_mut(&mut self) -> &mut FeedReceipt {
        &mut self.feed_receipt
    }

    fn kafka_offsets(&self) -> &StoreMap<PartitionKey, i64> {
        &self.kafka_offsets
    }

    fn kafka_offsets_mut(&mut self) -> &mut StoreMap<PartitionKey, i64> {
        &mut self.kafka_offsets
    }
}
