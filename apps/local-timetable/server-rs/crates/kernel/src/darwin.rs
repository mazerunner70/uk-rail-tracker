//! Pure Darwin Push Port transform: `apply_darwin(store, msg)` implementing
//! `T-DAR-01`..`T-DAR-14`.
//!
//! Atomicity: one Kafka `Pport` message is one transition. Any `Refuse`
//! (`T-DAR-14`) leaves the entire `Store` strictly unchanged so the adapter can
//! route the raw message to `dead_letter` and advance the offset.

use alloc::string::String;
use alloc::vec::Vec;

use crate::store::Store;
use crate::types::{
    AssocCategory, AuditEvent, AuditReason, DateYyMmDd, Disposition, EpochMs, KernelOutcome,
    LiveAssocKey, LiveAssocRecord, LiveStopKey, LiveStopState, OverrideStop, PartitionKey,
    Platform, PublicHhmm, Rid, RidAlias, RunOverrideKey, RunOverrideState, ServiceDayKey,
    ServiceGuid, StopKey, TimeFieldState, Tiploc, TrainUid, Uncertainty,
};

/// Patch for a single time field group (`arr`, `dep`, or `pass`).
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct TimePatch {
    pub at: Option<PublicHhmm>,
    pub at_removed: bool,
    pub et: Option<PublicHhmm>,
    pub wet: Option<PublicHhmm>,
    pub et_min: Option<PublicHhmm>,
    pub et_unknown: Option<bool>,
    pub delayed: Option<bool>,
}

/// One location update inside a Darwin `TS` message.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct TsLocationUpdate {
    /// `None` represents an ambiguous / double-call location (`!D5`, `T-DAR-04`).
    pub stop_key: Option<StopKey>,
    pub tiploc: Tiploc,
    pub arr: Option<TimePatch>,
    pub dep: Option<TimePatch>,
    pub pass: Option<TimePatch>,
    pub platform: Option<Platform>,
    pub platsup: Option<bool>,
    pub cis_platsup: Option<bool>,
    pub plat_conf: Option<bool>,
    pub train_length: Option<u8>,
    pub detach_front: Option<bool>,
    pub suppr: Option<bool>,
    pub uncertainty: Option<Uncertainty>,
    pub late_reason_code: Option<u16>,
}

/// One child inside a Darwin `Pport/uR` (or `sR`) message.
#[derive(Clone, Debug, PartialEq, Eq)]
pub enum DarwinChild {
    /// `T-DAR-01`: Empty `uR` or control message.
    Empty,
    /// `T-DAR-02`..`T-DAR-05`: Train Status (`TS`).
    Ts {
        rid: Rid,
        uid: Option<TrainUid>,
        run_date: Option<DateYyMmDd>,
        locations: Vec<TsLocationUpdate>,
    },
    /// `T-DAR-06` / `T-DAR-07`: Darwin `schedule`.
    Schedule {
        rid: Rid,
        uid: Option<TrainUid>,
        run_date: DateYyMmDd,
        is_passenger_svc: Option<bool>,
        cancelled: bool,
        deleted: bool,
        diverted_via: Option<Tiploc>,
        cancel_reason_code: Option<u16>,
        diversion_reason_code: Option<u16>,
        late_reason_code: Option<u16>,
        stops: Vec<OverrideStop>,
    },
    /// `T-DAR-08` / `T-DAR-09`: `deactivated`.
    Deactivated {
        rid: Rid,
        uid: Option<TrainUid>,
        run_date: DateYyMmDd,
    },
    /// `T-DAR-10` / `T-DAR-11`: `association`.
    Association {
        main_rid: Rid,
        assoc_rid: Rid,
        tiploc: Tiploc,
        run_date: DateYyMmDd,
        category: AssocCategory,
        is_cancelled: bool,
        is_deleted: bool,
    },
    /// `T-DAR-12`: Ignored v1 children (`OW`, `trainAlert`, `serviceLoading`, etc.).
    IgnoredV1(String),
    /// `T-DAR-13`: Unknown `DataResponse` child.
    Unknown(String),
}

