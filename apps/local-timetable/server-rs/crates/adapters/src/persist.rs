//! Slice-loaded SQLite persistence adapter with always-on `INV-06` persist check.
//!
//! Bridges the pure `no_std + alloc` kernel (`apply_cif`, `apply_darwin`) to
//! SQLite using `O(batch)` RAM:
//! 1. Collect `AffectedKeys` from the incoming `CifFile` or `DarwinMessage`.
//! 2. Slice-load only those keys into a scratch `MemoryStore`.
//! 3. Execute the pure kernel transition.
//! 4. Inside a single SQLite transaction, write the delta + `audit_events` + cursors.
//! 5. Run `verify_inv06` inside the open transaction **before `COMMIT`**.
//!    On mismatch, roll back, record a P0 `audit_events` row outside the rolled-back
//!    tx, and return `Err` (fail loud / halt ingest).

use crate::codecs::{
    decode_override_stops, encode_override_stops, fmt_activity, fmt_assoc_category,
    fmt_assoc_date_ind, fmt_assoc_type, fmt_audit_reason, fmt_bh, fmt_bytes2, fmt_bytes4,
    fmt_call_kind, fmt_crs, fmt_date, fmt_days_run, fmt_first_char, fmt_hhmm, fmt_train_status,
    fmt_uncertainty, parse_activity, parse_assoc_category, parse_assoc_date_ind, parse_assoc_type,
    parse_bh, parse_bytes2, parse_bytes4, parse_call_kind, parse_crs, parse_date, parse_days_run,
    parse_hhmm, parse_stp, parse_train_status, parse_uid, parse_uncertainty,
};
use anyhow::{bail, Context, Result};
use chrono::Utc;
use crate::spool_reader::SpoolRecord;
use kernel::{
    apply_cif, apply_darwin, AssocIdentityKey, AssocRecord, AuditEvent, CifExtractType, CifFile,
    CifIdentityKey, CifRecord, DarwinChild, DarwinMessage, DateYyMmDd, Disposition, EpochMs,
    FeedReceipt, KernelOutcome, LiveAssocKey, LiveAssocRecord, LiveStopKey, LiveStopState,
    MemoryStore, PartitionKey, Platform, Rid, RidAlias, RunOverrideKey,
    RunOverrideState, ScheduleRecord, ScheduleStop, ServiceDayKey, ServiceDayRecord, ServiceGuid,
    StopKey, TimeFieldState, Tiploc, TrainUid, WttTime,
};
use rusqlite::{params, Connection, OptionalExtension, Transaction};
use std::collections::BTreeSet;

/// Exact set of `Store` keys touched by a batch/file (`O(batch size)`).
#[derive(Debug, Clone, Default)]
pub struct AffectedKeys {
    pub tiplocs: BTreeSet<Tiploc>,
    pub schedules: BTreeSet<CifIdentityKey>,
    pub associations: BTreeSet<AssocIdentityKey>,
    pub service_days: BTreeSet<ServiceDayKey>,
    pub rids: BTreeSet<Rid>,
    pub live_stops: BTreeSet<LiveStopKey>,
    pub run_overrides: BTreeSet<RunOverrideKey>,
    pub live_associations: BTreeSet<LiveAssocKey>,
    pub partitions: BTreeSet<PartitionKey>,
    pub include_feed_receipt: bool,
    pub full_replace_cif: bool,
}

impl AffectedKeys {
    pub fn from_cif(file: &CifFile) -> Self {
        let mut keys = Self {
            include_feed_receipt: true,
            full_replace_cif: file.header.extract_type == CifExtractType::Full,
            ..Self::default()
        };
        for rec in &file.records {
            match rec {
                CifRecord::Ti { tiploc, .. } | CifRecord::Td { tiploc } => {
                    keys.tiplocs.insert(*tiploc);
                }
                CifRecord::Ta {
                    old_tiploc,
                    new_tiploc,
                    ..
                } => {
                    keys.tiplocs.insert(*old_tiploc);
                    if let Some(n) = new_tiploc {
                        keys.tiplocs.insert(*n);
                    }
                }
                CifRecord::Aa { record, .. } => {
                    keys.associations.insert(record.identity_key());
                }
                CifRecord::Bs { record, .. } => {
                    keys.schedules.insert(record.identity_key());
                }
                CifRecord::Tn | CifRecord::Ln | CifRecord::Unknown(_) => {}
            }
        }
        keys
    }

    pub fn from_darwin(msg: &DarwinMessage, existing_slice: &MemoryStore) -> Self {
        let mut keys = Self::default();
        keys.partitions.insert(msg.partition.clone());

        for child in &msg.children {
            match child {
                DarwinChild::Ts {
                    rid,
                    uid,
                    run_date,
                    locations,
                } => {
                    keys.rids.insert(rid.clone());
                    if let Some(rd) = *run_date {
                        if let Some(u) = uid {
                            keys.service_days.insert(ServiceDayKey {
                                train_uid: *u,
                                calendar_date: rd,
                            });
                        }
                        let guid = existing_slice
                            .rid_aliases
                            .get(rid)
                            .map(|a| a.service_guid.clone())
                            .or_else(|| {
                                uid.and_then(|u| {
                                    existing_slice
                                        .service_days
                                        .get(&ServiceDayKey {
                                            train_uid: u,
                                            calendar_date: rd,
                                        })
                                        .map(|sd| sd.service_guid.clone())
                                })
                            })
                            .unwrap_or_else(|| ServiceGuid::from_darwin(rid));
                        keys.run_overrides.insert(RunOverrideKey {
                            service_guid: guid.clone(),
                            run_date: rd,
                        });
                        for loc in locations {
                            if let Some(ref sk) = loc.stop_key {
                                keys.live_stops.insert(LiveStopKey {
                                    service_guid: guid.clone(),
                                    run_date: rd,
                                    stop_key: sk.clone(),
                                });
                            }
                        }
                    }
                }
                DarwinChild::Schedule { rid, uid, run_date, .. } => {
                    keys.rids.insert(rid.clone());
                    if let Some(u) = uid {
                        keys.service_days.insert(ServiceDayKey {
                            train_uid: *u,
                            calendar_date: *run_date,
                        });
                    }
                    let guid = existing_slice
                        .rid_aliases
                        .get(rid)
                        .map(|a| a.service_guid.clone())
                        .or_else(|| {
                            uid.and_then(|u| {
                                existing_slice
                                    .service_days
                                    .get(&ServiceDayKey {
                                        train_uid: u,
                                        calendar_date: *run_date,
                                    })
                                    .map(|sd| sd.service_guid.clone())
                            })
                        })
                        .unwrap_or_else(|| ServiceGuid::from_darwin(rid));
                    keys.run_overrides.insert(RunOverrideKey {
                        service_guid: guid,
                        run_date: *run_date,
                    });
                }
                DarwinChild::Deactivated { rid, uid, run_date } => {
                    keys.rids.insert(rid.clone());
                    if let Some(u) = uid {
                        keys.service_days.insert(ServiceDayKey {
                            train_uid: *u,
                            calendar_date: *run_date,
                        });
                    }
                    let guid = existing_slice
                        .rid_aliases
                        .get(rid)
                        .map(|a| a.service_guid.clone())
                        .or_else(|| {
                            uid.and_then(|u| {
                                existing_slice
                                    .service_days
                                    .get(&ServiceDayKey {
                                        train_uid: u,
                                        calendar_date: *run_date,
                                    })
                                    .map(|sd| sd.service_guid.clone())
                            })
                        })
                        .unwrap_or_else(|| ServiceGuid::from_darwin(rid));
                    keys.run_overrides.insert(RunOverrideKey {
                        service_guid: guid,
                        run_date: *run_date,
                    });
                }
                DarwinChild::Association {
                    main_rid,
                    assoc_rid,
                    tiploc,
                    run_date,
                    ..
                } => {
                    keys.live_associations.insert(LiveAssocKey {
                        main_rid: main_rid.clone(),
                        assoc_rid: assoc_rid.clone(),
                        tiploc: *tiploc,
                        run_date: *run_date,
                    });
                }
                DarwinChild::Empty | DarwinChild::IgnoredV1(_) | DarwinChild::Unknown(_) => {}
            }
        }
        keys
    }

