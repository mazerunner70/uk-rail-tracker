//! 80-byte zero-copy CIF (`.MCA` / `.CFA`) decoder producing `kernel::CifFile`.
//!
//! Handles `HD`, `TI`, `TA`, `TD`, `AA`, `BS`, `BX`, `LO`, `CR`, `LI`, `LT`, `ZZ`
//! with fixed-offset byte slicing (zero regexes, zero per-field heap churn while
//! scanning).

use crate::codecs::{
    parse_activity, parse_assoc_category, parse_assoc_date_ind, parse_assoc_type, parse_bh,
    parse_bytes2, parse_bytes4, parse_crs, parse_date, parse_days_run, parse_hhmm, parse_stp,
    parse_train_status, parse_uid, parse_wtt_time,
};
use anyhow::{bail, Result};
use kernel::{
    AssocCategory, AssocRecord, AssocType, CallKind, CifExtractType, CifFile, CifHeader,
    CifRecord, CifTx, Crs, Platform, PublicHhmm, Rsid, ScheduleRecord, ScheduleStop, ServiceGuid,
    StopKey, Tiploc, TrainStatus, WttTime,
};
use std::collections::BTreeMap;

/// Pending `CR` (change en route) metadata attached to the next stop.
#[derive(Default)]
struct PendingCr {
    headcode: Option<[u8; 4]>,
    train_cat: Option<[u8; 2]>,
    rsid: Option<Rsid>,
}

