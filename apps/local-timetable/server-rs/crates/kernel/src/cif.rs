//! Pure CIF transform: `apply_cif(store, file)` implementing `T-CIF-01`..`T-CIF-15`.
//!
//! Atomicity: one `.MCA`/`.CFA` file is one transition. Any `Refuse` leaves the
//! entire `Store` (including `feed_receipt`) strictly unchanged.

use crate::StoreMap;
use alloc::string::String;
use alloc::vec::Vec;

use crate::store::Store;
use crate::types::{
    AssocCategory, AssocRecord, AssocType, AuditEvent, AuditReason, DateYyMmDd, Disposition,
    KernelOutcome, LiveStopKey, Rid, RunOverrideKey, ScheduleRecord, ServiceDayKey,
    ServiceDayRecord, ServiceGuid, StpIndicator, Tiploc, TrainUid,
};

/// CIF transaction indicator on `AA` / `BS` records.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum CifTx {
    New,    // 'N'
    Revise, // 'R'
    Delete, // 'D'
}

/// CIF extract type on `HD` header.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum CifExtractType {
    Full,   // 'F' (.MCA)
    Update, // 'U' (.CFA)
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct CifHeader {
    pub extract_type: CifExtractType,
    pub current_file_ref: String,
    pub last_file_ref: Option<String>,
    pub file_seq: Option<u16>,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum CifRecord {
    Ti {
        tiploc: Tiploc,
        crs: Option<[u8; 3]>,
    },
    Ta {
        old_tiploc: Tiploc,
        new_tiploc: Option<Tiploc>,
        crs: Option<[u8; 3]>,
    },
    Td {
        tiploc: Tiploc,
    },
    Aa {
        tx: CifTx,
        record: AssocRecord,
    },
    Bs {
        tx: CifTx,
        record: ScheduleRecord,
    },
    Tn,
    Ln,
    Unknown(String),
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct CifFile {
    pub header: CifHeader,
    pub records: Vec<CifRecord>,
    /// Optional bounded horizon for expanding `service_days` (`[start, end]` inclusive).
    /// When `None`, each schedule's own `[date_runs_from, date_runs_to]` is expanded
    /// (capped at 400 days to guarantee termination in `no_std` / `kani`).
    pub service_day_horizon: Option<(DateYyMmDd, DateYyMmDd)>,
}

/// Validates CFA sequence continuity (`+1`, wrapping `999 -> 001`).
pub const fn next_cfa_seq(prev: u16) -> u16 {
    if prev >= 999 {
        1
    } else {
        prev + 1
    }
}

/// Applies one `.MCA`/`.CFA` file atomically to `store`.
pub fn apply_cif<S: Store>(prev: &S, file: &CifFile) -> KernelOutcome<S> {
    let mut audit_events = Vec::new();

    match file.header.extract_type {
        CifExtractType::Full => {
            // T-CIF-15: Unknown record code refuses entire file before cloning store.
            for rec in &file.records {
                if let CifRecord::Unknown(code) = rec {
                    audit_events.push(AuditEvent::new(
                        AuditReason::UnknownCifRecord,
                        "T-CIF-15",
                        crate::audit_detail!("unknown CIF record code: {code}"),
                    ));
                    return KernelOutcome {
                        disposition: Disposition::Refuse,
                        store: prev.clone(),
                        audit_events,
                    };
                }
            }

            let mut next = prev.clone();

            next.schedules_mut().clear();
            next.associations_mut().clear();
            next.service_days_mut().clear();

            for rec in &file.records {
                match rec {
                    CifRecord::Ti { tiploc, crs } => {
                        next.tiploc_crs_mut().insert(*tiploc, *crs);
                    }
                    CifRecord::Ta {
                        old_tiploc,
                        new_tiploc,
                        crs,
                    } => {
                        if let Some(new_t) = new_tiploc {
                            next.tiploc_crs_mut().remove(old_tiploc);
                            next.tiploc_crs_mut().insert(*new_t, *crs);
                        } else {
                            next.tiploc_crs_mut().insert(*old_tiploc, *crs);
                        }
                    }
                    CifRecord::Td { tiploc } => {
                        next.tiploc_crs_mut().remove(tiploc);
                    }
                    CifRecord::Aa { tx, record } => {
                        apply_aa(&mut next, *tx, record);
                    }
                    CifRecord::Bs {
                        tx: CifTx::New,
                        record,
                    }
                    | CifRecord::Bs {
                        tx: CifTx::Revise,
                        record,
                    } => {
                        next.schedules_mut()
                            .insert(record.identity_key(), record.clone());
                    }
                    CifRecord::Bs {
                        tx: CifTx::Delete, ..
                    }
                    | CifRecord::Tn
                    | CifRecord::Ln => {}
                    CifRecord::Unknown(_) => {}
                }
            }

            // Rebuild service_days for all UIDs present in schedules.
            let mut uids = Vec::new();
            for sched in next.schedules().values() {
                if !uids.contains(&sched.train_uid) {
                    uids.push(sched.train_uid);
                }
            }
            for uid in uids {
                recompute_service_days_for_uid(&mut next, uid, file.service_day_horizon);
            }

            // Re-bind live runs by (uid, run_date); orphan any run with no owner.
            rebind_live_runs_after_full_replace(&mut next, &mut audit_events);

            next.feed_receipt_mut().last_mca_seq = file.header.file_seq;

            KernelOutcome {
                disposition: Disposition::Apply,
                store: next,
                audit_events,
            }
        }
        CifExtractType::Update => {
            // T-CIF-02: CFA (U) header/sequence continuity check (`C0`).
            if let Some(expected_ref) = &prev.feed_receipt().last_cfa_ref {
                if file.header.last_file_ref.as_deref() != Some(expected_ref.as_str()) {
                    audit_events.push(AuditEvent::new(
                        AuditReason::CfaRefGap,
                        "T-CIF-02",
                        crate::audit_detail!(
                            "expected last_file_ref={expected_ref}, got {:?}",
                            file.header.last_file_ref
                        ),
                    ));
                    return KernelOutcome {
                        disposition: Disposition::Refuse,
                        store: prev.clone(),
                        audit_events,
                    };
                }
            }
            if let (Some(prev_seq), Some(cur_seq)) =
                (prev.feed_receipt().last_cfa_seq, file.header.file_seq)
            {
                let expected_seq = next_cfa_seq(prev_seq);
                if cur_seq != expected_seq {
                    audit_events.push(AuditEvent::new(
                        AuditReason::CfaSeqGap,
                        "T-CIF-02",
                        crate::audit_detail!("expected cfa seq={expected_seq}, got {cur_seq}"),
                    ));
                    return KernelOutcome {
                        disposition: Disposition::Refuse,
                        store: prev.clone(),
                        audit_events,
                    };
                }
            }

            let mut next = prev.clone();

            // T-CIF-03: empty CFA (HD+ZZ) advances receipt only.
            if file.records.is_empty() {
                next.feed_receipt_mut().last_cfa_ref = Some(file.header.current_file_ref.clone());
                if let Some(seq) = file.header.file_seq {
                    next.feed_receipt_mut().last_cfa_seq = Some(seq);
                }
                return KernelOutcome {
                    disposition: Disposition::Apply,
                    store: next,
                    audit_events,
                };
            }

            let mut touched_uids = Vec::new();
            let mut mutated = false;

            for rec in &file.records {
                match rec {
                    // T-CIF-04: TI upsert
                    CifRecord::Ti { tiploc, crs } => {
                        next.tiploc_crs_mut().insert(*tiploc, *crs);
                        mutated = true;
                    }
                    // T-CIF-05: TA map-only update/rename; audit active schedule refs
                    CifRecord::Ta {
                        old_tiploc,
                        new_tiploc,
                        crs,
                    } => {
                        let active_ref = next
                            .schedules()
                            .values()
                            .any(|s| s.stops.iter().any(|st| st.tiploc == *old_tiploc));
                        if let Some(new_t) = new_tiploc {
                            next.tiploc_crs_mut().remove(old_tiploc);
                            next.tiploc_crs_mut().insert(*new_t, *crs);
                            if active_ref {
                                audit_events.push(AuditEvent::new(
                                    AuditReason::TiplocRenamedActive,
                                    "T-CIF-05",
                                    crate::audit_detail!(
                                        "TIPLOC {} renamed to {} while referenced by active schedule",
                                        old_tiploc.trimmed_str(),
                                        new_t.trimmed_str()
                                    ),
                                ));
                            }
                        } else {
                            next.tiploc_crs_mut().insert(*old_tiploc, *crs);
                        }
                        mutated = true;
                    }
                    // T-CIF-06: TD delete from map only
                    CifRecord::Td { tiploc } => {
                        next.tiploc_crs_mut().remove(tiploc);
                        mutated = true;
                    }
                    // T-CIF-07 / T-CIF-08: AA
                    CifRecord::Aa { tx, record } => {
                        if apply_aa(&mut next, *tx, record) {
                            mutated = true;
                        }
                    }
                    // T-CIF-09..T-CIF-13: BS (N/R/D)
                    CifRecord::Bs { tx, record } => match tx {
                        CifTx::New => {
                            // T-CIF-09: insert schedule, recompute service_days, re-bind D:{rid}
                            next.schedules_mut()
                                .insert(record.identity_key(), record.clone());
                            if !touched_uids.contains(&record.train_uid) {
                                touched_uids.push(record.train_uid);
                            }
                            mutated = true;
                        }
                        CifTx::Revise => {
                            let id = record.identity_key();
                            if next.schedules().contains_key(&id) {
                                // T-CIF-10: replace schedule, preserve live_stops
                                next.schedules_mut().insert(id, record.clone());
                                if !touched_uids.contains(&record.train_uid) {
                                    touched_uids.push(record.train_uid);
                                }
                                mutated = true;
                            } else {
                                // T-CIF-11: ignore missing revise target
                                audit_events.push(AuditEvent::new(
                                    AuditReason::MissingReviseTarget,
                                    "T-CIF-11",
                                    crate::audit_detail!(
                                        "missing BS(R) target {}",
                                        record.service_guid.as_str()
                                    ),
                                ));
                            }
                        }
                        CifTx::Delete => {
                            let id = record.identity_key();
                            if next.schedules_mut().remove(&id).is_some() {
                                // T-CIF-12: delete schedule, recompute service_days
                                if !touched_uids.contains(&record.train_uid) {
                                    touched_uids.push(record.train_uid);
                                }
                                mutated = true;
                            } else {
                                // T-CIF-13: ignore missing delete target
                                audit_events.push(AuditEvent::new(
                                    AuditReason::MissingDeleteTarget,
                                    "T-CIF-13",
                                    crate::audit_detail!(
                                        "missing BS(D) target {}",
                                        record.service_guid.as_str()
                                    ),
                                ));
                            }
                        }
                    },
                    // T-CIF-14: TN / LN ignored
                    CifRecord::Tn | CifRecord::Ln => {}
                    // T-CIF-15: Unknown record code refuses entire file
                    CifRecord::Unknown(code) => {
                        audit_events.push(AuditEvent::new(
                            AuditReason::UnknownCifRecord,
                            "T-CIF-15",
                            crate::audit_detail!("unknown CIF record code: {code}"),
                        ));
                        return KernelOutcome {
                            disposition: Disposition::Refuse,
                            store: prev.clone(),
                            audit_events,
                        };
                    }
                }
            }

            for uid in touched_uids {
                recompute_service_days_for_uid(&mut next, uid, file.service_day_horizon);
                rebind_darwin_only_runs_for_uid(&mut next, uid);
            }

            // Advance receipt on both Apply and Ignore.
            next.feed_receipt_mut().last_cfa_ref = Some(file.header.current_file_ref.clone());
            if let Some(seq) = file.header.file_seq {
                next.feed_receipt_mut().last_cfa_seq = Some(seq);
            }

            KernelOutcome {
                disposition: if mutated {
                    Disposition::Apply
                } else {
                    Disposition::Ignore
                },
                store: next,
                audit_events,
            }
        }
    }
}

/// Applies an `AA` association record. Returns `true` if applied (`T-CIF-07`),
/// `false` if ignored (`T-CIF-08`).
fn apply_aa<S: Store>(store: &mut S, tx: CifTx, record: &AssocRecord) -> bool {
    let is_passenger_join_divide = matches!(record.assoc_type, AssocType::Passenger)
        && matches!(record.category, AssocCategory::Jj | AssocCategory::Vv);
    if !is_passenger_join_divide {
        return false; // T-CIF-08
    }

    let key = record.identity_key();
    match tx {
        CifTx::New | CifTx::Revise => {
            store.associations_mut().insert(key, record.clone());
        }
        CifTx::Delete => {
            store.associations_mut().remove(&key);
        }
    }
    true
}

/// Rebuilds `service_days` for a single `train_uid` using `C > O > P` precedence
/// (`N` standalone). Flags `conflict_flag` when >1 `P` or >1 `O` compete on a date.
pub fn recompute_service_days_for_uid<S: Store>(
    store: &mut S,
    uid: TrainUid,
    horizon: Option<(DateYyMmDd, DateYyMmDd)>,
) {
    store.service_days_mut().retain(|k, _| k.train_uid != uid);

    let candidates: Vec<ScheduleRecord> = store
        .schedules()
        .values()
        .filter(|s| s.train_uid == uid)
        .cloned()
        .collect();

    for sched in &candidates {
        let start = match horizon {
            Some((h_start, _)) if h_start > sched.date_runs_from => h_start,
            _ => sched.date_runs_from,
        };
        let end = match horizon {
            Some((_, h_end)) if h_end < sched.date_runs_to => h_end,
            _ => sched.date_runs_to,
        };
        if start > end {
            continue;
        }

        let mut cur = start;
        let mut steps = 0u32;
        #[cfg(kani)]
        let max_steps: u32 = 3;
        #[cfg(not(kani))]
        let max_steps: u32 = 400;
        while cur <= end && steps < max_steps {
            if (sched.days_run & cur.weekday_bit()) != 0 {
                let sd_key = ServiceDayKey {
                    train_uid: uid,
                    calendar_date: cur,
                };
                match store.service_days().get(&sd_key) {
                    None => {
                        store.service_days_mut().insert(
                            sd_key,
                            ServiceDayRecord {
                                train_uid: uid,
                                calendar_date: cur,
                                service_guid: sched.service_guid.clone(),
                                cancelled_by_stp: sched.stp_indicator == StpIndicator::C,
                                conflict_flag: false,
                            },
                        );
                    }
                    Some(existing) => {
                        let existing_stp = store
                            .schedules()
                            .values()
                            .find(|s| s.service_guid == existing.service_guid)
                            .map(|s| s.stp_indicator)
                            .unwrap_or(StpIndicator::N);
                        let new_rank = sched.stp_indicator.precedence();
                        let old_rank = existing_stp.precedence();
                        if new_rank > old_rank {
                            store.service_days_mut().insert(
                                sd_key,
                                ServiceDayRecord {
                                    train_uid: uid,
                                    calendar_date: cur,
                                    service_guid: sched.service_guid.clone(),
                                    cancelled_by_stp: sched.stp_indicator == StpIndicator::C,
                                    conflict_flag: false,
                                },
                            );
                        } else if new_rank == old_rank
                            && matches!(sched.stp_indicator, StpIndicator::P | StpIndicator::O)
                        {
                            if let Some(entry) = store.service_days_mut().get_mut(&sd_key) {
                                entry.conflict_flag = true;
                            }
                        }
                    }
                }
            }
            match cur.next_day() {
                Some(n) => cur = n,
                None => break,
            }
            steps += 1;
        }
    }
}

/// Re-binds Darwin-only `D:{rid}` runs when a matching CIF schedule arrives (`T-CIF-09`).
fn rebind_darwin_only_runs_for_uid<S: Store>(store: &mut S, uid: TrainUid) {
    let mut remaps: Vec<(ServiceGuid, ServiceGuid, DateYyMmDd, Rid)> = Vec::new();
    for (rid, alias) in store.rid_aliases() {
        if alias.service_guid.is_darwin_only() && alias.train_uid == Some(uid) {
            let sd_key = ServiceDayKey {
                train_uid: uid,
                calendar_date: alias.run_date,
            };
            if let Some(sd) = store.service_days().get(&sd_key) {
                remaps.push((
                    alias.service_guid.clone(),
                    sd.service_guid.clone(),
                    alias.run_date,
                    rid.clone(),
                ));
            }
        }
    }

    for (old_guid, new_guid, run_date, rid) in remaps {
        if let Some(alias) = store.rid_aliases_mut().get_mut(&rid) {
            alias.service_guid = new_guid.clone();
        }
        let old_ro_key = RunOverrideKey {
            service_guid: old_guid.clone(),
            run_date,
        };
        if let Some(mut ro) = store.run_overrides_mut().remove(&old_ro_key) {
            ro.service_guid = new_guid.clone();
            ro.is_darwin_only = false;
            store.run_overrides_mut().insert(
                RunOverrideKey {
                    service_guid: new_guid.clone(),
                    run_date,
                },
                ro,
            );
        }
        let moved_stops: Vec<(LiveStopKey, _)> = store
            .live_stops()
            .iter()
            .filter(|(k, _)| k.service_guid == old_guid && k.run_date == run_date)
            .map(|(k, v)| (k.clone(), v.clone()))
            .collect();
        for (old_key, mut st) in moved_stops {
            store.live_stops_mut().remove(&old_key);
            st.service_guid = new_guid.clone();
            store.live_stops_mut().insert(
                LiveStopKey {
                    service_guid: new_guid.clone(),
                    run_date,
                    stop_key: old_key.stop_key,
                },
                st,
            );
        }
    }
}

/// Re-binds all live runs after an `MCA (F)` replace (`T-CIF-01`).
/// Runs with no matching `(uid, run_date)` in the new `service_days` are emitted
/// as `OrphanedLive` and dropped.
fn rebind_live_runs_after_full_replace<S: Store>(store: &mut S, audit: &mut Vec<AuditEvent>) {
    // Map old (old_guid, run_date) -> Option<new_guid> using rid_aliases.
    let mut guid_date_map: StoreMap<(ServiceGuid, DateYyMmDd), Option<ServiceGuid>> =
        StoreMap::new();
    let old_aliases: Vec<(Rid, ServiceGuid, DateYyMmDd, Option<TrainUid>)> = store
        .rid_aliases()
        .iter()
        .map(|(r, a)| (r.clone(), a.service_guid.clone(), a.run_date, a.train_uid))
        .collect();

    let mut new_aliases = StoreMap::new();
    for (rid, old_guid, run_date, uid_opt) in old_aliases {
        let new_owner = uid_opt.and_then(|uid| {
            store
                .service_days()
                .get(&ServiceDayKey {
                    train_uid: uid,
                    calendar_date: run_date,
                })
                .map(|sd| sd.service_guid.clone())
        });
        guid_date_map.insert((old_guid.clone(), run_date), new_owner.clone());
        match new_owner {
            Some(new_guid) => {
                new_aliases.insert(
                    rid,
                    crate::types::RidAlias {
                        service_guid: new_guid,
                        run_date,
                        train_uid: uid_opt,
                    },
                );
            }
            None => {
                let mut ev = AuditEvent::new(
                    AuditReason::OrphanedLive,
                    "T-CIF-01",
                    crate::audit_detail!(
                        "orphaned live run {} on {:06} after MCA replace",
                        old_guid.as_str(),
                        run_date.0
                    ),
                );
                ev.service_guid = Some(old_guid);
                ev.run_date = Some(run_date);
                ev.rid = Some(rid);
                audit.push(ev);
            }
        }
    }
    *store.rid_aliases_mut() = new_aliases;

    // Re-key live_stops.
    let old_stops: Vec<_> = store.live_stops().values().cloned().collect();
    store.live_stops_mut().clear();
    for mut st in old_stops {
        if let Some(Some(new_guid)) = guid_date_map.get(&(st.service_guid.clone(), st.run_date)) {
            st.service_guid = new_guid.clone();
            let key = LiveStopKey {
                service_guid: new_guid.clone(),
                run_date: st.run_date,
                stop_key: st.stop_key.clone(),
            };
            store.live_stops_mut().insert(key, st);
        }
    }

    // Re-key run_overrides.
    let old_overrides: Vec<_> = store.run_overrides().values().cloned().collect();
    store.run_overrides_mut().clear();
    for mut ro in old_overrides {
        if let Some(Some(new_guid)) = guid_date_map.get(&(ro.service_guid.clone(), ro.run_date)) {
            ro.service_guid = new_guid.clone();
            let key = RunOverrideKey {
                service_guid: new_guid.clone(),
                run_date: ro.run_date,
            };
            store.run_overrides_mut().insert(key, ro);
        }
    }
}