    pub fn absorb_store_keys(&mut self, store: &MemoryStore) {
        self.tiplocs.extend(store.tiploc_crs.keys().copied());
        self.schedules.extend(store.schedules.keys().copied());
        self.associations.extend(store.associations.keys().copied());
        self.service_days.extend(store.service_days.keys().copied());
        self.rids.extend(store.rid_aliases.keys().cloned());
        self.live_stops.extend(store.live_stops.keys().cloned());
        self.run_overrides
            .extend(store.run_overrides.keys().cloned());
        self.live_associations
            .extend(store.live_associations.keys().cloned());
        self.partitions.extend(store.kafka_offsets.keys().cloned());
    }
}

/// Applies one decoded `.MCA`/`.CFA` file in a single SQLite transaction,
/// enforcing `INV-06` before `COMMIT`.
pub fn apply_cif_file(conn: &mut Connection, file: &CifFile, file_name: &str) -> Result<Disposition> {
    let mut keys = AffectedKeys::from_cif(file);
    let tx = conn.transaction().context("failed starting CIF tx")?;

    let prev = load_slice(&tx, &keys)?;
    let outcome: KernelOutcome<MemoryStore> = apply_cif(&prev, file);
    let feed_type = match file.header.extract_type {
        CifExtractType::Full => "mca",
        CifExtractType::Update => "cfa",
    };

    if outcome.disposition == Disposition::Refuse {
        write_audit_events(&tx, &outcome.audit_events)?;
        tx.commit()?;
        return Ok(Disposition::Refuse);
    }

    keys.absorb_store_keys(&outcome.store);
    write_slice(&tx, &outcome.store, &keys, Some((feed_type, file_name, &file.header.current_file_ref, file.header.last_file_ref.as_deref())))?;
    write_audit_events(&tx, &outcome.audit_events)?;

    let check = verify_inv06(&tx, &outcome.store, &keys);
    match check {
        Ok(()) => {
            tx.commit().context("failed committing CIF tx")?;
            Ok(outcome.disposition)
        }
        Err(err) => {
            let detail = err.to_string();
            let _ = tx.rollback();
            record_inv06_failure(conn, &detail);
            Err(err)
        }
    }
}

/// Applies one decoded Darwin `SpoolRecord` in a single SQLite transaction:
/// - On decode error or kernel `Refuse`: writes raw payload to `dead_letter`,
///   emits audit event, and advances `kafka_offsets`.
/// - On `Apply` / `Ignore`: writes delta and verifies `INV-06` before `COMMIT`.
pub fn apply_darwin_message(
    conn: &mut Connection,
    record: &SpoolRecord,
    msg: &DarwinMessage,
) -> Result<Disposition> {
    let tx = conn.transaction().context("failed starting Darwin tx")?;

    // First-pass preload of RIDs, service_days, and partitions so we can resolve
    // CIF bindings before loading live_stops / run_overrides.
    let mut seed_keys = AffectedKeys::default();
    seed_keys.partitions.insert(msg.partition.clone());
    for child in &msg.children {
        match child {
            DarwinChild::Ts { rid, uid, run_date, .. } => {
                seed_keys.rids.insert(rid.clone());
                if let (Some(u), Some(rd)) = (uid, *run_date) {
                    seed_keys.service_days.insert(ServiceDayKey {
                        train_uid: *u,
                        calendar_date: rd,
                    });
                }
            }
            DarwinChild::Schedule { rid, uid, run_date, .. }
            | DarwinChild::Deactivated { rid, uid, run_date } => {
                seed_keys.rids.insert(rid.clone());
                if let Some(u) = uid {
                    seed_keys.service_days.insert(ServiceDayKey {
                        train_uid: *u,
                        calendar_date: *run_date,
                    });
                }
            }
            _ => {}
        }
    }
    let seed_store = load_slice(&tx, &seed_keys)?;
    let mut keys = AffectedKeys::from_darwin(msg, &seed_store);
    let prev = load_slice(&tx, &keys)?;

    let outcome = apply_darwin(&prev, msg);
    if outcome.disposition == Disposition::Refuse {
        let now = Utc::now().to_rfc3339();
        let reason = outcome
            .audit_events
            .first()
            .map(|e| e.detail.as_str())
            .unwrap_or("kernel refuse");
        tx.execute(
            "INSERT INTO dead_letter (topic, partition, kafka_offset, message_ts, reason, raw_payload, created_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
            params![
                record.topic,
                record.partition,
                record.offset,
                record.timestamp_ms,
                reason,
                record.raw,
                now
            ],
        )?;
        tx.execute(
            "INSERT INTO kafka_offsets (topic, partition, next_offset, updated_at)
             VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT(topic, partition) DO UPDATE SET
                 next_offset = excluded.next_offset,
                 updated_at = excluded.updated_at",
            params![record.topic, record.partition, msg.next_offset, now],
        )?;
        write_audit_events(&tx, &outcome.audit_events)?;
        tx.commit()?;
        return Ok(Disposition::Refuse);
    }

    keys.absorb_store_keys(&outcome.store);
    write_slice(&tx, &outcome.store, &keys, None)?;
    write_audit_events(&tx, &outcome.audit_events)?;

    let check = verify_inv06(&tx, &outcome.store, &keys);
    match check {
        Ok(()) => {
            tx.commit().context("failed committing Darwin tx")?;
            Ok(outcome.disposition)
        }
        Err(err) => {
            let detail = err.to_string();
            let _ = tx.rollback();
            record_inv06_failure(conn, &detail);
            Err(err)
        }
    }
}