/// Decodes a full `.MCA` or update `.CFA` file into a typed `kernel::CifFile`.
///
/// `tiploc_crs` provides the baseline TIPLOC -> CRS lookup (`.MSN` + `stations.xml`);
/// `TI`/`TA`/`TD` records inside the file update the working map as parsing proceeds.
pub fn decode_cif(
    data: &[u8],
    tiploc_crs: &BTreeMap<String, Option<String>>,
) -> Result<CifFile> {
    let mut header = CifHeader {
        extract_type: CifExtractType::Full,
        current_file_ref: String::new(),
        last_file_ref: None,
        file_seq: None,
    };
    let mut saw_header = false;
    let mut records = Vec::new();
    let mut tip_map = tiploc_crs.clone();

    let mut pending_bs: Option<(CifTx, ScheduleRecord)> = None;
    let mut pending_cr: Option<PendingCr> = None;

    for raw_line in data.split(|&b| b == b'\n') {
        let line = raw_line.strip_suffix(b"\r").unwrap_or(raw_line);
        if line.len() < 2 {
            continue;
        }
        let rec_type = &line[0..2];
        match rec_type {
            b"HD" => {
                let current_ref = field(line, 30, 37).trim().to_string();
                let last_ref = opt_trimmed(field(line, 37, 44));
                let extract = match line.get(46).copied().unwrap_or(b'F') {
                    b'U' => CifExtractType::Update,
                    _ => CifExtractType::Full,
                };
                // Numeric suffix of current_file_ref (e.g. "DF12345" or "123")
                let file_seq = extract_trailing_seq(&current_ref);
                header = CifHeader {
                    extract_type: extract,
                    current_file_ref: current_ref,
                    last_file_ref: last_ref,
                    file_seq,
                };
                saw_header = true;
            }
            b"TI" => {
                let tiploc_str = field(line, 2, 9).trim().to_ascii_uppercase();
                let tiploc = Tiploc::from_bytes_padded(tiploc_str.as_bytes());
                let crs = parse_crs(field(line, 53, 56));
                tip_map.insert(tiploc_str, crs.map(|c| String::from_utf8_lossy(&c.0).to_string()));
                records.push(CifRecord::Ti {
                    tiploc,
                    crs: crs.map(|c| c.0),
                });
            }
            b"TA" => {
                let old_str = field(line, 2, 9).trim().to_ascii_uppercase();
                let old_tiploc = Tiploc::from_bytes_padded(old_str.as_bytes());
                let new_str = field(line, 72, 79).trim().to_ascii_uppercase();
                let new_tiploc = (!new_str.is_empty())
                    .then(|| Tiploc::from_bytes_padded(new_str.as_bytes()));
                let crs = parse_crs(field(line, 53, 56));
                if !new_str.is_empty() {
                    tip_map.remove(&old_str);
                    tip_map.insert(
                        new_str,
                        crs.map(|c| String::from_utf8_lossy(&c.0).to_string()),
                    );
                } else {
                    tip_map.insert(
                        old_str,
                        crs.map(|c| String::from_utf8_lossy(&c.0).to_string()),
                    );
                }
                records.push(CifRecord::Ta {
                    old_tiploc,
                    new_tiploc,
                    crs: crs.map(|c| c.0),
                });
            }
            b"TD" => {
                let tiploc_str = field(line, 2, 9).trim().to_ascii_uppercase();
                let tiploc = Tiploc::from_bytes_padded(tiploc_str.as_bytes());
                tip_map.remove(&tiploc_str);
                records.push(CifRecord::Td { tiploc });
            }
            b"AA" => {
                if let Some((tx, rec)) = parse_aa(line) {
                    // D-06: route passenger JJ/VV associations cleanly through CifRecord::Aa.
                    if matches!(rec.category, AssocCategory::Jj | AssocCategory::Vv)
                        && rec.assoc_type == AssocType::Passenger
                    {
                        records.push(CifRecord::Aa { tx, record: rec });
                    }
                }
            }
            b"BS" => {
                flush_pending(&mut pending_bs, &mut records);
                pending_cr = None;
                if let Some((tx, rec)) = parse_bs(line) {
                    if tx == CifTx::Delete {
                        records.push(CifRecord::Bs { tx, record: rec });
                    } else {
                        pending_bs = Some((tx, rec));
                    }
                }
            }
            b"BX" => {
                if let Some((_, ref mut rec)) = pending_bs {
                    let toc_s = field(line, 11, 13);
                    if let Some(toc) = parse_bytes2(toc_s) {
                        rec.toc = toc;
                    }
                    let rsid_s = field(line, 14, 22).trim();
                    if !rsid_s.is_empty() {
                        rec.rsid = Some(Rsid(rsid_s.to_string()));
                    }
                }
            }
            b"LO" => {
                if let Some((_, ref mut rec)) = pending_bs {
                    let stop = parse_lo(line, rec.stops.len() as u16 + 1, &tip_map, rec.is_passenger);
                    rec.origin_crs = stop.crs;
                    rec.origin_std = stop.public_dep;
                    rec.stops.push(stop);
                }
            }
            b"CR" => {
                pending_cr = Some(PendingCr {
                    headcode: parse_bytes4(field(line, 11, 15).trim()),
                    train_cat: parse_bytes2(field(line, 9, 11).trim()),
                    rsid: opt_trimmed(field(line, 40, 48)).map(Rsid),
                });
            }
            b"LI" => {
                if let Some((_, ref mut rec)) = pending_bs {
                    let mut stop =
                        parse_li(line, rec.stops.len() as u16 + 1, &tip_map, rec.is_passenger);
                    if let Some(cr) = pending_cr.take() {
                        stop.cr_headcode = cr.headcode;
                        stop.cr_train_cat = cr.train_cat;
                        stop.cr_rsid = cr.rsid;
                    }
                    rec.stops.push(stop);
                }
            }
            b"LT" => {
                if let Some((_, ref mut rec)) = pending_bs {
                    let mut stop =
                        parse_lt(line, rec.stops.len() as u16 + 1, &tip_map, rec.is_passenger);
                    if let Some(cr) = pending_cr.take() {
                        stop.cr_headcode = cr.headcode;
                        stop.cr_train_cat = cr.train_cat;
                        stop.cr_rsid = cr.rsid;
                    }
                    rec.dest_crs = stop.crs;
                    rec.stops.push(stop);
                }
                flush_pending(&mut pending_bs, &mut records);
            }
            b"TN" => records.push(CifRecord::Tn),
            b"LN" => records.push(CifRecord::Ln),
            b"ZZ" => {
                flush_pending(&mut pending_bs, &mut records);
                break;
            }
            other => {
                flush_pending(&mut pending_bs, &mut records);
                records.push(CifRecord::Unknown(
                    String::from_utf8_lossy(other).to_string(),
                ));
            }
        }
    }

    flush_pending(&mut pending_bs, &mut records);
    if !saw_header {
        bail!("CIF file missing HD header record");
    }

    Ok(CifFile {
        header,
        records,
        service_day_horizon: None,
    })
}

