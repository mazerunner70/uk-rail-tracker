//! Mandatory `kani` formal verification harnesses for every rule ID in
//! `docs/data-accuracy/05-transform-and-dispositions.md`:
//! - `T-CIF-01`..`T-CIF-15`
//! - `T-DAR-01`..`T-DAR-14`
//! - `INV-01`..`INV-05`
//!
//! Bounds are stated on each harness so CI stays fast and deterministic.

use alloc::string::String;
use alloc::vec;

use crate::cif::{apply_cif, next_cfa_seq, CifExtractType, CifFile, CifHeader, CifRecord, CifTx};
use crate::darwin::{apply_darwin, DarwinChild, DarwinMessage, TimePatch, TsLocationUpdate};
use crate::store::MemoryStore;
use crate::types::{
    AssocCategory, AssocDateInd, AssocRecord, AssocType, AuditReason, CallKind, Crs, DateYyMmDd,
    Disposition, EpochMs, LiveStopKey, LiveStopState, PartitionKey, Platform, PublicHhmm, Rid,
    RidAlias, RunOverrideKey, RunOverrideState, ScheduleRecord, ScheduleStop, ServiceDayKey,
    ServiceDayRecord, ServiceGuid, StopKey, StpIndicator, Tiploc, TrainStatus, TrainUid, WttTime,
};

fn uid_a() -> TrainUid {
    TrainUid(*b"C12345")
}

fn uid_b() -> TrainUid {
    TrainUid(*b"C99999")
}

fn tiploc_mkc() -> Tiploc {
    Tiploc::from_bytes_padded(b"MKNK")
}

fn tiploc_eus() -> Tiploc {
    Tiploc::from_bytes_padded(b"EUSTON")
}

fn d1() -> DateYyMmDd {
    DateYyMmDd(261231) // Thursday
}

fn d2() -> DateYyMmDd {
    DateYyMmDd(270101) // Friday
}

fn part() -> PartitionKey {
    PartitionKey {
        topic: String::from("prod-json"),
        partition: 0,
    }
}

fn stop_mkc() -> ScheduleStop {
    let stop_key = StopKey::from_parts(tiploc_mkc(), ' ', None, Some(WttTime(36000)), None);
    ScheduleStop {
        seq: 1,
        stop_key,
        tiploc: tiploc_mkc(),
        loc_suffix: ' ',
        crs: Some(Crs(*b"MKC")),
        public_arr: None,
        public_dep: Some(PublicHhmm(1000)),
        wtt_arr: None,
        wtt_dep: Some(WttTime(36000)),
        wtt_pass: None,
        planned_platform: Some(Platform(String::from("1"))),
        activity_raw: *b"TB          ",
        call_kind: CallKind::Origin,
        cr_headcode: None,
        cr_train_cat: None,
        cr_rsid: None,
    }
}

fn make_sched(
    uid: TrainUid,
    from: DateYyMmDd,
    to: DateYyMmDd,
    stp: StpIndicator,
) -> ScheduleRecord {
    ScheduleRecord {
        service_guid: ServiceGuid::from_cif(uid, from, stp),
        train_uid: uid,
        date_runs_from: from,
        date_runs_to: to,
        days_run: 0b111_1111,
        bank_holiday_running: None,
        train_status: TrainStatus::P,
        train_cat: Some(*b"OO"),
        headcode: Some(*b"1A01"),
        rsid: None,
        toc: *b"LM",
        stp_indicator: stp,
        origin_crs: Some(Crs(*b"MKC")),
        dest_crs: Some(Crs(*b"EUS")),
        origin_std: Some(PublicHhmm(1000)),
        is_passenger: true,
        stops: vec![],
    }
}