/// One decoded Kafka message passed to `apply_darwin`.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct DarwinMessage {
    pub partition: PartitionKey,
    pub next_offset: i64,
    pub ts: EpochMs,
    /// `true` represents a decode error / malformed payload (`T-DAR-14`).
    pub decode_error: Option<String>,
    pub children: Vec<DarwinChild>,
}

/// Applies one Darwin Push Port message atomically to `store`.
pub fn apply_darwin<S: Store>(prev: &S, msg: &DarwinMessage) -> KernelOutcome<S> {
    let mut audit_events = Vec::new();

    // T-DAR-14: Decode error refuses the entire message atomically.
    if let Some(err) = &msg.decode_error {
        audit_events.push(AuditEvent::new(
            AuditReason::DecodeError,
            "T-DAR-14",
            err.clone(),
        ));
        return KernelOutcome {
            disposition: Disposition::Refuse,
            store: prev.clone(),
            audit_events,
        };
    }

    let mut next = prev.clone();
    let mut any_applied = false;

    for child in &msg.children {
        match child {
            // T-DAR-01: Empty uR / control msg.
            DarwinChild::Empty => {}

            // T-DAR-02..T-DAR-05: TS
            DarwinChild::Ts {
                rid,
                uid,
                run_date,
                locations,
            } => {
                // T-DAR-05: missing run_date (D4)
                let Some(rd) = *run_date else {
                    let mut ev = AuditEvent::new(
                        AuditReason::MissingRunDateD4,
                        "T-DAR-05",
                        crate::audit_detail!("TS for rid={} missing run_date", rid.as_str()),
                    );
                    ev.rid = Some(rid.clone());
                    audit_events.push(ev);
                    continue;
                };

                // Resolve binding: rid_aliases first, then (uid, run_date) in service_days.
                let Some(service_guid) = bind_service(&next, rid, *uid, rd) else {
                    // T-DAR-02: bind miss (D0)
                    let mut ev = AuditEvent::new(
                        AuditReason::BindMissD0,
                        "T-DAR-02",
                        crate::audit_detail!(
                            "TS bind miss for rid={} on {:06}",
                            rid.as_str(),
                            rd.0
                        ),
                    );
                    ev.rid = Some(rid.clone());
                    ev.run_date = Some(rd);
                    audit_events.push(ev);
                    continue;
                };

                next.rid_aliases_mut().insert(
                    rid.clone(),
                    RidAlias {
                        service_guid: service_guid.clone(),
                        run_date: rd,
                        train_uid: *uid,
                    },
                );

                for loc in locations {
                    // T-DAR-04: ambiguous stop skipped, unambiguous stops still applied.
                    let Some(stop_key) = &loc.stop_key else {
                        let mut ev = AuditEvent::new(
                            AuditReason::AmbiguousStop,
                            "T-DAR-04",
                            crate::audit_detail!(
                                "ambiguous TS stop at {} for rid={}",
                                loc.tiploc.trimmed_str(),
                                rid.as_str()
                            ),
                        );
                        ev.service_guid = Some(service_guid.clone());
                        ev.run_date = Some(rd);
                        ev.rid = Some(rid.clone());
                        audit_events.push(ev);
                        continue;
                    };

                    // T-DAR-03: apply per field-group `last_ts`.
                    let ls_key = LiveStopKey {
                        service_guid: service_guid.clone(),
                        run_date: rd,
                        stop_key: stop_key.clone(),
                    };
                    let entry = next.live_stops_mut().entry(ls_key).or_insert_with(|| {
                        LiveStopState::empty(service_guid.clone(), rd, stop_key.clone())
                    });

                    if let Some(patch) = &loc.arr {
                        if apply_time_patch(&mut entry.arr, patch, msg.ts) {
                            any_applied = true;
                        } else {
                            audit_events.push(stale_event(
                                "T-DAR-03",
                                &service_guid,
                                rd,
                                rid,
                                "arr",
                            ));
                        }
                    }
                    if let Some(patch) = &loc.dep {
                        if apply_time_patch(&mut entry.dep, patch, msg.ts) {
                            any_applied = true;
                        } else {
                            audit_events.push(stale_event(
                                "T-DAR-03",
                                &service_guid,
                                rd,
                                rid,
                                "dep",
                            ));
                        }
                    }
                    if let Some(patch) = &loc.pass {
                        if apply_time_patch(&mut entry.pass, patch, msg.ts) {
                            any_applied = true;
                        } else {
                            audit_events.push(stale_event(
                                "T-DAR-03",
                                &service_guid,
                                rd,
                                rid,
                                "pass",
                            ));
                        }
                    }

                    let has_plat_update = loc.platform.is_some()
                        || loc.platsup.is_some()
                        || loc.cis_platsup.is_some()
                        || loc.plat_conf.is_some();
                    if has_plat_update {
                        if is_fresh(entry.plat_last_ts, msg.ts) {
                            if let Some(p) = &loc.platform {
                                entry.platform = Some(p.clone());
                            }
                            if let Some(v) = loc.platsup {
                                entry.platsup = v;
                            }
                            if let Some(v) = loc.cis_platsup {
                                entry.cis_platsup = v;
                            }
                            if let Some(v) = loc.plat_conf {
                                entry.plat_conf = v;
                            }
                            entry.plat_last_ts = Some(msg.ts);
                            any_applied = true;
                        } else {
                            audit_events.push(stale_event(
                                "T-DAR-03",
                                &service_guid,
                                rd,
                                rid,
                                "plat",
                            ));
                        }
                    }

                    if let Some(len) = loc.train_length {
                        if is_fresh(entry.length_last_ts, msg.ts) {
                            entry.train_length = Some(len);
                            entry.length_last_ts = Some(msg.ts);
                            any_applied = true;
                        } else {
                            audit_events.push(stale_event(
                                "T-DAR-03",
                                &service_guid,
                                rd,
                                rid,
                                "length",
                            ));
                        }
                    }

                    if let Some(v) = loc.detach_front {
                        entry.detach_front = v;
                        any_applied = true;
                    }
                    if let Some(v) = loc.suppr {
                        entry.suppr = v;
                        any_applied = true;
                    }
                    if let Some(u) = loc.uncertainty {
                        entry.uncertainty = Some(u);
                        any_applied = true;
                    }
                    if let Some(code) = loc.late_reason_code {
                        entry.late_reason_code = Some(code);
                        any_applied = true;
                    }
                }
            }

            // T-DAR-06 (D0 -> D:{rid}) / T-DAR-07 (bound)
            DarwinChild::Schedule {
                rid,
                uid,
                run_date,
                is_passenger_svc,
                cancelled,
                deleted,
                diverted_via,
                cancel_reason_code,
                diversion_reason_code,
                late_reason_code,
                stops,
            } => {
                let (service_guid, is_darwin_only) = match bind_service(&next, rid, *uid, *run_date)
                {
                    Some(g) => {
                        let darwin_only = g.is_darwin_only();
                        (g, darwin_only)
                    }
                    None => {
                        // T-DAR-06: create Darwin-only run `D:{rid}`
                        let g = ServiceGuid::from_darwin(rid);
                        let mut ev = AuditEvent::new(
                            AuditReason::DarwinOnlyRun,
                            "T-DAR-06",
                            crate::audit_detail!("created Darwin-only run {}", g.as_str()),
                        );
                        ev.service_guid = Some(g.clone());
                        ev.run_date = Some(*run_date);
                        ev.rid = Some(rid.clone());
                        audit_events.push(ev);
                        (g, true)
                    }
                };

                let ro_key = RunOverrideKey {
                    service_guid: service_guid.clone(),
                    run_date: *run_date,
                };
                let entry = next
                    .run_overrides_mut()
                    .entry(ro_key)
                    .or_insert_with(|| RunOverrideState::empty(service_guid.clone(), *run_date));

                if is_fresh(entry.last_ts, msg.ts) {
                    entry.rid = Some(rid.clone());
                    entry.is_darwin_only = is_darwin_only;
                    if let Some(p) = *is_passenger_svc {
                        entry.is_passenger_svc = Some(p);
                    }
                    entry.cancelled = *cancelled;
                    entry.deleted = *deleted;
                    if diverted_via.is_some() {
                        entry.diverted_via = *diverted_via;
                    }
                    if cancel_reason_code.is_some() {
                        entry.cancel_reason_code = *cancel_reason_code;
                    }
                    if diversion_reason_code.is_some() {
                        entry.diversion_reason_code = *diversion_reason_code;
                    }
                    if late_reason_code.is_some() {
                        entry.late_reason_code = *late_reason_code;
                    }
                    if !stops.is_empty() {
                        entry.override_stops = Some(stops.clone());
                    }
                    entry.last_ts = Some(msg.ts);

                    next.rid_aliases_mut().insert(
                        rid.clone(),
                        RidAlias {
                            service_guid,
                            run_date: *run_date,
                            train_uid: *uid,
                        },
                    );
                    any_applied = true;
                } else {
                    audit_events.push(stale_event(
                        if is_darwin_only {
                            "T-DAR-06"
                        } else {
                            "T-DAR-07"
                        },
                        &service_guid,
                        *run_date,
                        rid,
                        "run_override",
                    ));
                }
            }

            // T-DAR-08 (D0) / T-DAR-09 (bound)
            DarwinChild::Deactivated { rid, uid, run_date } => {
                let Some(service_guid) = bind_service(&next, rid, *uid, *run_date) else {
                    let mut ev = AuditEvent::new(
                        AuditReason::BindMissD0,
                        "T-DAR-08",
                        crate::audit_detail!("deactivated bind miss for rid={}", rid.as_str()),
                    );
                    ev.rid = Some(rid.clone());
                    ev.run_date = Some(*run_date);
                    audit_events.push(ev);
                    continue;
                };

                let ro_key = RunOverrideKey {
                    service_guid: service_guid.clone(),
                    run_date: *run_date,
                };
                let entry = next
                    .run_overrides_mut()
                    .entry(ro_key)
                    .or_insert_with(|| RunOverrideState::empty(service_guid.clone(), *run_date));

                if is_fresh(entry.last_ts, msg.ts) {
                    entry.deactivated = true;
                    entry.last_ts = Some(msg.ts);
                    any_applied = true;
                } else {
                    audit_events.push(stale_event(
                        "T-DAR-09",
                        &service_guid,
                        *run_date,
                        rid,
                        "deactivated",
                    ));
                }
            }

            // T-DAR-10 (JJ/VV) / T-DAR-11 (NP/LK)
            DarwinChild::Association {
                main_rid,
                assoc_rid,
                tiploc,
                run_date,
                category,
                is_cancelled,
                is_deleted,
            } => {
                if !matches!(category, AssocCategory::Jj | AssocCategory::Vv) {
                    continue; // T-DAR-11
                }
                let key = LiveAssocKey {
                    main_rid: main_rid.clone(),
                    assoc_rid: assoc_rid.clone(),
                    tiploc: *tiploc,
                    run_date: *run_date,
                };
                let existing_ts = next.live_associations().get(&key).and_then(|a| a.last_ts);
                if is_fresh(existing_ts, msg.ts) {
                    next.live_associations_mut().insert(
                        key,
                        LiveAssocRecord {
                            main_rid: main_rid.clone(),
                            assoc_rid: assoc_rid.clone(),
                            tiploc: *tiploc,
                            run_date: *run_date,
                            category: *category,
                            is_cancelled: *is_cancelled,
                            is_deleted: *is_deleted,
                            last_ts: Some(msg.ts),
                        },
                    );
                    any_applied = true;
                } else {
                    let mut ev = AuditEvent::new(
                        AuditReason::StaleTs,
                        "T-DAR-10",
                        "stale live_association update ignored",
                    );
                    ev.rid = Some(main_rid.clone());
                    ev.run_date = Some(*run_date);
                    audit_events.push(ev);
                }
            }

            // T-DAR-12: Ignored v1 children.
            DarwinChild::IgnoredV1(_) => {}

            // T-DAR-13: Unknown DataResponse child.
            DarwinChild::Unknown(kind) => {
                audit_events.push(AuditEvent::new(
                    AuditReason::UnknownDarwinChild,
                    "T-DAR-13",
                    crate::audit_detail!("unknown DataResponse child: {kind}"),
                ));
            }
        }
    }

    // Advance Kafka offset on both Apply and Ignore (never on Refuse).
    next.kafka_offsets_mut()
        .insert(msg.partition.clone(), msg.next_offset);

    KernelOutcome {
        disposition: if any_applied {
            Disposition::Apply
        } else {
            Disposition::Ignore
        },
        store: next,
        audit_events,
    }
}