fn flush_pending(pending: &mut Option<(CifTx, ScheduleRecord)>, out: &mut Vec<CifRecord>) {
    if let Some((tx, rec)) = pending.take() {
        out.push(CifRecord::Bs { tx, record: rec });
    }
}

fn parse_tx(ch: u8) -> Option<CifTx> {
    match ch {
        b'N' => Some(CifTx::New),
        b'R' => Some(CifTx::Revise),
        b'D' => Some(CifTx::Delete),
        _ => None,
    }
}

fn parse_aa(line: &[u8]) -> Option<(CifTx, AssocRecord)> {
    let tx = parse_tx(*line.get(2)?)?;
    let base_uid = parse_uid(field(line, 3, 9))?;
    let assoc_uid = parse_uid(field(line, 9, 15))?;
    let date_runs_from = parse_date(field(line, 15, 21))?;
    let date_runs_to = parse_date(field(line, 21, 27)).unwrap_or(date_runs_from);
    let days_run = parse_days_run(field(line, 27, 34));
    let category = parse_assoc_category(field(line, 34, 36))?;
    let date_ind = parse_assoc_date_ind(field(line, 36, 37));
    let tiploc_s = field(line, 37, 44).trim().to_ascii_uppercase();
    let tiploc = Tiploc::from_bytes_padded(tiploc_s.as_bytes());
    let base_suffix = line.get(44).copied().map(char::from).unwrap_or(' ');
    let assoc_suffix = line.get(45).copied().map(char::from).unwrap_or(' ');
    let assoc_type = parse_assoc_type(field(line, 47, 48));
    let stp_indicator = parse_stp(field(line, 79, 80));

    Some((
        tx,
        AssocRecord {
            base_uid,
            assoc_uid,
            date_runs_from,
            date_runs_to,
            days_run,
            category,
            date_ind,
            tiploc,
            base_suffix,
            assoc_suffix,
            assoc_type,
            stp_indicator,
        },
    ))
}

fn parse_bs(line: &[u8]) -> Option<(CifTx, ScheduleRecord)> {
    let tx = parse_tx(*line.get(2)?)?;
    let train_uid = parse_uid(field(line, 3, 9))?;
    let date_runs_from = parse_date(field(line, 9, 15))?;
    let date_runs_to = parse_date(field(line, 15, 21)).unwrap_or(date_runs_from);
    let days_run = parse_days_run(field(line, 21, 28));
    let bank_holiday_running = parse_bh(field(line, 28, 29));
    let train_status = parse_train_status(field(line, 29, 30));
    let train_cat = parse_bytes2(field(line, 30, 32).trim());
    let headcode = parse_bytes4(field(line, 32, 36).trim());
    let stp_indicator = parse_stp(field(line, 79, 80));
    let is_passenger = matches!(train_status, TrainStatus::P | TrainStatus::StpP);

    let service_guid = ServiceGuid::from_cif(train_uid, date_runs_from, stp_indicator);
    Some((
        tx,
        ScheduleRecord {
            service_guid,
            train_uid,
            date_runs_from,
            date_runs_to,
            days_run,
            bank_holiday_running,
            train_status,
            train_cat,
            headcode,
            rsid: None,
            toc: [b' ', b' '],
            stp_indicator,
            origin_crs: None,
            dest_crs: None,
            origin_std: None,
            is_passenger,
            stops: Vec::new(),
        },
    ))
}