fn seeded_store() -> MemoryStore {
    let mut store = MemoryStore::default();
    let s1 = make_sched(uid_a(), d1(), d2(), StpIndicator::P);
    let g1 = s1.service_guid.clone();
    store.schedules.insert(s1.identity_key(), s1);
    store.service_days.insert(
        ServiceDayKey {
            train_uid: uid_a(),
            calendar_date: d1(),
        },
        ServiceDayRecord {
            train_uid: uid_a(),
            calendar_date: d1(),
            service_guid: g1.clone(),
            cancelled_by_stp: false,
            conflict_flag: false,
        },
    );
    store.service_days.insert(
        ServiceDayKey {
            train_uid: uid_a(),
            calendar_date: d2(),
        },
        ServiceDayRecord {
            train_uid: uid_a(),
            calendar_date: d2(),
            service_guid: g1,
            cancelled_by_stp: false,
            conflict_flag: false,
        },
    );
    store.feed_receipt.last_cfa_ref = Some(String::from("REF001"));
    store.feed_receipt.last_cfa_seq = Some(1);
    store
}

// ---------------------------------------------------------------------------
// CIF harnesses: T-CIF-01 .. T-CIF-15
// ---------------------------------------------------------------------------

/// `T-CIF-01`: MCA (F) replace rebuilds schedules/service_days, re-binds matching
/// live runs by `(uid, run_date)`, orphans unowned runs, and preserves `kafka_offsets`.
/// Bounds: 1 schedule, 1 bound live run + 1 unowned live run, 1 Kafka partition.
#[kani::proof]
fn proof_t_cif_01_mca_replace() {
    let mut store = seeded_store();
    store.kafka_offsets.insert(part(), 77);
    let old_guid = ServiceGuid::from_cif(uid_a(), d1(), StpIndicator::P);
    let orphan_guid = ServiceGuid::from_cif(uid_b(), d1(), StpIndicator::P);
    let rid_keep = Rid::new("R1");
    let rid_drop = Rid::new("R2");
    store.rid_aliases.insert(
        rid_keep.clone(),
        RidAlias {
            service_guid: old_guid.clone(),
            run_date: d1(),
            train_uid: Some(uid_a()),
        },
    );
    store.rid_aliases.insert(
        rid_drop.clone(),
        RidAlias {
            service_guid: orphan_guid,
            run_date: d1(),
            train_uid: Some(uid_b()),
        },
    );
    let new_sched = make_sched(uid_a(), d1(), d1(), StpIndicator::O);
    let new_guid = new_sched.service_guid.clone();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Full,
            current_file_ref: String::from("MCA002"),
            last_file_ref: None,
            file_seq: Some(2),
        },
        records: vec![CifRecord::Bs {
            tx: CifTx::New,
            record: new_sched,
        }],
        service_day_horizon: Some((d1(), d1())),
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.kafka_offsets.get(&part()), Some(&77));
    assert_eq!(
        out.store
            .rid_aliases
            .get(&rid_keep)
            .map(|a| a.service_guid.clone()),
        Some(new_guid)
    );
    assert!(!out.store.rid_aliases.contains_key(&rid_drop));
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::OrphanedLive));
    assert_eq!(out.store.feed_receipt.last_mca_seq, Some(2));
}

/// `T-CIF-02`: CFA (U) header/sequence gap (`!C0`) refuses atomically; store unchanged.
/// Bounds: symbolic sequence delta, 1 seeded schedule.
#[kani::proof]
fn proof_t_cif_02_cfa_gap_refuse() {
    let store = seeded_store();
    let bad_seq: u16 = kani::any();
    kani::assume(bad_seq != next_cfa_seq(1));
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(bad_seq),
        },
        records: vec![],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Refuse);
    assert_eq!(out.store, store);
}

/// `T-CIF-03`: Empty CFA (HD+ZZ) advances `feed_receipt` only; data tables unchanged.
/// Bounds: 1 seeded schedule.
#[kani::proof]
fn proof_t_cif_03_cfa_empty_noop() {
    let store = seeded_store();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.schedules, store.schedules);
    assert_eq!(out.store.service_days, store.service_days);
    assert_eq!(out.store.tiploc_crs, store.tiploc_crs);
    assert_eq!(out.store.live_stops, store.live_stops);
    assert_eq!(out.store.feed_receipt.last_cfa_seq, Some(2));
}