/// Projects only `keys` from SQLite (inside the open transaction) and asserts
/// strict equality with `expected` (`INV-06`).
pub fn verify_inv06(tx: &Transaction<'_>, expected: &MemoryStore, keys: &AffectedKeys) -> Result<()> {
    let projected = load_slice(tx, keys)?;
    if projected != *expected {
        if projected.tiploc_crs != expected.tiploc_crs {
            bail!("INV-06 mismatch in tiploc_map");
        }
        if projected.schedules != expected.schedules {
            bail!("INV-06 mismatch in journeys/calling_points");
        }
        if projected.associations != expected.associations {
            bail!("INV-06 mismatch in associations");
        }
        if projected.service_days != expected.service_days {
            bail!("INV-06 mismatch in service_day");
        }
        if projected.rid_aliases != expected.rid_aliases {
            bail!("INV-06 mismatch in service_aliases");
        }
        if projected.live_stops != expected.live_stops {
            bail!("INV-06 mismatch in live_stops");
        }
        if projected.run_overrides != expected.run_overrides {
            bail!("INV-06 mismatch in run_overrides");
        }
        if projected.live_associations != expected.live_associations {
            bail!("INV-06 mismatch in live_associations");
        }
        if projected.feed_receipt != expected.feed_receipt {
            bail!("INV-06 mismatch in feed_receipt");
        }
        if projected.kafka_offsets != expected.kafka_offsets {
            bail!("INV-06 mismatch in kafka_offsets");
        }
        bail!("INV-06 mismatch between SQLite projection and kernel NextStore");
    }
    Ok(())
}

/// Records a P0 `persist_check_failed` audit event outside the rolled-back tx.
fn record_inv06_failure(conn: &Connection, detail: &str) {
    let now = Utc::now().to_rfc3339();
    let detail_json = serde_json::json!({ "error": detail }).to_string();
    let _ = conn.execute(
        "INSERT INTO audit_events (reason_code, severity, detail_json, created_at)
         VALUES ('persist_check_failed', 'P0', ?1, ?2)",
        params![detail_json, now],
    );
}

/// Loads only `keys` from SQLite into a scratch `MemoryStore`.
pub fn load_slice(conn: &Connection, keys: &AffectedKeys) -> Result<MemoryStore> {
    let mut store = MemoryStore::default();

    for tpl in &keys.tiplocs {
        let row: Option<Option<String>> = conn
            .query_row(
                "SELECT crs FROM tiploc_map WHERE tiploc = ?1",
                params![tpl.trimmed_str()],
                |r| r.get(0),
            )
            .optional()?;
        if let Some(crs_opt) = row {
            store.tiploc_crs.insert(*tpl, crs_opt.as_deref().and_then(parse_crs).map(|c| c.0));
        }
    }

    for key in &keys.schedules {
        let guid = ServiceGuid::from_cif(key.train_uid, key.date_runs_from, key.stp_indicator);
        if let Some(mut sched) = load_journey(conn, guid.as_str())? {
            sched.stops = load_calling_points(conn, guid.as_str())?;
            store.schedules.insert(*key, sched);
        }
    }

    for key in &keys.associations {
        let row: Option<AssocRecord> = conn
            .query_row(
                "SELECT base_uid, assoc_uid, date_runs_from, date_runs_to, days_run,
                        category, date_ind, tiploc, base_suffix, assoc_suffix,
                        assoc_type, stp_indicator
                 FROM associations
                 WHERE base_uid=?1 AND assoc_uid=?2 AND date_runs_from=?3
                   AND stp_indicator=?4 AND tiploc=?5 AND base_suffix=?6 AND assoc_suffix=?7",
                params![
                    key.base_uid.as_str(),
                    key.assoc_uid.as_str(),
                    fmt_date(key.date_runs_from),
                    key.stp_indicator.as_char().to_string(),
                    key.tiploc.trimmed_str(),
                    key.base_suffix.to_string(),
                    key.assoc_suffix.to_string(),
                ],
                |r| {
                    Ok(AssocRecord {
                        base_uid: parse_uid(&r.get::<_, String>(0)?).unwrap_or(key.base_uid),
                        assoc_uid: parse_uid(&r.get::<_, String>(1)?).unwrap_or(key.assoc_uid),
                        date_runs_from: parse_date(&r.get::<_, String>(2)?).unwrap_or(key.date_runs_from),
                        date_runs_to: parse_date(&r.get::<_, String>(3)?).unwrap_or(key.date_runs_from),
                        days_run: parse_days_run(&r.get::<_, String>(4)?),
                        category: parse_assoc_category(&r.get::<_, String>(5)?).unwrap_or(kernel::AssocCategory::Jj),
                        date_ind: parse_assoc_date_ind(&r.get::<_, String>(6)?),
                        tiploc: Tiploc::from_bytes_padded(r.get::<_, String>(7)?.as_bytes()),
                        base_suffix: fmt_first_char(&r.get::<_, String>(8)?),
                        assoc_suffix: fmt_first_char(&r.get::<_, String>(9)?),
                        assoc_type: parse_assoc_type(&r.get::<_, String>(10)?),
                        stp_indicator: parse_stp(&r.get::<_, String>(11)?),
                    })
                },
            )
            .optional()?;
        if let Some(rec) = row {
            store.associations.insert(*key, rec);
        }
    }

    for key in &keys.service_days {
        let row: Option<ServiceDayRecord> = conn
            .query_row(
                "SELECT service_guid, cancelled_by_stp, conflict_flag
                 FROM service_day WHERE train_uid=?1 AND calendar_date=?2",
                params![key.train_uid.as_str(), fmt_date(key.calendar_date)],
                |r| {
                    Ok(ServiceDayRecord {
                        train_uid: key.train_uid,
                        calendar_date: key.calendar_date,
                        service_guid: ServiceGuid(r.get(0)?),
                        cancelled_by_stp: r.get::<_, i64>(1)? != 0,
                        conflict_flag: r.get::<_, i64>(2)? != 0,
                    })
                },
            )
            .optional()?;
        if let Some(rec) = row {
            store.service_days.insert(*key, rec);
        }
    }

    for rid in &keys.rids {
        let row: Option<RidAlias> = conn
            .query_row(
                "SELECT service_guid, run_date, train_uid FROM service_aliases WHERE rid=?1",
                params![rid.as_str()],
                |r| {
                    Ok(RidAlias {
                        service_guid: ServiceGuid(r.get(0)?),
                        run_date: parse_date(&r.get::<_, String>(1)?).unwrap_or(DateYyMmDd(0)),
                        train_uid: r.get::<_, Option<String>>(2)?.as_deref().and_then(parse_uid),
                    })
                },
            )
            .optional()?;
        if let Some(alias) = row {
            store.rid_aliases.insert(rid.clone(), alias);
        }
    }

    for key in &keys.live_stops {
        if let Some(ls) = load_live_stop(conn, key)? {
            store.live_stops.insert(key.clone(), ls);
        }
    }

    for key in &keys.run_overrides {
        if let Some(ro) = load_run_override(conn, key)? {
            store.run_overrides.insert(key.clone(), ro);
        }
    }

    for key in &keys.live_associations {
        let row: Option<LiveAssocRecord> = conn
            .query_row(
                "SELECT category, is_cancelled, is_deleted, last_ts
                 FROM live_associations
                 WHERE main_rid=?1 AND assoc_rid=?2 AND tiploc=?3 AND run_date=?4",
                params![
                    key.main_rid.as_str(),
                    key.assoc_rid.as_str(),
                    key.tiploc.trimmed_str(),
                    fmt_date(key.run_date),
                ],
                |r| {
                    Ok(LiveAssocRecord {
                        main_rid: key.main_rid.clone(),
                        assoc_rid: key.assoc_rid.clone(),
                        tiploc: key.tiploc,
                        run_date: key.run_date,
                        category: parse_assoc_category(&r.get::<_, String>(0)?)
                            .unwrap_or(kernel::AssocCategory::Jj),
                        is_cancelled: r.get::<_, i64>(1)? != 0,
                        is_deleted: r.get::<_, i64>(2)? != 0,
                        last_ts: r.get::<_, Option<i64>>(3)?.map(EpochMs),
                    })
                },
            )
            .optional()?;
        if let Some(rec) = row {
            store.live_associations.insert(key.clone(), rec);
        }
    }

    if keys.include_feed_receipt {
        store.feed_receipt = load_feed_receipt(conn)?;
    }

    for pk in &keys.partitions {
        let off: Option<i64> = conn
            .query_row(
                "SELECT next_offset FROM kafka_offsets WHERE topic=?1 AND partition=?2",
                params![pk.topic, pk.partition],
                |r| r.get(0),
            )
            .optional()?;
        if let Some(next_offset) = off {
            store.kafka_offsets.insert(pk.clone(), next_offset);
        }
    }

    Ok(store)
}