fn parse_lo(
    line: &[u8],
    seq: u16,
    tip_map: &BTreeMap<String, Option<String>>,
    is_passenger: bool,
) -> ScheduleStop {
    let (tiploc_s, tiploc, loc_suffix) = parse_location_id(line);
    let wtt_dep = parse_wtt_time(field(line, 10, 15));
    let public_dep = parse_public_hhmm(field(line, 15, 19), wtt_dep);
    let planned_platform = opt_trimmed(field(line, 19, 22)).map(Platform);
    let activity_raw = parse_activity(field(line, 29, 41));
    let crs = lookup_crs(tip_map, &tiploc_s);
    let call_kind = if is_passenger {
        CallKind::Origin
    } else {
        CallKind::NonPassenger
    };
    ScheduleStop {
        seq,
        stop_key: StopKey::from_parts(tiploc, loc_suffix, None, wtt_dep, None),
        tiploc,
        loc_suffix,
        crs,
        public_arr: None,
        public_dep,
        wtt_arr: None,
        wtt_dep,
        wtt_pass: None,
        planned_platform,
        activity_raw,
        call_kind,
        cr_headcode: None,
        cr_train_cat: None,
        cr_rsid: None,
    }
}

fn parse_li(
    line: &[u8],
    seq: u16,
    tip_map: &BTreeMap<String, Option<String>>,
    is_passenger: bool,
) -> ScheduleStop {
    let (tiploc_s, tiploc, loc_suffix) = parse_location_id(line);
    let wtt_arr = parse_wtt_time(field(line, 10, 15));
    let wtt_dep = parse_wtt_time(field(line, 15, 20));
    let wtt_pass = parse_wtt_time(field(line, 20, 25));
    let public_arr = parse_public_hhmm(field(line, 25, 29), wtt_arr);
    let public_dep = parse_public_hhmm(field(line, 29, 33), wtt_dep);
    let planned_platform = opt_trimmed(field(line, 33, 36)).map(Platform);
    let activity_raw = parse_activity(field(line, 42, 54));
    let crs = lookup_crs(tip_map, &tiploc_s);
    let call_kind = classify_activity(activity_raw, is_passenger, wtt_pass.is_some());
    ScheduleStop {
        seq,
        stop_key: StopKey::from_parts(tiploc, loc_suffix, wtt_arr, wtt_dep, wtt_pass),
        tiploc,
        loc_suffix,
        crs,
        public_arr,
        public_dep,
        wtt_arr,
        wtt_dep,
        wtt_pass,
        planned_platform,
        activity_raw,
        call_kind,
        cr_headcode: None,
        cr_train_cat: None,
        cr_rsid: None,
    }
}

fn parse_lt(
    line: &[u8],
    seq: u16,
    tip_map: &BTreeMap<String, Option<String>>,
    is_passenger: bool,
) -> ScheduleStop {
    let (tiploc_s, tiploc, loc_suffix) = parse_location_id(line);
    let wtt_arr = parse_wtt_time(field(line, 10, 15));
    let public_arr = parse_public_hhmm(field(line, 15, 19), wtt_arr);
    let planned_platform = opt_trimmed(field(line, 19, 22)).map(Platform);
    let activity_raw = parse_activity(field(line, 25, 37));
    let crs = lookup_crs(tip_map, &tiploc_s);
    let call_kind = if is_passenger {
        CallKind::Destination
    } else {
        CallKind::NonPassenger
    };
    ScheduleStop {
        seq,
        stop_key: StopKey::from_parts(tiploc, loc_suffix, wtt_arr, None, None),
        tiploc,
        loc_suffix,
        crs,
        public_arr,
        public_dep: None,
        wtt_arr,
        wtt_dep: None,
        wtt_pass: None,
        planned_platform,
        activity_raw,
        call_kind,
        cr_headcode: None,
        cr_train_cat: None,
        cr_rsid: None,
    }
}