/// Resolves `service_guid` from `rid_aliases`, falling back to `(uid, run_date)`
/// in `service_days`.
fn bind_service<S: Store>(
    store: &S,
    rid: &Rid,
    uid: Option<TrainUid>,
    run_date: DateYyMmDd,
) -> Option<ServiceGuid> {
    if let Some(alias) = store.rid_aliases().get(rid) {
        return Some(alias.service_guid.clone());
    }
    if let Some(u) = uid {
        if let Some(sd) = store.service_days().get(&ServiceDayKey {
            train_uid: u,
            calendar_date: run_date,
        }) {
            return Some(sd.service_guid.clone());
        }
    }
    None
}

/// Incoming update is fresh when `incoming >= stored` (equal = idempotent re-apply).
const fn is_fresh(stored: Option<EpochMs>, incoming: EpochMs) -> bool {
    match stored {
        None => true,
        Some(prev) => incoming.0 >= prev.0,
    }
}

/// Applies a `TimePatch` if fresh. `wet` is stored separately and never overwrites `et`.
/// `at_removed` clears `at`. Returns `false` if stale.
fn apply_time_patch(state: &mut TimeFieldState, patch: &TimePatch, ts: EpochMs) -> bool {
    if !is_fresh(state.last_ts, ts) {
        return false;
    }
    if patch.at_removed {
        state.at = None;
    } else if let Some(at) = patch.at {
        state.at = Some(at);
    }
    if let Some(et) = patch.et {
        state.et = Some(et);
    }
    if let Some(wet) = patch.wet {
        state.wet = Some(wet);
    }
    if let Some(et_min) = patch.et_min {
        state.et_min = Some(et_min);
    }
    if let Some(et_unknown) = patch.et_unknown {
        state.et_unknown = et_unknown;
    }
    if let Some(delayed) = patch.delayed {
        state.delayed = delayed;
    }
    state.last_ts = Some(ts);
    true
}

fn stale_event(
    rule_id: &'static str,
    service_guid: &ServiceGuid,
    run_date: DateYyMmDd,
    rid: &Rid,
    group: &str,
) -> AuditEvent {
    let mut ev = AuditEvent::new(
        AuditReason::StaleTs,
        rule_id,
        crate::audit_detail!("stale update ignored for field group {group}"),
    );
    ev.service_guid = Some(service_guid.clone());
    ev.run_date = Some(run_date);
    ev.rid = Some(rid.clone());
    ev
}