fn load_journey(conn: &Connection, guid: &str) -> Result<Option<ScheduleRecord>> {
    conn.query_row(
        "SELECT service_guid, train_uid, date_runs_from, date_runs_to, days_run,
                bank_holiday_running, train_status, train_cat, headcode, rsid,
                toc, stp_indicator, origin_crs, dest_crs, origin_std, is_passenger
         FROM journeys WHERE service_guid = ?1",
        params![guid],
        |r| {
            let from = parse_date(&r.get::<_, String>(2)?).unwrap_or(DateYyMmDd(0));
            let to = parse_date(&r.get::<_, String>(3)?).unwrap_or(from);
            Ok(ScheduleRecord {
                service_guid: ServiceGuid(r.get(0)?),
                train_uid: parse_uid(&r.get::<_, String>(1)?).unwrap_or(TrainUid(*b"      ")),
                date_runs_from: from,
                date_runs_to: to,
                days_run: parse_days_run(&r.get::<_, String>(4)?),
                bank_holiday_running: r
                    .get::<_, Option<String>>(5)?
                    .as_deref()
                    .and_then(parse_bh),
                train_status: parse_train_status(&r.get::<_, String>(6)?),
                train_cat: r.get::<_, Option<String>>(7)?.as_deref().and_then(parse_bytes2),
                headcode: r.get::<_, Option<String>>(8)?.as_deref().and_then(parse_bytes4),
                rsid: r.get::<_, Option<String>>(9)?.map(kernel::Rsid),
                toc: parse_bytes2(&r.get::<_, String>(10)?).unwrap_or([b' ', b' ']),
                stp_indicator: parse_stp(&r.get::<_, String>(11)?),
                origin_crs: r.get::<_, Option<String>>(12)?.as_deref().and_then(parse_crs),
                dest_crs: r.get::<_, Option<String>>(13)?.as_deref().and_then(parse_crs),
                origin_std: r.get::<_, Option<String>>(14)?.as_deref().and_then(parse_hhmm),
                is_passenger: r.get::<_, i64>(15)? != 0,
                stops: Vec::new(),
            })
        },
    )
    .optional()
    .map_err(Into::into)
}

fn load_calling_points(conn: &Connection, guid: &str) -> Result<Vec<ScheduleStop>> {
    let mut stmt = conn.prepare(
        "SELECT seq, stop_key, tiploc, loc_suffix, crs, public_arr, public_dep,
                wtt_arr_sec, wtt_dep_sec, wtt_pass_sec, planned_platform,
                activity_raw, call_kind, cr_headcode, cr_train_cat, cr_rsid
         FROM calling_points WHERE service_guid=?1 ORDER BY seq ASC",
    )?;
    let rows = stmt.query_map(params![guid], |r| {
        Ok(ScheduleStop {
            seq: r.get::<_, i64>(0)? as u16,
            stop_key: StopKey(r.get(1)?),
            tiploc: Tiploc::from_bytes_padded(r.get::<_, String>(2)?.as_bytes()),
            loc_suffix: fmt_first_char(&r.get::<_, String>(3)?),
            crs: r.get::<_, Option<String>>(4)?.as_deref().and_then(parse_crs),
            public_arr: r.get::<_, Option<String>>(5)?.as_deref().and_then(parse_hhmm),
            public_dep: r.get::<_, Option<String>>(6)?.as_deref().and_then(parse_hhmm),
            wtt_arr: r.get::<_, Option<u32>>(7)?.map(WttTime),
            wtt_dep: r.get::<_, Option<u32>>(8)?.map(WttTime),
            wtt_pass: r.get::<_, Option<u32>>(9)?.map(WttTime),
            planned_platform: r.get::<_, Option<String>>(10)?.map(Platform),
            activity_raw: parse_activity(&r.get::<_, String>(11)?),
            call_kind: parse_call_kind(&r.get::<_, String>(12)?),
            cr_headcode: r.get::<_, Option<String>>(13)?.as_deref().and_then(parse_bytes4),
            cr_train_cat: r.get::<_, Option<String>>(14)?.as_deref().and_then(parse_bytes2),
            cr_rsid: r.get::<_, Option<String>>(15)?.map(kernel::Rsid),
        })
    })?;
    let mut out = Vec::new();
    for row in rows {
        out.push(row?);
    }
    Ok(out)
}