/// Maps 6×2-byte CIF `Activity` field to `CallKind` (`02-spec-cif-mca-cfa.md` §4.2).
pub fn classify_activity(activity_raw: [u8; 12], is_passenger: bool, is_pass: bool) -> CallKind {
    if !is_passenger || is_pass {
        return CallKind::NonPassenger;
    }
    let mut saw_t = false;
    let mut saw_d = false;
    let mut saw_u = false;
    let mut saw_r = false;
    for pair in activity_raw.chunks_exact(2) {
        match pair {
            b"T " | b"TB" | b"TF" => saw_t = true,
            b"D " => saw_d = true,
            b"U " => saw_u = true,
            b"R " => saw_r = true,
            _ => {}
        }
    }
    if saw_r {
        CallKind::Request
    } else if saw_d && !saw_t && !saw_u {
        CallKind::SetDownOnly
    } else if saw_u && !saw_t && !saw_d {
        CallKind::PickUpOnly
    } else if saw_t || saw_d || saw_u {
        CallKind::Call
    } else {
        CallKind::NonPassenger
    }
}

fn parse_location_id(line: &[u8]) -> (String, Tiploc, char) {
    let raw = field(line, 2, 10);
    let tiploc_s = raw[..raw.len().min(7)].trim().to_ascii_uppercase();
    let suffix = raw.chars().nth(7).unwrap_or(' ');
    let suffix = if suffix == '2' { '2' } else { ' ' };
    (tiploc_s.clone(), Tiploc::from_bytes_padded(tiploc_s.as_bytes()), suffix)
}

fn parse_public_hhmm(raw: &str, wtt_fallback: Option<WttTime>) -> Option<PublicHhmm> {
    let t = raw.trim();
    if t == "0000" {
        return None;
    }
    if let Some(p) = parse_hhmm(t) {
        return Some(p);
    }
    wtt_fallback.map(|w| PublicHhmm(((w.0 / 3600) * 100 + ((w.0 % 3600) / 60)) as u16))
}

fn lookup_crs(tip_map: &BTreeMap<String, Option<String>>, tiploc: &str) -> Option<Crs> {
    tip_map
        .get(tiploc)
        .and_then(|v| v.as_deref())
        .and_then(parse_crs)
}

fn extract_trailing_seq(file_ref: &str) -> Option<u16> {
    let digits: String = file_ref
        .chars()
        .rev()
        .take_while(|c| c.is_ascii_digit())
        .collect::<String>()
        .chars()
        .rev()
        .collect();
    if digits.is_empty() {
        None
    } else {
        digits.parse::<u16>().ok().map(|v| v % 1000)
    }
}

fn field(line: &[u8], start: usize, end: usize) -> &str {
    if start >= line.len() {
        return "";
    }
    let end = end.min(line.len());
    std::str::from_utf8(&line[start..end]).unwrap_or("")
}

fn opt_trimmed(s: &str) -> Option<String> {
    let t = s.trim();
    (!t.is_empty()).then(|| t.to_string())
}

#[cfg(test)]
mod tests {
    use super::*;
    use kernel::{DateYyMmDd, StpIndicator};

    fn line80(prefix: &str) -> Vec<u8> {
        let mut b = vec![b' '; 80];
        let pb = prefix.as_bytes();
        b[..pb.len()].copy_from_slice(pb);
        b
    }