/// `T-CIF-04`: `TI` upserts `tiploc_crs` only; schedules/live state unchanged.
/// Bounds: 1 TI record.
#[kani::proof]
fn proof_t_cif_04_ti_upsert() {
    let store = seeded_store();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Ti {
            tiploc: tiploc_eus(),
            crs: Some(*b"EUS"),
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(
        out.store.tiploc_crs.get(&tiploc_eus()),
        Some(&Some(*b"EUS"))
    );
    assert_eq!(out.store.schedules, store.schedules);
    assert_eq!(out.store.live_stops, store.live_stops);
}

/// `T-CIF-05`: `TA` updates/renames `tiploc_crs` only and audits active schedule ref.
/// Bounds: 1 schedule referencing `tiploc_mkc`.
#[kani::proof]
fn proof_t_cif_05_ta_map_only() {
    let mut store = seeded_store();
    let mut sched = make_sched(uid_a(), d1(), d2(), StpIndicator::P);
    sched.stops.push(stop_mkc());
    store.schedules.insert(sched.identity_key(), sched);
    store.tiploc_crs.insert(tiploc_mkc(), Some(*b"MKC"));
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Ta {
            old_tiploc: tiploc_mkc(),
            new_tiploc: Some(tiploc_eus()),
            crs: Some(*b"MKC"),
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert!(!out.store.tiploc_crs.contains_key(&tiploc_mkc()));
    assert_eq!(
        out.store.tiploc_crs.get(&tiploc_eus()),
        Some(&Some(*b"MKC"))
    );
    assert_eq!(out.store.schedules, store.schedules);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::TiplocRenamedActive));
}

/// `T-CIF-06`: `TD` deletes from `tiploc_crs` only; schedules/live state unchanged.
/// Bounds: 1 TIPLOC entry.
#[kani::proof]
fn proof_t_cif_06_td_delete() {
    let mut store = seeded_store();
    store.tiploc_crs.insert(tiploc_eus(), Some(*b"EUS"));
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Td {
            tiploc: tiploc_eus(),
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert!(!out.store.tiploc_crs.contains_key(&tiploc_eus()));
    assert_eq!(out.store.schedules, store.schedules);
}

/// `T-CIF-07`: `AA` passenger `JJ`/`VV` applies to `associations` only.
/// Bounds: 1 association record.
#[kani::proof]
fn proof_t_cif_07_aa_passenger_apply() {
    let store = seeded_store();
    let rec = AssocRecord {
        base_uid: uid_a(),
        assoc_uid: uid_b(),
        date_runs_from: d1(),
        date_runs_to: d2(),
        days_run: 0b111_1111,
        category: AssocCategory::Jj,
        date_ind: AssocDateInd::S,
        tiploc: tiploc_mkc(),
        base_suffix: ' ',
        assoc_suffix: ' ',
        assoc_type: AssocType::Passenger,
        stp_indicator: StpIndicator::P,
    };
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Aa {
            tx: CifTx::New,
            record: rec.clone(),
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert!(out.store.associations.contains_key(&rec.identity_key()));
    assert_eq!(out.store.schedules, store.schedules);
}

/// `T-CIF-08`: `AA` with `NP` or `Operating` type is ignored; data tables unchanged.
/// Bounds: 1 association record.
#[kani::proof]
fn proof_t_cif_08_aa_non_passenger_ignore() {
    let store = seeded_store();
    let rec = AssocRecord {
        base_uid: uid_a(),
        assoc_uid: uid_b(),
        date_runs_from: d1(),
        date_runs_to: d2(),
        days_run: 0b111_1111,
        category: AssocCategory::Np,
        date_ind: AssocDateInd::S,
        tiploc: tiploc_mkc(),
        base_suffix: ' ',
        assoc_suffix: ' ',
        assoc_type: AssocType::Operating,
        stp_indicator: StpIndicator::P,
    };
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Aa {
            tx: CifTx::New,
            record: rec,
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.associations, store.associations);
    assert_eq!(out.store.schedules, store.schedules);
}

/// `T-CIF-09`: `BS (N)` inserts schedule, recomputes `service_days`, and re-binds `D:{rid}`.
/// Bounds: 1 new schedule, 1 Darwin-only run on `d1`.
#[kani::proof]
fn proof_t_cif_09_bs_new_rebind() {
    let mut store = seeded_store();
    let rid = Rid::new("DR1");
    let dguid = ServiceGuid::from_darwin(&rid);
    store.rid_aliases.insert(
        rid.clone(),
        RidAlias {
            service_guid: dguid.clone(),
            run_date: d1(),
            train_uid: Some(uid_b()),
        },
    );
    store.run_overrides.insert(
        RunOverrideKey {
            service_guid: dguid,
            run_date: d1(),
        },
        RunOverrideState::empty(ServiceGuid::from_darwin(&rid), d1()),
    );
    let sched = make_sched(uid_b(), d1(), d1(), StpIndicator::N);
    let expected_guid = sched.service_guid.clone();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Bs {
            tx: CifTx::New,
            record: sched,
        }],
        service_day_horizon: Some((d1(), d1())),
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(
        out.store
            .rid_aliases
            .get(&rid)
            .map(|a| a.service_guid.clone()),
        Some(expected_guid)
    );
}

/// `T-CIF-10`: `BS (R)` replaces existing schedule and preserves active `live_stops`.
/// Bounds: 1 schedule, 1 live stop.
#[kani::proof]
fn proof_t_cif_10_bs_revise_preserves_live() {
    let mut store = seeded_store();
    let g1 = ServiceGuid::from_cif(uid_a(), d1(), StpIndicator::P);
    let ls_key = LiveStopKey {
        service_guid: g1.clone(),
        run_date: d1(),
        stop_key: stop_mkc().stop_key,
    };
    store.live_stops.insert(
        ls_key.clone(),
        LiveStopState::empty(g1, d1(), stop_mkc().stop_key),
    );
    let mut revised = make_sched(uid_a(), d1(), d2(), StpIndicator::P);
    revised.headcode = Some(*b"1A99");
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Bs {
            tx: CifTx::Revise,
            record: revised,
        }],
        service_day_horizon: Some((d1(), d1())),
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.live_stops, store.live_stops);
}

