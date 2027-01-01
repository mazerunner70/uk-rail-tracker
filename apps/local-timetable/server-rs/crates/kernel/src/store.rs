//! `Store` trait and deterministic `BTreeMap`-backed `MemoryStore` for the pure
//! `no_std + alloc` transform kernel.

use alloc::collections::BTreeMap;

use crate::types::{
    AssocIdentityKey, AssocRecord, CifIdentityKey, FeedReceipt, LiveAssocKey, LiveAssocRecord,
    LiveStopKey, LiveStopState, PartitionKey, Rid, RidAlias, RunOverrideKey, RunOverrideState,
    ScheduleRecord, ServiceDayKey, ServiceDayRecord, Tiploc,
};

/// Abstract state container used by `apply_cif` and `apply_darwin`.
///
/// The kernel is generic over `Store` so `MemoryStore` (used in tests and
/// `kani` harnesses) and adapter-backed stores share identical transition logic.
pub trait Store: Clone {
    fn tiploc_crs(&self) -> &BTreeMap<Tiploc, Option<[u8; 3]>>;
    fn tiploc_crs_mut(&mut self) -> &mut BTreeMap<Tiploc, Option<[u8; 3]>>;

    fn schedules(&self) -> &BTreeMap<CifIdentityKey, ScheduleRecord>;
    fn schedules_mut(&mut self) -> &mut BTreeMap<CifIdentityKey, ScheduleRecord>;

    fn associations(&self) -> &BTreeMap<AssocIdentityKey, AssocRecord>;
    fn associations_mut(&mut self) -> &mut BTreeMap<AssocIdentityKey, AssocRecord>;

    fn service_days(&self) -> &BTreeMap<ServiceDayKey, ServiceDayRecord>;
    fn service_days_mut(&mut self) -> &mut BTreeMap<ServiceDayKey, ServiceDayRecord>;

    fn rid_aliases(&self) -> &BTreeMap<Rid, RidAlias>;
    fn rid_aliases_mut(&mut self) -> &mut BTreeMap<Rid, RidAlias>;

    fn live_stops(&self) -> &BTreeMap<LiveStopKey, LiveStopState>;
    fn live_stops_mut(&mut self) -> &mut BTreeMap<LiveStopKey, LiveStopState>;

    fn run_overrides(&self) -> &BTreeMap<RunOverrideKey, RunOverrideState>;
    fn run_overrides_mut(&mut self) -> &mut BTreeMap<RunOverrideKey, RunOverrideState>;

    fn live_associations(&self) -> &BTreeMap<LiveAssocKey, LiveAssocRecord>;
    fn live_associations_mut(&mut self) -> &mut BTreeMap<LiveAssocKey, LiveAssocRecord>;

    fn feed_receipt(&self) -> &FeedReceipt;
    fn feed_receipt_mut(&mut self) -> &mut FeedReceipt;

    fn kafka_offsets(&self) -> &BTreeMap<PartitionKey, i64>;
    fn kafka_offsets_mut(&mut self) -> &mut BTreeMap<PartitionKey, i64>;
}

/// Deterministic `BTreeMap`-backed store (zero `HashMap` randomness, `no_std + alloc`).
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct MemoryStore {
    pub tiploc_crs: BTreeMap<Tiploc, Option<[u8; 3]>>,
    pub schedules: BTreeMap<CifIdentityKey, ScheduleRecord>,
    pub associations: BTreeMap<AssocIdentityKey, AssocRecord>,
    pub service_days: BTreeMap<ServiceDayKey, ServiceDayRecord>,
    pub rid_aliases: BTreeMap<Rid, RidAlias>,
    pub live_stops: BTreeMap<LiveStopKey, LiveStopState>,
    pub run_overrides: BTreeMap<RunOverrideKey, RunOverrideState>,
    pub live_associations: BTreeMap<LiveAssocKey, LiveAssocRecord>,
    pub feed_receipt: FeedReceipt,
    pub kafka_offsets: BTreeMap<PartitionKey, i64>,
}

impl Store for MemoryStore {
    fn tiploc_crs(&self) -> &BTreeMap<Tiploc, Option<[u8; 3]>> {
        &self.tiploc_crs
    }

    fn tiploc_crs_mut(&mut self) -> &mut BTreeMap<Tiploc, Option<[u8; 3]>> {
        &mut self.tiploc_crs
    }

    fn schedules(&self) -> &BTreeMap<CifIdentityKey, ScheduleRecord> {
        &self.schedules
    }

    fn schedules_mut(&mut self) -> &mut BTreeMap<CifIdentityKey, ScheduleRecord> {
        &mut self.schedules
    }

    fn associations(&self) -> &BTreeMap<AssocIdentityKey, AssocRecord> {
        &self.associations
    }

    fn associations_mut(&mut self) -> &mut BTreeMap<AssocIdentityKey, AssocRecord> {
        &mut self.associations
    }

    fn service_days(&self) -> &BTreeMap<ServiceDayKey, ServiceDayRecord> {
        &self.service_days
    }

    fn service_days_mut(&mut self) -> &mut BTreeMap<ServiceDayKey, ServiceDayRecord> {
        &mut self.service_days
    }

    fn rid_aliases(&self) -> &BTreeMap<Rid, RidAlias> {
        &self.rid_aliases
    }

    fn rid_aliases_mut(&mut self) -> &mut BTreeMap<Rid, RidAlias> {
        &mut self.rid_aliases
    }

    fn live_stops(&self) -> &BTreeMap<LiveStopKey, LiveStopState> {
        &self.live_stops
    }

    fn live_stops_mut(&mut self) -> &mut BTreeMap<LiveStopKey, LiveStopState> {
        &mut self.live_stops
    }

    fn run_overrides(&self) -> &BTreeMap<RunOverrideKey, RunOverrideState> {
        &self.run_overrides
    }

    fn run_overrides_mut(&mut self) -> &mut BTreeMap<RunOverrideKey, RunOverrideState> {
        &mut self.run_overrides
    }

    fn live_associations(&self) -> &BTreeMap<LiveAssocKey, LiveAssocRecord> {
        &self.live_associations
    }

    fn live_associations_mut(&mut self) -> &mut BTreeMap<LiveAssocKey, LiveAssocRecord> {
        &mut self.live_associations
    }

    fn feed_receipt(&self) -> &FeedReceipt {
        &self.feed_receipt
    }

    fn feed_receipt_mut(&mut self) -> &mut FeedReceipt {
        &mut self.feed_receipt
    }

    fn kafka_offsets(&self) -> &BTreeMap<PartitionKey, i64> {
        &self.kafka_offsets
    }

    fn kafka_offsets_mut(&mut self) -> &mut BTreeMap<PartitionKey, i64> {
        &mut self.kafka_offsets
    }
}