    #[test]
    fn decodes_minimal_mca_with_bs_bx_lo_cr_li_lt_and_aa() {
        let mut lines = Vec::new();
        let mut hd = line80("HD");
        hd[30..37].copy_from_slice(b"DF00042");
        hd[46] = b'F';
        lines.push(hd);

        let mut ti = line80("TI");
        ti[2..8].copy_from_slice(b"EUSTON");
        ti[53..56].copy_from_slice(b"EUS");
        lines.push(ti);

        let mut aa = line80("AAN");
        aa[3..9].copy_from_slice(b"A12345");
        aa[9..15].copy_from_slice(b"B67890");
        aa[15..21].copy_from_slice(b"270101");
        aa[21..27].copy_from_slice(b"270131");
        aa[27..34].copy_from_slice(b"1111100");
        aa[34..36].copy_from_slice(b"JJ");
        aa[36] = b'S';
        aa[37..43].copy_from_slice(b"EUSTON");
        aa[47] = b'P';
        aa[79] = b'P';
        lines.push(aa);

        let mut bs = line80("BSN");
        bs[3..9].copy_from_slice(b"A12345");
        bs[9..15].copy_from_slice(b"270101");
        bs[15..21].copy_from_slice(b"270131");
        bs[21..28].copy_from_slice(b"1111100");
        bs[29] = b'P';
        bs[30..32].copy_from_slice(b"XX");
        bs[32..36].copy_from_slice(b"1A01");
        bs[79] = b'P';
        lines.push(bs);

        let mut bx = line80("BX");
        bx[11..13].copy_from_slice(b"LM");
        bx[14..22].copy_from_slice(b"LN123400");
        lines.push(bx);

        let mut lo = line80("LO");
        lo[2..8].copy_from_slice(b"EUSTON");
        lo[10..15].copy_from_slice(b"0800 ");
        lo[15..19].copy_from_slice(b"0800");
        lo[19..22].copy_from_slice(b"12 ");
        lines.push(lo);

        let mut cr = line80("CR");
        cr[9..11].copy_from_slice(b"OO");
        cr[11..15].copy_from_slice(b"2B02");
        lines.push(cr);

        let mut li = line80("LI");
        li[2..9].copy_from_slice(b"MILTKYC");
        li[10..15].copy_from_slice(b"0830 ");
        li[15..20].copy_from_slice(b"0831 ");
        li[25..29].copy_from_slice(b"0830");
        li[29..33].copy_from_slice(b"0831");
        li[33..36].copy_from_slice(b"3  ");
        li[42..44].copy_from_slice(b"T ");
        lines.push(li);

        let mut lt = line80("LT");
        lt[2..8].copy_from_slice(b"BHAMNS");
        lt[10..15].copy_from_slice(b"0915 ");
        lt[15..19].copy_from_slice(b"0915");
        lt[19..22].copy_from_slice(b"7A ");
        lines.push(lt);

        lines.push(line80("ZZ"));

        let mut bytes = Vec::new();
        for l in lines {
            bytes.extend_from_slice(&l);
            bytes.push(b'\n');
        }

        let mut tip = BTreeMap::new();
        tip.insert("MILTKYC".to_string(), Some("MKC".to_string()));
        tip.insert("BHAMNS".to_string(), Some("BHM".to_string()));

        let cif = decode_cif(&bytes, &tip).unwrap();
        assert_eq!(cif.header.extract_type, CifExtractType::Full);
        assert_eq!(cif.header.file_seq, Some(42));
        assert_eq!(cif.records.len(), 3); // TI, AA, BS

        let CifRecord::Bs { tx, record } = &cif.records[2] else {
            panic!("expected BS record");
        };
        assert_eq!(*tx, CifTx::New);
        assert_eq!(record.date_runs_from, DateYyMmDd(270101));
        assert_eq!(record.stp_indicator, StpIndicator::P);
        assert_eq!(&record.toc, b"LM");
        assert_eq!(record.headcode, Some(*b"1A01"));
        assert_eq!(record.rsid, Some(Rsid("LN123400".to_string())));
        assert_eq!(record.stops.len(), 3);
        assert_eq!(record.stops[0].planned_platform, Some(Platform("12".to_string())));
        assert_eq!(record.stops[1].call_kind, CallKind::Call);
        assert_eq!(record.stops[1].cr_headcode, Some(*b"2B02"));
        assert_eq!(record.stops[2].crs, Some(Crs(*b"BHM")));
        assert_eq!(record.dest_crs, Some(Crs(*b"BHM")));
    }
}