fn load_live_stop(conn: &Connection, key: &LiveStopKey) -> Result<Option<LiveStopState>> {
    conn.query_row(
        "SELECT arr_at, arr_et, arr_wet, arr_et_min, arr_et_unknown, arr_delayed, arr_last_ts,
                dep_at, dep_et, dep_wet, dep_et_min, dep_et_unknown, dep_delayed, dep_last_ts,
                pass_at, pass_et, pass_wet, pass_et_min, pass_et_unknown, pass_delayed, pass_last_ts,
                platform, platsup, cis_platsup, plat_conf, plat_last_ts,
                train_length, length_last_ts, detach_front, suppr, uncertainty, late_reason_code
         FROM live_stops
         WHERE service_guid=?1 AND run_date=?2 AND stop_key=?3",
        params![key.service_guid.as_str(), fmt_date(key.run_date), key.stop_key.0],
        |r| {
            Ok(LiveStopState {
                service_guid: key.service_guid.clone(),
                run_date: key.run_date,
                stop_key: key.stop_key.clone(),
                arr: TimeFieldState {
                    at: r.get::<_, Option<String>>(0)?.as_deref().and_then(parse_hhmm),
                    et: r.get::<_, Option<String>>(1)?.as_deref().and_then(parse_hhmm),
                    wet: r.get::<_, Option<String>>(2)?.as_deref().and_then(parse_hhmm),
                    et_min: r.get::<_, Option<String>>(3)?.as_deref().and_then(parse_hhmm),
                    et_unknown: r.get::<_, i64>(4)? != 0,
                    delayed: r.get::<_, i64>(5)? != 0,
                    last_ts: r.get::<_, Option<i64>>(6)?.map(EpochMs),
                },
                dep: TimeFieldState {
                    at: r.get::<_, Option<String>>(7)?.as_deref().and_then(parse_hhmm),
                    et: r.get::<_, Option<String>>(8)?.as_deref().and_then(parse_hhmm),
                    wet: r.get::<_, Option<String>>(9)?.as_deref().and_then(parse_hhmm),
                    et_min: r.get::<_, Option<String>>(10)?.as_deref().and_then(parse_hhmm),
                    et_unknown: r.get::<_, i64>(11)? != 0,
                    delayed: r.get::<_, i64>(12)? != 0,
                    last_ts: r.get::<_, Option<i64>>(13)?.map(EpochMs),
                },
                pass: TimeFieldState {
                    at: r.get::<_, Option<String>>(14)?.as_deref().and_then(parse_hhmm),
                    et: r.get::<_, Option<String>>(15)?.as_deref().and_then(parse_hhmm),
                    wet: r.get::<_, Option<String>>(16)?.as_deref().and_then(parse_hhmm),
                    et_min: r.get::<_, Option<String>>(17)?.as_deref().and_then(parse_hhmm),
                    et_unknown: r.get::<_, i64>(18)? != 0,
                    delayed: r.get::<_, i64>(19)? != 0,
                    last_ts: r.get::<_, Option<i64>>(20)?.map(EpochMs),
                },
                platform: r.get::<_, Option<String>>(21)?.map(Platform),
                platsup: r.get::<_, i64>(22)? != 0,
                cis_platsup: r.get::<_, i64>(23)? != 0,
                plat_conf: r.get::<_, i64>(24)? != 0,
                plat_last_ts: r.get::<_, Option<i64>>(25)?.map(EpochMs),
                train_length: r.get::<_, Option<i64>>(26)?.map(|v| v as u8),
                length_last_ts: r.get::<_, Option<i64>>(27)?.map(EpochMs),
                detach_front: r.get::<_, i64>(28)? != 0,
                suppr: r.get::<_, i64>(29)? != 0,
                uncertainty: r.get::<_, Option<String>>(30)?.as_deref().and_then(parse_uncertainty),
                late_reason_code: r.get::<_, Option<i64>>(31)?.map(|v| v as u16),
            })
        },
    )
    .optional()
    .map_err(Into::into)
}

fn load_run_override(conn: &Connection, key: &RunOverrideKey) -> Result<Option<RunOverrideState>> {
    conn.query_row(
        "SELECT rid, is_darwin_only, is_passenger_svc, cancelled, deactivated, deleted,
                diverted_via, cancel_reason_code, diversion_reason_code, late_reason_code,
                override_stops_json, last_ts
         FROM run_overrides WHERE service_guid=?1 AND run_date=?2",
        params![key.service_guid.as_str(), fmt_date(key.run_date)],
        |r| {
            Ok(RunOverrideState {
                service_guid: key.service_guid.clone(),
                run_date: key.run_date,
                rid: r.get::<_, Option<String>>(0)?.map(Rid),
                is_darwin_only: r.get::<_, i64>(1)? != 0,
                is_passenger_svc: r.get::<_, Option<i64>>(2)?.map(|v| v != 0),
                cancelled: r.get::<_, i64>(3)? != 0,
                deactivated: r.get::<_, i64>(4)? != 0,
                deleted: r.get::<_, i64>(5)? != 0,
                diverted_via: r
                    .get::<_, Option<String>>(6)?
                    .map(|s| Tiploc::from_bytes_padded(s.as_bytes())),
                cancel_reason_code: r.get::<_, Option<i64>>(7)?.map(|v| v as u16),
                diversion_reason_code: r.get::<_, Option<i64>>(8)?.map(|v| v as u16),
                late_reason_code: r.get::<_, Option<i64>>(9)?.map(|v| v as u16),
                override_stops: r
                    .get::<_, Option<String>>(10)?
                    .map(|j| decode_override_stops(&j)),
                last_ts: r.get::<_, Option<i64>>(11)?.map(EpochMs),
            })
        },
    )
    .optional()
    .map_err(Into::into)
}

fn load_feed_receipt(conn: &Connection) -> Result<FeedReceipt> {
    let mut fr = FeedReceipt::default();
    let mut stmt = conn.prepare("SELECT feed_type, file_seq, current_file_ref FROM feed_receipt")?;
    let rows = stmt.query_map([], |r| {
        Ok((
            r.get::<_, String>(0)?,
            r.get::<_, Option<String>>(1)?,
            r.get::<_, Option<String>>(2)?,
        ))
    })?;
    for row in rows {
        let (ft, seq_s, cur_ref) = row?;
        let seq = seq_s.and_then(|s| s.parse::<u16>().ok());
        match ft.as_str() {
            "mca" => fr.last_mca_seq = seq,
            "cfa" => {
                fr.last_cfa_seq = seq;
                fr.last_cfa_ref = cur_ref;
            }
            _ => {}
        }
    }
    Ok(fr)
}