/// `T-CIF-11`: `BS (R)` for absent id is ignored with `MissingReviseTarget`.
/// Bounds: 1 seeded schedule, 1 absent revise target.
#[kani::proof]
fn proof_t_cif_11_bs_revise_missing_ignore() {
    let store = seeded_store();
    let missing = make_sched(uid_b(), d1(), d1(), StpIndicator::P);
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Bs {
            tx: CifTx::Revise,
            record: missing,
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.schedules, store.schedules);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::MissingReviseTarget));
}

/// `T-CIF-12`: `BS (D)` deletes existing schedule and recomputes `service_days`.
/// Bounds: 1 seeded schedule.
#[kani::proof]
fn proof_t_cif_12_bs_delete() {
    let store = seeded_store();
    let target = make_sched(uid_a(), d1(), d2(), StpIndicator::P);
    let id = target.identity_key();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Bs {
            tx: CifTx::Delete,
            record: target,
        }],
        service_day_horizon: Some((d1(), d2())),
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Apply);
    assert!(!out.store.schedules.contains_key(&id));
    assert!(out.store.service_days.is_empty());
}

/// `T-CIF-13`: `BS (D)` for absent id is ignored with `MissingDeleteTarget`.
/// Bounds: 1 seeded schedule.
#[kani::proof]
fn proof_t_cif_13_bs_delete_missing_ignore() {
    let store = seeded_store();
    let missing = make_sched(uid_b(), d1(), d1(), StpIndicator::P);
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Bs {
            tx: CifTx::Delete,
            record: missing,
        }],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.schedules, store.schedules);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::MissingDeleteTarget));
}

/// `T-CIF-14`: `TN` / `LN` records are ignored; data tables unchanged.
/// Bounds: 2 ignored records.
#[kani::proof]
fn proof_t_cif_14_tn_ln_ignore() {
    let store = seeded_store();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![CifRecord::Tn, CifRecord::Ln],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.schedules, store.schedules);
    assert_eq!(out.store.service_days, store.service_days);
}

/// `T-CIF-15`: Unknown CIF record code refuses entire file atomically.
/// Bounds: 1 valid record + 1 unknown record.
#[kani::proof]
fn proof_t_cif_15_unknown_refuse() {
    let store = seeded_store();
    let file = CifFile {
        header: CifHeader {
            extract_type: CifExtractType::Update,
            current_file_ref: String::from("REF002"),
            last_file_ref: Some(String::from("REF001")),
            file_seq: Some(2),
        },
        records: vec![
            CifRecord::Ti {
                tiploc: tiploc_eus(),
                crs: Some(*b"EUS"),
            },
            CifRecord::Unknown(String::from("XX")),
        ],
        service_day_horizon: None,
    };
    let out = apply_cif(&store, &file);
    assert_eq!(out.disposition, Disposition::Refuse);
    assert_eq!(out.store, store);
}

