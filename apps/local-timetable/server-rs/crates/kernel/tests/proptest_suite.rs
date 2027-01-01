//! Property-based tests (`proptest`) verifying kernel invariants over
//! arbitrary inputs, timestamps, sequence numbers, and run dates.

use kernel::{
    apply_cif, apply_darwin, next_cfa_seq, CallKind, CifExtractType, CifFile, CifHeader, CifRecord,
    Crs, DarwinChild, DarwinMessage, DateYyMmDd, Disposition, EpochMs, LiveStopKey, MemoryStore,
    PartitionKey, Platform, PublicHhmm, Rid, ScheduleRecord, ScheduleStop, ServiceDayKey,
    ServiceDayRecord, ServiceGuid, StopKey, StpIndicator, TimePatch, Tiploc, TrainStatus, TrainUid,
    TsLocationUpdate, WttTime,
};
use proptest::prelude::*;

fn uid_a() -> TrainUid {
    TrainUid(*b"C12345")
}

fn tiploc_mkc() -> Tiploc {
    Tiploc::from_bytes_padded(b"MKNK")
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

fn seeded_store(d: DateYyMmDd) -> MemoryStore {
    let mut store = MemoryStore::default();
    let sched = ScheduleRecord {
        service_guid: ServiceGuid::from_cif(uid_a(), d, StpIndicator::P),
        train_uid: uid_a(),
        date_runs_from: d,
        date_runs_to: d,
        days_run: 0b111_1111,
        bank_holiday_running: None,
        train_status: TrainStatus::P,
        train_cat: Some(*b"OO"),
        headcode: Some(*b"1A01"),
        rsid: None,
        toc: *b"LM",
        stp_indicator: StpIndicator::P,
        origin_crs: Some(Crs(*b"MKC")),
        dest_crs: Some(Crs(*b"EUS")),
        origin_std: Some(PublicHhmm(1000)),
        is_passenger: true,
        stops: vec![stop_mkc()],
    };
    let guid = sched.service_guid.clone();
    store.schedules.insert(sched.identity_key(), sched);
    store.service_days.insert(
        ServiceDayKey {
            train_uid: uid_a(),
            calendar_date: d,
        },
        ServiceDayRecord {
            train_uid: uid_a(),
            calendar_date: d,
            service_guid: guid,
            cancelled_by_stp: false,
            conflict_flag: false,
        },
    );
    store.feed_receipt.last_cfa_ref = Some(String::from("REF001"));
    store.feed_receipt.last_cfa_seq = Some(1);
    store
}

proptest! {
    #[test]
    fn cfa_seq_wraps_999_to_001(seq in 1u16..=999u16) {
        let next = next_cfa_seq(seq);
        if seq == 999 {
            prop_assert_eq!(next, 1);
        } else {
            prop_assert_eq!(next, seq + 1);
        }
    }

    #[test]
    fn darwin_ts_preserves_schedules_and_respects_last_ts(
        t1 in 1i64..1_000_000i64,
        t2 in 1i64..1_000_000i64,
        et1 in 0u16..=2359u16,
        et2 in 0u16..=2359u16,
        wet in 0u16..=2359u16,
    ) {
        let d = DateYyMmDd(261231);
        let store = seeded_store(d);
        let sk = stop_mkc().stop_key;
        let part = PartitionKey {
            topic: String::from("prod-json"),
            partition: 0,
        };
        let msg1 = DarwinMessage {
            partition: part.clone(),
            next_offset: 1,
            ts: EpochMs(t1),
            decode_error: None,
            children: vec![DarwinChild::Ts {
                rid: Rid::new("R1"),
                uid: Some(uid_a()),
                run_date: Some(d),
                locations: vec![TsLocationUpdate {
                    stop_key: Some(sk.clone()),
                    tiploc: tiploc_mkc(),
                    arr: None,
                    dep: Some(TimePatch {
                        at: None,
                        at_removed: false,
                        et: Some(PublicHhmm(et1)),
                        wet: Some(PublicHhmm(wet)),
                        et_min: None,
                        et_unknown: None,
                        delayed: None,
                    }),
                    pass: None,
                    platform: None,
                    platsup: None,
                    cis_platsup: None,
                    plat_conf: None,
                    train_length: None,
                    detach_front: None,
                    suppr: None,
                    uncertainty: None,
                    late_reason_code: None,
                }],
            }],
        };
        let out1 = apply_darwin(&store, &msg1);
        prop_assert_eq!(&out1.store.schedules, &store.schedules);

        let msg2 = DarwinMessage {
            partition: part,
            next_offset: 2,
            ts: EpochMs(t2),
            decode_error: None,
            children: vec![DarwinChild::Ts {
                rid: Rid::new("R1"),
                uid: Some(uid_a()),
                run_date: Some(d),
                locations: vec![TsLocationUpdate {
                    stop_key: Some(sk.clone()),
                    tiploc: tiploc_mkc(),
                    arr: None,
                    dep: Some(TimePatch {
                        at: None,
                        at_removed: false,
                        et: Some(PublicHhmm(et2)),
                        wet: None,
                        et_min: None,
                        et_unknown: None,
                        delayed: None,
                    }),
                    pass: None,
                    platform: None,
                    platsup: None,
                    cis_platsup: None,
                    plat_conf: None,
                    train_length: None,
                    detach_front: None,
                    suppr: None,
                    uncertainty: None,
                    late_reason_code: None,
                }],
            }],
        };
        let out2 = apply_darwin(&out1.store, &msg2);
        prop_assert_eq!(&out2.store.schedules, &store.schedules);

        let key = LiveStopKey {
            service_guid: ServiceGuid::from_cif(uid_a(), d, StpIndicator::P),
            run_date: d,
            stop_key: sk,
        };
        let ls = out2.store.live_stops.get(&key).unwrap();
        if t2 >= t1 {
            prop_assert_eq!(ls.dep.et, Some(PublicHhmm(et2)));
            prop_assert_eq!(ls.dep.last_ts, Some(EpochMs(t2)));
        } else {
            prop_assert_eq!(out2.disposition, Disposition::Ignore);
            prop_assert_eq!(ls.dep.et, Some(PublicHhmm(et1)));
            prop_assert_eq!(ls.dep.last_ts, Some(EpochMs(t1)));
        }
        // wet never overwrites et
        prop_assert_eq!(ls.dep.wet, Some(PublicHhmm(wet)));
    }

    #[test]
    fn cif_gap_always_refuses_atomically(bad_seq in 3u16..=999u16) {
        let store = seeded_store(DateYyMmDd(261231));
        let file = CifFile {
            header: CifHeader {
                extract_type: CifExtractType::Update,
                current_file_ref: String::from("REF002"),
                last_file_ref: Some(String::from("REF001")),
                file_seq: Some(bad_seq),
            },
            records: vec![CifRecord::Ti {
                tiploc: tiploc_mkc(),
                crs: Some(Crs(*b"MKC")),
            }],
            service_day_horizon: None,
        };
        let out = apply_cif(&store, &file);
        prop_assert_eq!(out.disposition, Disposition::Refuse);
        prop_assert_eq!(out.store, store);
    }

    #[test]
    fn darwin_decode_error_always_refuses_atomically(offset in 0i64..100_000i64) {
        let store = seeded_store(DateYyMmDd(261231));
        let msg = DarwinMessage {
            partition: PartitionKey {
                topic: String::from("prod-json"),
                partition: 0,
            },
            next_offset: offset,
            ts: EpochMs(500),
            decode_error: Some(String::from("bad json")),
            children: vec![],
        };
        let out = apply_darwin(&store, &msg);
        prop_assert_eq!(out.disposition, Disposition::Refuse);
        prop_assert_eq!(out.store, store);
    }
}