fn write_slice(
    tx: &Transaction<'_>,
    store: &MemoryStore,
    keys: &AffectedKeys,
    feed_meta: Option<(&str, &str, &str, Option<&str>)>,
) -> Result<()> {
    let now = Utc::now().to_rfc3339();

    if keys.full_replace_cif {
        tx.execute("DELETE FROM service_day", [])?;
        tx.execute("DELETE FROM calling_points", [])?;
        tx.execute("DELETE FROM journeys", [])?;
        tx.execute("DELETE FROM associations", [])?;
    }

    for tpl in &keys.tiplocs {
        if let Some(crs_opt) = store.tiploc_crs.get(tpl) {
            let crs_s = crs_opt.map(|c| String::from_utf8_lossy(&c).to_string());
            tx.execute(
                "INSERT INTO tiploc_map (tiploc, crs, source, updated_at)
                 VALUES (?1, ?2, 'cif_ti', ?3)
                 ON CONFLICT(tiploc) DO UPDATE SET
                     crs = excluded.crs,
                     source = 'cif_ta',
                     updated_at = excluded.updated_at",
                params![tpl.trimmed_str(), crs_s, now],
            )?;
        } else {
            tx.execute(
                "DELETE FROM tiploc_map WHERE tiploc=?1",
                params![tpl.trimmed_str()],
            )?;
        }
    }

    for key in &keys.schedules {
        let guid = ServiceGuid::from_cif(key.train_uid, key.date_runs_from, key.stp_indicator);
        if let Some(sched) = store.schedules.get(key) {
            tx.execute(
                "INSERT INTO journeys (
                    service_guid, train_uid, date_runs_from, date_runs_to, days_run,
                    bank_holiday_running, train_status, train_cat, headcode, rsid,
                    toc, stp_indicator, origin_crs, dest_crs, origin_std, is_passenger
                ) VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14,?15,?16)
                ON CONFLICT(service_guid) DO UPDATE SET
                    date_runs_to=excluded.date_runs_to,
                    days_run=excluded.days_run,
                    bank_holiday_running=excluded.bank_holiday_running,
                    train_status=excluded.train_status,
                    train_cat=excluded.train_cat,
                    headcode=excluded.headcode,
                    rsid=excluded.rsid,
                    toc=excluded.toc,
                    origin_crs=excluded.origin_crs,
                    dest_crs=excluded.dest_crs,
                    origin_std=excluded.origin_std,
                    is_passenger=excluded.is_passenger",
                params![
                    sched.service_guid.as_str(),
                    sched.train_uid.as_str(),
                    fmt_date(sched.date_runs_from),
                    fmt_date(sched.date_runs_to),
                    fmt_days_run(sched.days_run),
                    sched.bank_holiday_running.map(fmt_bh),
                    fmt_train_status(sched.train_status),
                    sched.train_cat.map(fmt_bytes2),
                    sched.headcode.map(fmt_bytes4),
                    sched.rsid.as_ref().map(|r| r.0.as_str()),
                    fmt_bytes2(sched.toc),
                    sched.stp_indicator.as_char().to_string(),
                    sched.origin_crs.map(fmt_crs),
                    sched.dest_crs.map(fmt_crs),
                    sched.origin_std.map(fmt_hhmm),
                    sched.is_passenger as i64,
                ],
            )?;
            tx.execute(
                "DELETE FROM calling_points WHERE service_guid=?1",
                params![sched.service_guid.as_str()],
            )?;
            for stop in &sched.stops {
                tx.execute(
                    "INSERT INTO calling_points (
                        service_guid, seq, stop_key, tiploc, loc_suffix, crs,
                        public_arr, public_dep, wtt_arr_sec, wtt_dep_sec, wtt_pass_sec,
                        planned_platform, activity_raw, call_kind,
                        cr_headcode, cr_train_cat, cr_rsid
                    ) VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14,?15,?16,?17)",
                    params![
                        sched.service_guid.as_str(),
                        stop.seq as i64,
                        stop.stop_key.0,
                        stop.tiploc.trimmed_str(),
                        stop.loc_suffix.to_string(),
                        stop.crs.map(fmt_crs),
                        stop.public_arr.map(fmt_hhmm),
                        stop.public_dep.map(fmt_hhmm),
                        stop.wtt_arr.map(|t| t.0),
                        stop.wtt_dep.map(|t| t.0),
                        stop.wtt_pass.map(|t| t.0),
                        stop.planned_platform.as_ref().map(|p| p.0.as_str()),
                        fmt_activity(stop.activity_raw),
                        fmt_call_kind(stop.call_kind),
                        stop.cr_headcode.map(fmt_bytes4),
                        stop.cr_train_cat.map(fmt_bytes2),
                        stop.cr_rsid.as_ref().map(|r| r.0.as_str()),
                    ],
                )?;
            }
        } else {
            tx.execute(
                "DELETE FROM journeys WHERE service_guid=?1",
                params![guid.as_str()],
            )?;
        }
    }

    for key in &keys.associations {
        if let Some(a) = store.associations.get(key) {
            tx.execute(
                "INSERT INTO associations (
                    base_uid, assoc_uid, date_runs_from, date_runs_to, days_run,
                    category, date_ind, tiploc, base_suffix, assoc_suffix,
                    assoc_type, stp_indicator
                ) VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12)
                ON CONFLICT(base_uid, assoc_uid, date_runs_from, stp_indicator, tiploc, base_suffix, assoc_suffix)
                DO UPDATE SET
                    date_runs_to=excluded.date_runs_to,
                    days_run=excluded.days_run,
                    category=excluded.category,
                    date_ind=excluded.date_ind,
                    assoc_type=excluded.assoc_type",
                params![
                    a.base_uid.as_str(),
                    a.assoc_uid.as_str(),
                    fmt_date(a.date_runs_from),
                    fmt_date(a.date_runs_to),
                    fmt_days_run(a.days_run),
                    fmt_assoc_category(a.category),
                    fmt_assoc_date_ind(a.date_ind),
                    a.tiploc.trimmed_str(),
                    a.base_suffix.to_string(),
                    a.assoc_suffix.to_string(),
                    fmt_assoc_type(a.assoc_type),
                    a.stp_indicator.as_char().to_string(),
                ],
            )?;
        } else {
            tx.execute(
                "DELETE FROM associations
                 WHERE base_uid=?1 AND assoc_uid=?2 AND date_runs_from=?3
                   AND stp_indicator=?4 AND tiploc=?5 AND base_suffix=?6 AND assoc_suffix=?7",
                params![
                    key.base_uid.as_str(),
                    key.assoc_uid.as_str(),
                    fmt_date(key.date_runs_from),
                    key.stp_indicator.as_char().to_string(),
                    key.tiploc.trimmed_str(),
                    key.base_suffix.to_string(),
                    key.assoc_suffix.to_string(),
                ],
            )?;
        }
    }

    for key in &keys.service_days {
        if let Some(sd) = store.service_days.get(key) {
            tx.execute(
                "INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled_by_stp, conflict_flag)
                 VALUES (?1,?2,?3,?4,?5)
                 ON CONFLICT(train_uid, calendar_date) DO UPDATE SET
                     service_guid=excluded.service_guid,
                     cancelled_by_stp=excluded.cancelled_by_stp,
                     conflict_flag=excluded.conflict_flag",
                params![
                    sd.train_uid.as_str(),
                    fmt_date(sd.calendar_date),
                    sd.service_guid.as_str(),
                    sd.cancelled_by_stp as i64,
                    sd.conflict_flag as i64,
                ],
            )?;
        } else {
            tx.execute(
                "DELETE FROM service_day WHERE train_uid=?1 AND calendar_date=?2",
                params![key.train_uid.as_str(), fmt_date(key.calendar_date)],
            )?;
        }
    }

    for rid in &keys.rids {
        if let Some(alias) = store.rid_aliases.get(rid) {
            tx.execute(
                "INSERT INTO service_aliases (rid, service_guid, run_date, train_uid, updated_at)
                 VALUES (?1,?2,?3,?4,?5)
                 ON CONFLICT(rid) DO UPDATE SET
                     service_guid=excluded.service_guid,
                     run_date=excluded.run_date,
                     train_uid=excluded.train_uid,
                     updated_at=excluded.updated_at",
                params![
                    rid.as_str(),
                    alias.service_guid.as_str(),
                    fmt_date(alias.run_date),
                    alias.train_uid.map(|u| u.as_str().to_string()),
                    now
                ],
            )?;
        }
    }

    for key in &keys.live_stops {
        if let Some(ls) = store.live_stops.get(key) {
            tx.execute(
                "INSERT INTO live_stops (
                    service_guid, run_date, stop_key,
                    arr_at, arr_et, arr_wet, arr_et_min, arr_et_unknown, arr_delayed, arr_last_ts,
                    dep_at, dep_et, dep_wet, dep_et_min, dep_et_unknown, dep_delayed, dep_last_ts,
                    pass_at, pass_et, pass_wet, pass_et_min, pass_et_unknown, pass_delayed, pass_last_ts,
                    platform, platsup, cis_platsup, plat_conf, plat_last_ts,
                    train_length, length_last_ts, detach_front, suppr, uncertainty, late_reason_code
                ) VALUES (
                    ?1,?2,?3,
                    ?4,?5,?6,?7,?8,?9,?10,
                    ?11,?12,?13,?14,?15,?16,?17,
                    ?18,?19,?20,?21,?22,?23,?24,
                    ?25,?26,?27,?28,?29,
                    ?30,?31,?32,?33,?34,?35
                )
                ON CONFLICT(service_guid, run_date, stop_key) DO UPDATE SET
                    arr_at=excluded.arr_at, arr_et=excluded.arr_et, arr_wet=excluded.arr_wet,
                    arr_et_min=excluded.arr_et_min, arr_et_unknown=excluded.arr_et_unknown,
                    arr_delayed=excluded.arr_delayed, arr_last_ts=excluded.arr_last_ts,
                    dep_at=excluded.dep_at, dep_et=excluded.dep_et, dep_wet=excluded.dep_wet,
                    dep_et_min=excluded.dep_et_min, dep_et_unknown=excluded.dep_et_unknown,
                    dep_delayed=excluded.dep_delayed, dep_last_ts=excluded.dep_last_ts,
                    pass_at=excluded.pass_at, pass_et=excluded.pass_et, pass_wet=excluded.pass_wet,
                    pass_et_min=excluded.pass_et_min, pass_et_unknown=excluded.pass_et_unknown,
                    pass_delayed=excluded.pass_delayed, pass_last_ts=excluded.pass_last_ts,
                    platform=excluded.platform, platsup=excluded.platsup, cis_platsup=excluded.cis_platsup,
                    plat_conf=excluded.plat_conf, plat_last_ts=excluded.plat_last_ts,
                    train_length=excluded.train_length, length_last_ts=excluded.length_last_ts,
                    detach_front=excluded.detach_front, suppr=excluded.suppr,
                    uncertainty=excluded.uncertainty, late_reason_code=excluded.late_reason_code",
                params![
                    ls.service_guid.as_str(),
                    fmt_date(ls.run_date),
                    ls.stop_key.0,
                    ls.arr.at.map(fmt_hhmm),
                    ls.arr.et.map(fmt_hhmm),
                    ls.arr.wet.map(fmt_hhmm),
                    ls.arr.et_min.map(fmt_hhmm),
                    ls.arr.et_unknown as i64,
                    ls.arr.delayed as i64,
                    ls.arr.last_ts.map(|t| t.0),
                    ls.dep.at.map(fmt_hhmm),
                    ls.dep.et.map(fmt_hhmm),
                    ls.dep.wet.map(fmt_hhmm),
                    ls.dep.et_min.map(fmt_hhmm),
                    ls.dep.et_unknown as i64,
                    ls.dep.delayed as i64,
                    ls.dep.last_ts.map(|t| t.0),
                    ls.pass.at.map(fmt_hhmm),
                    ls.pass.et.map(fmt_hhmm),
                    ls.pass.wet.map(fmt_hhmm),
                    ls.pass.et_min.map(fmt_hhmm),
                    ls.pass.et_unknown as i64,
                    ls.pass.delayed as i64,
                    ls.pass.last_ts.map(|t| t.0),
                    ls.platform.as_ref().map(|p| p.0.as_str()),
                    ls.platsup as i64,
                    ls.cis_platsup as i64,
                    ls.plat_conf as i64,
                    ls.plat_last_ts.map(|t| t.0),
                    ls.train_length.map(|v| v as i64),
                    ls.length_last_ts.map(|t| t.0),
                    ls.detach_front as i64,
                    ls.suppr as i64,
                    ls.uncertainty.map(fmt_uncertainty),
                    ls.late_reason_code.map(|v| v as i64),
                ],
            )?;
        }
    }

    for key in &keys.run_overrides {
        if let Some(ro) = store.run_overrides.get(key) {
            tx.execute(
                "INSERT INTO run_overrides (
                    service_guid, run_date, rid, is_darwin_only, is_passenger_svc,
                    cancelled, deactivated, deleted, diverted_via,
                    cancel_reason_code, diversion_reason_code, late_reason_code,
                    override_stops_json, last_ts
                ) VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9,?10,?11,?12,?13,?14)
                ON CONFLICT(service_guid, run_date) DO UPDATE SET
                    rid=excluded.rid,
                    is_darwin_only=excluded.is_darwin_only,
                    is_passenger_svc=excluded.is_passenger_svc,
                    cancelled=excluded.cancelled,
                    deactivated=excluded.deactivated,
                    deleted=excluded.deleted,
                    diverted_via=excluded.diverted_via,
                    cancel_reason_code=excluded.cancel_reason_code,
                    diversion_reason_code=excluded.diversion_reason_code,
                    late_reason_code=excluded.late_reason_code,
                    override_stops_json=excluded.override_stops_json,
                    last_ts=excluded.last_ts",
                params![
                    ro.service_guid.as_str(),
                    fmt_date(ro.run_date),
                    ro.rid.as_ref().map(|r| r.0.as_str()),
                    ro.is_darwin_only as i64,
                    ro.is_passenger_svc.map(|v| v as i64),
                    ro.cancelled as i64,
                    ro.deactivated as i64,
                    ro.deleted as i64,
                    ro.diverted_via.map(|t| t.trimmed_str().to_string()),
                    ro.cancel_reason_code.map(|v| v as i64),
                    ro.diversion_reason_code.map(|v| v as i64),
                    ro.late_reason_code.map(|v| v as i64),
                    ro.override_stops
                        .as_deref()
                        .map(encode_override_stops),
                    ro.last_ts.map(|t| t.0),
                ],
            )?;
        }
    }

    for key in &keys.live_associations {
        if let Some(la) = store.live_associations.get(key) {
            tx.execute(
                "INSERT INTO live_associations (
                    main_rid, assoc_rid, tiploc, run_date, category,
                    is_cancelled, is_deleted, last_ts
                ) VALUES (?1,?2,?3,?4,?5,?6,?7,?8)
                ON CONFLICT(main_rid, assoc_rid, tiploc, run_date) DO UPDATE SET
                    category=excluded.category,
                    is_cancelled=excluded.is_cancelled,
                    is_deleted=excluded.is_deleted,
                    last_ts=excluded.last_ts",
                params![
                    la.main_rid.as_str(),
                    la.assoc_rid.as_str(),
                    la.tiploc.trimmed_str(),
                    fmt_date(la.run_date),
                    fmt_assoc_category(la.category),
                    la.is_cancelled as i64,
                    la.is_deleted as i64,
                    la.last_ts.map(|t| t.0),
                ],
            )?;
        }
    }

    if let Some((feed_type, file_name, current_ref, last_ref)) = feed_meta {
        let seq = match feed_type {
            "mca" => store.feed_receipt.last_mca_seq.map(|s| s.to_string()),
            _ => store.feed_receipt.last_cfa_seq.map(|s| s.to_string()),
        };
        tx.execute(
            "INSERT INTO feed_receipt (feed_type, file_name, file_seq, current_file_ref, last_file_ref, applied_at)
             VALUES (?1,?2,?3,?4,?5,?6)
             ON CONFLICT(feed_type) DO UPDATE SET
                 file_name=excluded.file_name,
                 file_seq=excluded.file_seq,
                 current_file_ref=excluded.current_file_ref,
                 last_file_ref=excluded.last_file_ref,
                 applied_at=excluded.applied_at",
            params![feed_type, file_name, seq, current_ref, last_ref, now],
        )?;
    }

    for pk in &keys.partitions {
        if let Some(&next_offset) = store.kafka_offsets.get(pk) {
            tx.execute(
                "INSERT INTO kafka_offsets (topic, partition, next_offset, updated_at)
                 VALUES (?1,?2,?3,?4)
                 ON CONFLICT(topic, partition) DO UPDATE SET
                     next_offset=excluded.next_offset,
                     updated_at=excluded.updated_at",
                params![pk.topic, pk.partition, next_offset, now],
            )?;
        }
    }

    Ok(())
}