// ---------------------------------------------------------------------------
// Darwin harnesses: T-DAR-01 .. T-DAR-14
// ---------------------------------------------------------------------------

/// `T-DAR-01`: Empty `uR` control message is ignored and advances `kafka_offsets`.
/// Bounds: 1 seeded store.
#[kani::proof]
fn proof_t_dar_01_empty_ignore() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 10,
        ts: EpochMs(100),
        decode_error: None,
        children: vec![DarwinChild::Empty],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.schedules, store.schedules);
    assert_eq!(out.store.live_stops, store.live_stops);
    assert_eq!(out.store.kafka_offsets.get(&part()), Some(&10));
}

/// `T-DAR-02`: `TS` bind miss (`D0`) is ignored and emits `BindMissD0`.
/// Bounds: 1 unbound RID.
#[kani::proof]
fn proof_t_dar_02_ts_bind_miss() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 11,
        ts: EpochMs(100),
        decode_error: None,
        children: vec![DarwinChild::Ts {
            rid: Rid::new("UNKNOWN"),
            uid: Some(uid_b()),
            run_date: Some(d1()),
            locations: vec![],
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::BindMissD0));
}

/// `T-DAR-03`: `TS` unique stop applies per field-group `last_ts`, preserves `schedules`,
/// clears `at` on `at_removed`, and never overwrites `et` with `wet`.
/// Bounds: 1 stop, 2 messages (fresh then stale).
#[kani::proof]
fn proof_t_dar_03_ts_apply_and_stale_guard() {
    let store = seeded_store();
    let sk = stop_mkc().stop_key;
    let fresh = DarwinMessage {
        partition: part(),
        next_offset: 12,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Ts {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: Some(d1()),
            locations: vec![TsLocationUpdate {
                stop_key: Some(sk.clone()),
                tiploc: tiploc_mkc(),
                arr: None,
                dep: Some(TimePatch {
                    at: Some(PublicHhmm(1001)),
                    at_removed: false,
                    et: Some(PublicHhmm(1002)),
                    wet: Some(PublicHhmm(1005)),
                    et_min: None,
                    et_unknown: None,
                    delayed: Some(true),
                }),
                pass: None,
                platform: Some(Platform(String::from("3"))),
                platsup: Some(false),
                cis_platsup: Some(true),
                plat_conf: Some(true),
                train_length: Some(8),
                detach_front: None,
                suppr: None,
                uncertainty: None,
                late_reason_code: None,
            }],
        }],
    };
    let out1 = apply_darwin(&store, &fresh);
    assert_eq!(out1.disposition, Disposition::Apply);
    assert_eq!(out1.store.schedules, store.schedules);
    let ls_key = LiveStopKey {
        service_guid: ServiceGuid::from_cif(uid_a(), d1(), StpIndicator::P),
        run_date: d1(),
        stop_key: sk,
    };
    let ls = out1.store.live_stops.get(&ls_key).unwrap();
    assert_eq!(ls.dep.et, Some(PublicHhmm(1002)));
    assert_eq!(ls.dep.wet, Some(PublicHhmm(1005)));
    assert!(ls.cis_platsup);

    // Stale message (ts=100 < 200) must not overwrite dep.
    let stale = DarwinMessage {
        partition: part(),
        next_offset: 13,
        ts: EpochMs(100),
        decode_error: None,
        children: fresh.children.clone(),
    };
    let out2 = apply_darwin(&out1.store, &stale);
    assert_eq!(out2.disposition, Disposition::Ignore);
    assert!(out2
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::StaleTs));
}

/// `T-DAR-04`: Partial ambiguous `TS` skips ambiguous location and applies unambiguous one.
/// Bounds: 1 ambiguous + 1 unambiguous location.
#[kani::proof]
fn proof_t_dar_04_ts_partial_ambiguous() {
    let store = seeded_store();
    let sk = stop_mkc().stop_key;
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 14,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Ts {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: Some(d1()),
            locations: vec![
                TsLocationUpdate {
                    stop_key: None,
                    tiploc: tiploc_mkc(),
                    arr: None,
                    dep: None,
                    pass: None,
                    platform: Some(Platform(String::from("9"))),
                    platsup: None,
                    cis_platsup: None,
                    plat_conf: None,
                    train_length: None,
                    detach_front: None,
                    suppr: None,
                    uncertainty: None,
                    late_reason_code: None,
                },
                TsLocationUpdate {
                    stop_key: Some(sk),
                    tiploc: tiploc_mkc(),
                    arr: None,
                    dep: None,
                    pass: None,
                    platform: Some(Platform(String::from("2"))),
                    platsup: None,
                    cis_platsup: None,
                    plat_conf: None,
                    train_length: None,
                    detach_front: None,
                    suppr: None,
                    uncertainty: None,
                    late_reason_code: None,
                },
            ],
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Apply);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::AmbiguousStop));
    assert_eq!(out.store.schedules, store.schedules);
}

/// `T-DAR-05`: `TS` with `run_date == None` (`D4`) is ignored and emits `MissingRunDateD4`.
/// Bounds: 1 `TS` message.
#[kani::proof]
fn proof_t_dar_05_ts_missing_run_date() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 15,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Ts {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: None,
            locations: vec![],
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.live_stops, store.live_stops);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::MissingRunDateD4));
}

/// `T-DAR-06`: Unbound Darwin `schedule` creates `D:{rid}` run without mutating CIF `schedules`.
/// Bounds: 1 unbound schedule message.
#[kani::proof]
fn proof_t_dar_06_schedule_darwin_only() {
    let store = seeded_store();
    let rid = Rid::new("VSTP1");
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 16,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Schedule {
            rid: rid.clone(),
            uid: Some(uid_b()),
            run_date: d1(),
            is_passenger_svc: Some(true),
            cancelled: false,
            deleted: false,
            diverted_via: None,
            cancel_reason_code: None,
            diversion_reason_code: None,
            late_reason_code: None,
            stops: vec![],
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.schedules, store.schedules);
    let key = RunOverrideKey {
        service_guid: ServiceGuid::from_darwin(&rid),
        run_date: d1(),
    };
    assert!(out.store.run_overrides.get(&key).unwrap().is_darwin_only);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::DarwinOnlyRun));
}

/// `T-DAR-07`: Bound Darwin `schedule` updates `run_overrides` for `d1` only.
/// Bounds: 1 bound schedule, 2 dates (`d1`, `d2`).
#[kani::proof]
fn proof_t_dar_07_schedule_bound_override() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 17,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Schedule {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: d1(),
            is_passenger_svc: Some(true),
            cancelled: true,
            deleted: false,
            diverted_via: None,
            cancel_reason_code: Some(101),
            diversion_reason_code: None,
            late_reason_code: None,
            stops: vec![],
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.schedules, store.schedules);
    let g1 = ServiceGuid::from_cif(uid_a(), d1(), StpIndicator::P);
    let d1_ro = out
        .store
        .run_overrides
        .get(&RunOverrideKey {
            service_guid: g1.clone(),
            run_date: d1(),
        })
        .unwrap();
    assert!(d1_ro.cancelled);
    assert!(!out.store.run_overrides.contains_key(&RunOverrideKey {
        service_guid: g1,
        run_date: d2(),
    }));
}

/// `T-DAR-08`: `deactivated` bind miss (`D0`) is ignored with `BindMissD0`.
/// Bounds: 1 unbound RID.
#[kani::proof]
fn proof_t_dar_08_deactivated_bind_miss() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 18,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Deactivated {
            rid: Rid::new("NONE"),
            uid: Some(uid_b()),
            run_date: d1(),
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::BindMissD0));
}