fn write_audit_events(tx: &Transaction<'_>, events: &[AuditEvent]) -> Result<()> {
    if events.is_empty() {
        return Ok(());
    }
    let now = Utc::now().to_rfc3339();
    let mut stmt = tx.prepare(
        "INSERT INTO audit_events (reason_code, severity, service_guid, run_date, rid, detail_json, created_at)
         VALUES (?1,?2,?3,?4,?5,?6,?7)",
    )?;
    for ev in events {
        let detail = serde_json::json!({ "rule_id": ev.rule_id, "detail": ev.detail }).to_string();
        let severity = match ev.reason {
            kernel::AuditReason::DecodeError
            | kernel::AuditReason::UnknownCifRecord
            | kernel::AuditReason::UnknownDarwinChild => "P1",
            kernel::AuditReason::StaleTs => "info",
            _ => "P2",
        };
        stmt.execute(params![
            fmt_audit_reason(ev.reason),
            severity,
            ev.service_guid.as_ref().map(|g| g.as_str()),
            ev.run_date.map(fmt_date),
            ev.rid.as_ref().map(|r| r.as_str()),
            detail,
            now
        ])?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::cif_decoder::decode_cif;
    use crate::darwin_decoder::decode_darwin_message;
    use crate::schema::init_db;
    use std::collections::BTreeMap;

    fn line80(prefix: &str) -> Vec<u8> {
        let mut b = vec![b' '; 80];
        let pb = prefix.as_bytes();
        b[..pb.len()].copy_from_slice(pb);
        b
    }

    #[test]
    fn cif_and_darwin_roundtrip_with_inv06_and_dead_letter() {
        let mut conn = Connection::open_in_memory().unwrap();
        init_db(&conn).unwrap();

        let mut hd = line80("HD");
        hd[30..37].copy_from_slice(b"DF00001");
        hd[46] = b'F';
        let mut bs = line80("BSN");
        bs[3..9].copy_from_slice(b"A12345");
        bs[9..15].copy_from_slice(b"270101");
        bs[15..21].copy_from_slice(b"270101");
        bs[21..28].copy_from_slice(b"1111111");
        bs[29] = b'P';
        bs[32..36].copy_from_slice(b"1A01");
        bs[79] = b'P';
        let mut bx = line80("BX");
        bx[11..13].copy_from_slice(b"LM");
        let mut lo = line80("LO");
        lo[2..8].copy_from_slice(b"EUSTON");
        lo[10..15].copy_from_slice(b"0800 ");
        lo[15..19].copy_from_slice(b"0800");
        let mut lt = line80("LT");
        lt[2..8].copy_from_slice(b"BHAMNS");
        lt[10..15].copy_from_slice(b"0915 ");
        lt[15..19].copy_from_slice(b"0915");
        let mut raw = Vec::new();
        for l in [hd, bs, bx, lo, lt, line80("ZZ")] {
            raw.extend_from_slice(&l);
            raw.push(b'\n');
        }
        let mut tip = BTreeMap::new();
        tip.insert("EUSTON".to_string(), Some("EUS".to_string()));
        tip.insert("BHAMNS".to_string(), Some("BHM".to_string()));
        let cif = decode_cif(&raw, &tip).unwrap();
        let disp = apply_cif_file(&mut conn, &cif, "toc-full.mca").unwrap();
        assert_eq!(disp, Disposition::Apply);

        // Apply valid Darwin TS
        let xml = r#"<Pport ts="2027-01-01T07:55:00Z">
          <uR><TS rid="202701018001234" uid="A12345" ssd="2027-01-01">
            <Location tpl="EUSTON" wtd="08:00"><dep et="08:03"/><plat cisPlatsup="true">10</plat></Location>
          </TS></uR></Pport>"#;
        let rec = SpoolRecord {
            topic: "darwin-pp".to_string(),
            partition: 0,
            offset: 100,
            timestamp_ms: Some(1_798_790_100_000),
            raw: xml.to_string(),
        };
        let msg = decode_darwin_message(&rec.topic, rec.partition, rec.offset + 1, 0, &rec.raw);
        let disp = apply_darwin_message(&mut conn, &rec, &msg).unwrap();
        assert_eq!(disp, Disposition::Apply);

        let next_off: i64 = conn
            .query_row(
                "SELECT next_offset FROM kafka_offsets WHERE topic='darwin-pp' AND partition=0",
                [],
                |r| r.get(0),
            )
            .unwrap();
        assert_eq!(next_off, 101);

        // Malformed message -> dead_letter + offset still advances
        let bad = SpoolRecord {
            topic: "darwin-pp".to_string(),
            partition: 0,
            offset: 101,
            timestamp_ms: Some(1_798_790_101_000),
            raw: "<broken".to_string(),
        };
        let bad_msg = decode_darwin_message(&bad.topic, bad.partition, bad.offset + 1, 0, &bad.raw);
        let bad_disp = apply_darwin_message(&mut conn, &bad, &bad_msg).unwrap();
        assert_eq!(bad_disp, Disposition::Refuse);

        let dl_count: i64 = conn
            .query_row("SELECT COUNT(*) FROM dead_letter", [], |r| r.get(0))
            .unwrap();
        assert_eq!(dl_count, 1);
        let next_off2: i64 = conn
            .query_row(
                "SELECT next_offset FROM kafka_offsets WHERE topic='darwin-pp' AND partition=0",
                [],
                |r| r.get(0),
            )
            .unwrap();
        assert_eq!(next_off2, 102);
    }

    #[test]
    fn inv06_mismatch_rolls_back_and_records_p0_audit() {
        let mut conn = Connection::open_in_memory().unwrap();
        init_db(&conn).unwrap();

        let tx = conn.transaction().unwrap();
        tx.execute(
            "INSERT INTO kafka_offsets (topic, partition, next_offset, updated_at) VALUES ('t', 0, 5, 'now')",
            [],
        )
        .unwrap();
        let mut keys = AffectedKeys::default();
        let pk = PartitionKey {
            topic: "t".to_string(),
            partition: 0,
        };
        keys.partitions.insert(pk.clone());
        let mut wrong = MemoryStore::default();
        wrong.kafka_offsets.insert(pk, 999);

        let err = verify_inv06(&tx, &wrong, &keys).unwrap_err();
        let detail = err.to_string();
        tx.rollback().unwrap();
        record_inv06_failure(&conn, &detail);

        let off_count: i64 = conn
            .query_row("SELECT COUNT(*) FROM kafka_offsets", [], |r| r.get(0))
            .unwrap();
        assert_eq!(off_count, 0, "tx must have rolled back");
        let p0_count: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM audit_events WHERE reason_code='persist_check_failed' AND severity='P0'",
                [],
                |r| r.get(0),
            )
            .unwrap();
        assert_eq!(p0_count, 1);
    }
}