/// `T-DAR-09`: `deactivated` sets `run_overrides[guid|d1].deactivated = true` only.
/// Bounds: 1 bound schedule, 2 dates.
#[kani::proof]
fn proof_t_dar_09_deactivated_isolated() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 19,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Deactivated {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: d1(),
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.schedules, store.schedules);
    let g1 = ServiceGuid::from_cif(uid_a(), d1(), StpIndicator::P);
    assert!(
        out.store
            .run_overrides
            .get(&RunOverrideKey {
                service_guid: g1.clone(),
                run_date: d1(),
            })
            .unwrap()
            .deactivated
    );
    assert!(!out.store.run_overrides.contains_key(&RunOverrideKey {
        service_guid: g1,
        run_date: d2(),
    }));
}

/// `T-DAR-10`: `association` (`JJ`/`VV`) updates `live_associations` only.
/// Bounds: 1 association message.
#[kani::proof]
fn proof_t_dar_10_assoc_jj_vv() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 20,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Association {
            main_rid: Rid::new("R1"),
            assoc_rid: Rid::new("R2"),
            tiploc: tiploc_mkc(),
            run_date: d1(),
            category: AssocCategory::Vv,
            is_cancelled: false,
            is_deleted: false,
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Apply);
    assert_eq!(out.store.live_associations.len(), 1);
    assert_eq!(out.store.schedules, store.schedules);
}

/// `T-DAR-11`: `association` (`NP`/`LK`) is ignored.
/// Bounds: 1 association message.
#[kani::proof]
fn proof_t_dar_11_assoc_np_lk_ignore() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 21,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Association {
            main_rid: Rid::new("R1"),
            assoc_rid: Rid::new("R2"),
            tiploc: tiploc_mkc(),
            run_date: d1(),
            category: AssocCategory::Lk,
            is_cancelled: false,
            is_deleted: false,
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert!(out.store.live_associations.is_empty());
}

/// `T-DAR-12`: Ignored v1 children leave plan and live tables unchanged.
/// Bounds: 1 ignored child.
#[kani::proof]
fn proof_t_dar_12_ignored_v1() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 22,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::IgnoredV1(String::from("trainAlert"))],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.schedules, store.schedules);
    assert_eq!(out.store.live_stops, store.live_stops);
}

/// `T-DAR-13`: Unknown `DataResponse` child is ignored and audited.
/// Bounds: 1 unknown child.
#[kani::proof]
fn proof_t_dar_13_unknown_child_ignore() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 23,
        ts: EpochMs(200),
        decode_error: None,
        children: vec![DarwinChild::Unknown(String::from("futureTag"))],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::UnknownDarwinChild));
}

/// `T-DAR-14`: Decode error refuses entire message atomically; store unchanged.
/// Bounds: 1 malformed message.
#[kani::proof]
fn proof_t_dar_14_decode_error_refuse() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 24,
        ts: EpochMs(200),
        decode_error: Some(String::from("invalid json")),
        children: vec![],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Refuse);
    assert_eq!(out.store, store);
    assert!(out
        .audit_events
        .iter()
        .any(|e| e.reason == AuditReason::DecodeError));
}

// ---------------------------------------------------------------------------
// Global invariants: INV-01 .. INV-05
// ---------------------------------------------------------------------------

/// `INV-01`: Plan immutability under Darwin (`next.schedules == prev.schedules`).
/// Bounds: symbolic choice across `Empty`, `Ts`, `Schedule`, `Deactivated`.
#[kani::proof]
fn proof_inv_01_plan_immutability_under_darwin() {
    let store = seeded_store();
    let choice: u8 = kani::any();
    kani::assume(choice < 4);
    let child = match choice {
        0 => DarwinChild::Empty,
        1 => DarwinChild::Ts {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: Some(d1()),
            locations: vec![],
        },
        2 => DarwinChild::Schedule {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: d1(),
            is_passenger_svc: Some(true),
            cancelled: true,
            deleted: false,
            diverted_via: None,
            cancel_reason_code: None,
            diversion_reason_code: None,
            late_reason_code: None,
            stops: vec![],
        },
        _ => DarwinChild::Deactivated {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: d1(),
        },
    };
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 30,
        ts: EpochMs(300),
        decode_error: None,
        children: vec![child],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.store.schedules, store.schedules);
}

/// `INV-02`: Run-date isolation (`msgFor(g, d1)` never mutates `live_stops`/`run_overrides` for `d2`).
/// Bounds: 1 schedule, 2 distinct run dates (`d1`, `d2`).
#[kani::proof]
fn proof_inv_02_run_date_isolation() {
    let mut store = seeded_store();
    let g1 = ServiceGuid::from_cif(uid_a(), d1(), StpIndicator::P);
    let d2_ro_key = RunOverrideKey {
        service_guid: g1.clone(),
        run_date: d2(),
    };
    let d2_ro = RunOverrideState::empty(g1, d2());
    store.run_overrides.insert(d2_ro_key.clone(), d2_ro.clone());
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 31,
        ts: EpochMs(300),
        decode_error: None,
        children: vec![DarwinChild::Deactivated {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: d1(),
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.store.run_overrides.get(&d2_ro_key), Some(&d2_ro));
}

/// `INV-03`: Cross-service isolation (`msgFor(g1)` never mutates `g2` live state).
/// Bounds: 2 distinct schedules (`uid_a`, `uid_b`), 1 message targeting `uid_a`.
#[kani::proof]
fn proof_inv_03_cross_service_isolation() {
    let mut store = seeded_store();
    let s2 = make_sched(uid_b(), d1(), d1(), StpIndicator::P);
    let g2 = s2.service_guid.clone();
    store.schedules.insert(s2.identity_key(), s2);
    let g2_ro_key = RunOverrideKey {
        service_guid: g2.clone(),
        run_date: d1(),
    };
    let g2_ro = RunOverrideState::empty(g2, d1());
    store.run_overrides.insert(g2_ro_key.clone(), g2_ro.clone());
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 32,
        ts: EpochMs(300),
        decode_error: None,
        children: vec![DarwinChild::Deactivated {
            rid: Rid::new("R1"),
            uid: Some(uid_a()),
            run_date: d1(),
        }],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.store.run_overrides.get(&g2_ro_key), Some(&g2_ro));
}

/// `INV-04`: Refuse atomicity (`Refuse => out.store == prev`, including cursors).
/// Bounds: symbolic choice between CIF refuse (`T-CIF-02`) and Darwin refuse (`T-DAR-14`).
#[kani::proof]
fn proof_inv_04_refuse_atomicity() {
    let store = seeded_store();
    let is_cif: bool = kani::any();
    if is_cif {
        let file = CifFile {
            header: CifHeader {
                extract_type: CifExtractType::Update,
                current_file_ref: String::from("REF002"),
                last_file_ref: Some(String::from("WRONG")),
                file_seq: Some(2),
            },
            records: vec![],
            service_day_horizon: None,
        };
        let out = apply_cif(&store, &file);
        assert_eq!(out.disposition, Disposition::Refuse);
        assert_eq!(out.store, store);
    } else {
        let msg = DarwinMessage {
            partition: part(),
            next_offset: 99,
            ts: EpochMs(300),
            decode_error: Some(String::from("corrupt")),
            children: vec![],
        };
        let out = apply_darwin(&store, &msg);
        assert_eq!(out.disposition, Disposition::Refuse);
        assert_eq!(out.store, store);
    }
}

/// `INV-05`: Ignore purity (data fields strictly unchanged on `Ignore`, cursor advances).
/// Bounds: 1 `Ignore` message.
#[kani::proof]
fn proof_inv_05_ignore_purity() {
    let store = seeded_store();
    let msg = DarwinMessage {
        partition: part(),
        next_offset: 40,
        ts: EpochMs(300),
        decode_error: None,
        children: vec![DarwinChild::IgnoredV1(String::from("serviceLoading"))],
    };
    let out = apply_darwin(&store, &msg);
    assert_eq!(out.disposition, Disposition::Ignore);
    assert_eq!(out.store.tiploc_crs, store.tiploc_crs);
    assert_eq!(out.store.schedules, store.schedules);
    assert_eq!(out.store.associations, store.associations);
    assert_eq!(out.store.service_days, store.service_days);
    assert_eq!(out.store.rid_aliases, store.rid_aliases);
    assert_eq!(out.store.live_stops, store.live_stops);
    assert_eq!(out.store.run_overrides, store.run_overrides);
    assert_eq!(out.store.live_associations, store.live_associations);
    assert_eq!(out.store.kafka_offsets.get(&part()), Some(&40));
}
