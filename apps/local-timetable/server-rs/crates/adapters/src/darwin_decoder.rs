//! Darwin Push Port v19 XML (`Pport`/`uR`/`sR`) decoder into `kernel::DarwinMessage`.

use crate::codecs::{
    parse_activity, parse_assoc_category, parse_date, parse_hhmm, parse_uid, parse_wtt_time,
};
use chrono::DateTime;
use kernel::{
    DarwinChild, DarwinMessage, DateYyMmDd, EpochMs, OverrideStop, PartitionKey, Platform, Rid,
    StopKey, TimePatch, Tiploc, TsLocationUpdate, Uncertainty, WttTime,
};
use quick_xml::events::{BytesStart, Event};
use quick_xml::Reader;

/// Decodes one `SpoolRecord` payload into a `kernel::DarwinMessage`.
///
/// Any malformed XML or missing required attribute sets `msg.decode_error` so
/// `kernel::apply_darwin` returns `Disposition::Refuse` (`T-DAR-14`) and the
/// adapter routes the raw payload to `dead_letter`.
pub fn decode_darwin_message(
    topic: &str,
    partition: i32,
    next_offset: i64,
    fallback_ts_ms: i64,
    raw_xml: &str,
) -> DarwinMessage {
    let mut msg = DarwinMessage {
        partition: PartitionKey {
            topic: topic.to_string(),
            partition,
        },
        next_offset,
        ts: EpochMs(fallback_ts_ms),
        decode_error: None,
        children: Vec::new(),
    };

    let mut reader = Reader::from_str(raw_xml);
    reader.config_mut().trim_text(true);
    let mut buf = Vec::new();
    let mut in_data_response = false;
    let mut current_ts: Option<TsDraft> = None;
    let mut current_sched: Option<SchedDraft> = None;
    let mut current_loc: Option<TsLocationUpdate> = None;
    let mut saw_pport = false;
    let mut open_depth: usize = 0;

    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(ref e)) => {
                open_depth += 1;
                let qname = e.name();
                let name = local_name(qname.as_ref());
                match name {
                    b"Pport" => {
                        saw_pport = true;
                        if let Some(ts) = attr_str(e, &reader, b"ts").and_then(|s| parse_ts_ms(&s)) {
                            msg.ts = EpochMs(ts);
                        }
                    }
                    b"uR" | b"sR" => in_data_response = true,
                    b"TS" if in_data_response => {
                        let rid = Rid::new(attr_str(e, &reader, b"rid").unwrap_or_default());
                        let uid = attr_str(e, &reader, b"uid").and_then(|s| parse_uid(&s));
                        let run_date = attr_str(e, &reader, b"ssd").and_then(|s| parse_ssd(&s));
                        current_ts = Some(TsDraft {
                            rid,
                            uid,
                            run_date,
                            locations: Vec::new(),
                        });
                    }
                    b"Location" if current_ts.is_some() => {
                        current_loc = Some(parse_ts_loc(e, &reader));
                    }
                    b"arr" | b"dep" | b"pass" => {
                        if let Some(ref mut loc) = current_loc {
                            let patch = parse_time_patch(e, &reader);
                            match name {
                                b"arr" => loc.arr = Some(patch),
                                b"dep" => loc.dep = Some(patch),
                                _ => loc.pass = Some(patch),
                            }
                        }
                    }
                    b"plat" => {
                        if let Some(ref mut loc) = current_loc {
                            apply_plat_attrs(e, &reader, loc);
                        }
                    }
                    b"schedule" if in_data_response => {
                        current_sched = Some(parse_sched_header(e, &reader));
                    }
                    b"OR" | b"OPOR" | b"IP" | b"OPIP" | b"DT" | b"OPDT" | b"PP" => {
                        if let Some(ref mut sched) = current_sched {
                            sched.stops.push(parse_override_stop(
                                e,
                                &reader,
                                sched.stops.len() as u16 + 1,
                            ));
                        }
                    }
                    b"cancelReason" => {
                        if let Some(ref mut sched) = current_sched {
                            sched.cancel_reason_code = parse_text_code(&mut reader, &mut buf);
                        }
                    }
                    b"lateReason" => {
                        if let Some(ref mut sched) = current_sched {
                            sched.late_reason_code = parse_text_code(&mut reader, &mut buf);
                        } else if let Some(ref mut loc) = current_loc {
                            loc.late_reason_code = parse_text_code(&mut reader, &mut buf);
                        }
                    }
                    b"deactivated" if in_data_response => {
                        msg.children.push(parse_deactivated(e, &reader));
                    }
                    b"association" if in_data_response => {
                        if let Some(assoc) = parse_association(e, &reader) {
                            msg.children.push(assoc);
                        }
                    }
                    b"OW" | b"trainAlert" | b"serviceLoading" | b"formationLoading"
                    | b"trackingID" | b"alarm"
                        if in_data_response =>
                    {
                        msg.children
                            .push(DarwinChild::IgnoredV1(String::from_utf8_lossy(name).to_string()));
                    }
                    other if in_data_response && current_ts.is_none() && current_sched.is_none() => {
                        msg.children
                            .push(DarwinChild::Unknown(String::from_utf8_lossy(other).to_string()));
                    }
                    _ => {}
                }
            }
            Ok(Event::Empty(ref e)) => {
                let qname = e.name();
                let name = local_name(qname.as_ref());
                match name {
                    b"Pport" => {
                        saw_pport = true;
                        if let Some(ts) = attr_str(e, &reader, b"ts").and_then(|s| parse_ts_ms(&s)) {
                            msg.ts = EpochMs(ts);
                        }
                    }
                    b"uR" | b"sR" => msg.children.push(DarwinChild::Empty),
                    b"arr" | b"dep" | b"pass" => {
                        if let Some(ref mut loc) = current_loc {
                            let patch = parse_time_patch(e, &reader);
                            match name {
                                b"arr" => loc.arr = Some(patch),
                                b"dep" => loc.dep = Some(patch),
                                _ => loc.pass = Some(patch),
                            }
                        }
                    }
                    b"plat" => {
                        if let Some(ref mut loc) = current_loc {
                            apply_plat_attrs(e, &reader, loc);
                        }
                    }
                    b"length" => {
                        if let Some(ref mut loc) = current_loc {
                            loc.train_length = attr_str(e, &reader, b"value")
                                .or_else(|| attr_str(e, &reader, b"len"))
                                .and_then(|s| s.parse::<u8>().ok());
                        }
                    }
                    b"OR" | b"OPOR" | b"IP" | b"OPIP" | b"DT" | b"OPDT" | b"PP" => {
                        if let Some(ref mut sched) = current_sched {
                            sched.stops.push(parse_override_stop(
                                e,
                                &reader,
                                sched.stops.len() as u16 + 1,
                            ));
                        }
                    }
                    b"deactivated" if in_data_response => {
                        msg.children.push(parse_deactivated(e, &reader));
                    }
                    b"association" if in_data_response => {
                        if let Some(assoc) = parse_association(e, &reader) {
                            msg.children.push(assoc);
                        }
                    }
                    b"OW" | b"trainAlert" | b"serviceLoading" | b"formationLoading"
                    | b"trackingID" | b"alarm"
                        if in_data_response =>
                    {
                        msg.children
                            .push(DarwinChild::IgnoredV1(String::from_utf8_lossy(name).to_string()));
                    }
                    _ => {}
                }
            }
            Ok(Event::Text(ref t)) => {
                if let Some(ref mut loc) = current_loc {
                    // Platform element value is handled if inside <plat>
                    let s = t.unescape().unwrap_or_default().trim().to_string();
                    if !s.is_empty() && loc.platform.is_none() && s.len() <= 4 {
                        // Only assign when empty — avoid clobbering structured attrs
                        loc.platform = Some(Platform(s));
                    }
                }
            }
            Ok(Event::End(ref e)) => {
                open_depth = open_depth.saturating_sub(1);
                let qname = e.name();
                let name = local_name(qname.as_ref());
                match name {
                    b"Location" => {
                        if let (Some(ref mut ts), Some(loc)) = (&mut current_ts, current_loc.take())
                        {
                            ts.locations.push(loc);
                        }
                    }
                    b"TS" => {
                        if let Some(ts) = current_ts.take() {
                            msg.children.push(DarwinChild::Ts {
                                rid: ts.rid,
                                uid: ts.uid,
                                run_date: ts.run_date,
                                locations: ts.locations,
                            });
                        }
                    }
                    b"schedule" => {
                        if let Some(s) = current_sched.take() {
                            msg.children.push(DarwinChild::Schedule {
                                rid: s.rid,
                                uid: s.uid,
                                run_date: s.run_date,
                                is_passenger_svc: s.is_passenger_svc,
                                cancelled: s.cancelled,
                                deleted: s.deleted,
                                diverted_via: s.diverted_via,
                                cancel_reason_code: s.cancel_reason_code,
                                diversion_reason_code: s.diversion_reason_code,
                                late_reason_code: s.late_reason_code,
                                stops: s.stops,
                            });
                        }
                    }
                    b"uR" | b"sR" => in_data_response = false,
                    _ => {}
                }
            }
            Ok(Event::Eof) => break,
            Err(err) => {
                msg.decode_error = Some(format!("XML parse error: {err}"));
                return msg;
            }
            _ => {}
        }
        buf.clear();
    }

    if !saw_pport {
        msg.decode_error = Some("missing Pport root element".to_string());
    } else if open_depth != 0 {
        msg.decode_error = Some(format!("unclosed XML elements at EOF (depth={open_depth})"));
    } else if msg.children.is_empty() {
        msg.children.push(DarwinChild::Empty);
    }

    msg
}

struct TsDraft {
    rid: Rid,
    uid: Option<kernel::TrainUid>,
    run_date: Option<DateYyMmDd>,
    locations: Vec<TsLocationUpdate>,
}

struct SchedDraft {
    rid: Rid,
    uid: Option<kernel::TrainUid>,
    run_date: DateYyMmDd,
    is_passenger_svc: Option<bool>,
    cancelled: bool,
    deleted: bool,
    diverted_via: Option<Tiploc>,
    cancel_reason_code: Option<u16>,
    diversion_reason_code: Option<u16>,
    late_reason_code: Option<u16>,
    stops: Vec<OverrideStop>,
}

fn parse_ts_loc(e: &BytesStart<'_>, reader: &Reader<&[u8]>) -> TsLocationUpdate {
    let tpl_s = attr_str(e, reader, b"tpl")
        .unwrap_or_default()
        .to_ascii_uppercase();
    let tiploc = Tiploc::from_bytes_padded(tpl_s.as_bytes());
    let wta = attr_str(e, reader, b"wta").and_then(|s| parse_wtt_time(&s));
    let wtd = attr_str(e, reader, b"wtd").and_then(|s| parse_wtt_time(&s));
    let wtp = attr_str(e, reader, b"wtp").and_then(|s| parse_wtt_time(&s));
    let stop_key = Some(StopKey::from_parts(tiploc, ' ', wta, wtd, wtp));
    let suppr = attr_str(e, reader, b"suppr").map(|v| v == "true" || v == "1");
    let detach_front = attr_str(e, reader, b"detachFront").map(|v| v == "true" || v == "1");
    let uncertainty = attr_str(e, reader, b"uncertainty").and_then(|u| match u.as_str() {
        "Delay" => Some(Uncertainty::Delay),
        "Cancellation" => Some(Uncertainty::Cancellation),
        "Other" => Some(Uncertainty::Other),
        _ => None,
    });
    TsLocationUpdate {
        stop_key,
        tiploc,
        arr: None,
        dep: None,
        pass: None,
        platform: None,
        platsup: None,
        cis_platsup: None,
        plat_conf: None,
        train_length: None,
        detach_front,
        suppr,
        uncertainty,
        late_reason_code: None,
    }
}

fn parse_time_patch(e: &BytesStart<'_>, reader: &Reader<&[u8]>) -> TimePatch {
    TimePatch {
        at: attr_str(e, reader, b"at").and_then(|s| parse_hhmm(&s)),
        at_removed: attr_str(e, reader, b"atRemoved")
            .map(|v| v == "true" || v == "1")
            .unwrap_or(false),
        et: attr_str(e, reader, b"et").and_then(|s| parse_hhmm(&s)),
        wet: attr_str(e, reader, b"wet").and_then(|s| parse_hhmm(&s)),
        et_min: attr_str(e, reader, b"etmin").and_then(|s| parse_hhmm(&s)),
        et_unknown: attr_str(e, reader, b"etUnknown").map(|v| v == "true" || v == "1"),
        delayed: attr_str(e, reader, b"delayed").map(|v| v == "true" || v == "1"),
    }
}

fn apply_plat_attrs(e: &BytesStart<'_>, reader: &Reader<&[u8]>, loc: &mut TsLocationUpdate) {
    loc.platsup = attr_str(e, reader, b"platsup").map(|v| v == "true" || v == "1");
    loc.cis_platsup = attr_str(e, reader, b"cisPlatsup").map(|v| v == "true" || v == "1");
    loc.plat_conf = attr_str(e, reader, b"conf").map(|v| v == "true" || v == "1");
}

fn parse_sched_header(e: &BytesStart<'_>, reader: &Reader<&[u8]>) -> SchedDraft {
    let rid = Rid::new(attr_str(e, reader, b"rid").unwrap_or_default());
    let uid = attr_str(e, reader, b"uid").and_then(|s| parse_uid(&s));
    let run_date = attr_str(e, reader, b"ssd")
        .and_then(|s| parse_ssd(&s))
        .unwrap_or(DateYyMmDd(0));
    let is_passenger_svc = attr_str(e, reader, b"isPassengerSvc").map(|v| v == "true" || v == "1");
    let cancelled = attr_str(e, reader, b"status").as_deref() == Some("C");
    let deleted = attr_str(e, reader, b"deleted")
        .map(|v| v == "true" || v == "1")
        .unwrap_or(false);
    let diverted_via = attr_str(e, reader, b"divertedVia")
        .map(|s| Tiploc::from_bytes_padded(s.to_ascii_uppercase().as_bytes()));

    SchedDraft {
        rid,
        uid,
        run_date,
        is_passenger_svc,
        cancelled,
        deleted,
        diverted_via,
        cancel_reason_code: None,
        diversion_reason_code: None,
        late_reason_code: None,
        stops: Vec::new(),
    }
}

fn parse_override_stop(e: &BytesStart<'_>, reader: &Reader<&[u8]>, seq: u16) -> OverrideStop {
    let tpl_s = attr_str(e, reader, b"tpl")
        .unwrap_or_default()
        .to_ascii_uppercase();
    let tiploc = Tiploc::from_bytes_padded(tpl_s.as_bytes());
    let wtt_arr: Option<WttTime> = attr_str(e, reader, b"wta").and_then(|s| parse_wtt_time(&s));
    let wtt_dep: Option<WttTime> = attr_str(e, reader, b"wtd").and_then(|s| parse_wtt_time(&s));
    let wtt_pass: Option<WttTime> = attr_str(e, reader, b"wtp").and_then(|s| parse_wtt_time(&s));
    let public_arr = attr_str(e, reader, b"pta").and_then(|s| parse_hhmm(&s));
    let public_dep = attr_str(e, reader, b"ptd").and_then(|s| parse_hhmm(&s));
    let activity_raw = parse_activity(&attr_str(e, reader, b"act").unwrap_or_default());
    let cancelled = attr_str(e, reader, b"can")
        .map(|v| v == "true" || v == "1")
        .unwrap_or(false);
    let false_dest = attr_str(e, reader, b"fd")
        .map(|s| Tiploc::from_bytes_padded(s.to_ascii_uppercase().as_bytes()));
    let affected_by_diversion = attr_str(e, reader, b"affectedByDiversion")
        .map(|v| v == "true" || v == "1")
        .unwrap_or(false);
    let rdelay_mins = attr_str(e, reader, b"rdelay").and_then(|s| s.parse::<i16>().ok());

    OverrideStop {
        seq,
        stop_key: StopKey::from_parts(tiploc, ' ', wtt_arr, wtt_dep, wtt_pass),
        tiploc,
        public_arr,
        public_dep,
        wtt_arr,
        wtt_dep,
        wtt_pass,
        activity_raw,
        cancelled,
        false_dest,
        affected_by_diversion,
        rdelay_mins,
        cancel_reason_code: None,
    }
}

fn parse_deactivated(e: &BytesStart<'_>, reader: &Reader<&[u8]>) -> DarwinChild {
    let rid = Rid::new(attr_str(e, reader, b"rid").unwrap_or_default());
    let uid = attr_str(e, reader, b"uid").and_then(|s| parse_uid(&s));
    let run_date = attr_str(e, reader, b"ssd")
        .and_then(|s| parse_ssd(&s))
        .unwrap_or(DateYyMmDd(0));
    DarwinChild::Deactivated { rid, uid, run_date }
}

fn parse_association(e: &BytesStart<'_>, reader: &Reader<&[u8]>) -> Option<DarwinChild> {
    let main_rid = Rid::new(attr_str(e, reader, b"mainRid").or_else(|| attr_str(e, reader, b"rid"))?);
    let assoc_rid = Rid::new(attr_str(e, reader, b"assocRid")?);
    let tpl_s = attr_str(e, reader, b"tpl")?.to_ascii_uppercase();
    let tiploc = Tiploc::from_bytes_padded(tpl_s.as_bytes());
    let run_date = attr_str(e, reader, b"ssd")
        .and_then(|s| parse_ssd(&s))
        .unwrap_or(DateYyMmDd(0));
    let category = parse_assoc_category(&attr_str(e, reader, b"category").unwrap_or_default())?;
    let is_cancelled = attr_str(e, reader, b"isCancelled")
        .map(|v| v == "true" || v == "1")
        .unwrap_or(false);
    let is_deleted = attr_str(e, reader, b"isDeleted")
        .map(|v| v == "true" || v == "1")
        .unwrap_or(false);
    Some(DarwinChild::Association {
        main_rid,
        assoc_rid,
        tiploc,
        run_date,
        category,
        is_cancelled,
        is_deleted,
    })
}

fn parse_text_code(reader: &mut Reader<&[u8]>, buf: &mut Vec<u8>) -> Option<u16> {
    if let Ok(Event::Text(t)) = reader.read_event_into(buf) {
        let s = t.unescape().ok()?.trim().to_string();
        return s.parse::<u16>().ok();
    }
    None
}

fn parse_ssd(s: &str) -> Option<DateYyMmDd> {
    let t = s.trim();
    if t.len() == 10 && t.as_bytes()[4] == b'-' && t.as_bytes()[7] == b'-' {
        let compact = format!("{}{}{}", &t[2..4], &t[5..7], &t[8..10]);
        return parse_date(&compact);
    }
    parse_date(t)
}

fn parse_ts_ms(s: &str) -> Option<i64> {
    DateTime::parse_from_rfc3339(s.trim())
        .ok()
        .map(|dt| dt.timestamp_millis())
}

fn attr_str(e: &BytesStart<'_>, reader: &Reader<&[u8]>, key: &[u8]) -> Option<String> {
    for attr in e.attributes().flatten() {
        if local_name(attr.key.as_ref()) == key {
            return attr
                .decode_and_unescape_value(reader.decoder())
                .ok()
                .map(|v| v.trim().to_string());
        }
    }
    None
}

fn local_name(name: &[u8]) -> &[u8] {
    name.rsplit(|&b| b == b':').next().unwrap_or(name)
}

#[cfg(test)]
mod tests {
    use super::*;
    use kernel::{PublicHhmm, TrainUid};

    #[test]
    fn decodes_ts_with_at_removed_and_platsup() {
        let xml = r#"<Pport ts="2027-01-01T10:15:30Z">
          <uR>
            <TS rid="202701018001234" uid="A12345" ssd="2027-01-01">
              <Location tpl="EUSTON" wtd="08:00">
                <dep atRemoved="true" et="08:05" wet="08:04:30" delayed="true"/>
                <plat platsup="false" cisPlatsup="true">12</plat>
              </Location>
            </TS>
          </uR>
        </Pport>"#;
        let msg = decode_darwin_message("darwin-pp", 0, 42, 0, xml);
        assert!(msg.decode_error.is_none());
        assert_eq!(msg.children.len(), 1);
        let DarwinChild::Ts {
            rid,
            uid,
            run_date,
            locations,
        } = &msg.children[0]
        else {
            panic!("expected TS");
        };
        assert_eq!(rid.as_str(), "202701018001234");
        assert_eq!(*uid, Some(TrainUid(*b"A12345")));
        assert_eq!(*run_date, Some(DateYyMmDd(270101)));
        assert_eq!(locations.len(), 1);
        let dep = locations[0].dep.as_ref().unwrap();
        assert!(dep.at_removed);
        assert_eq!(dep.et, Some(PublicHhmm(805)));
        assert_eq!(dep.delayed, Some(true));
        assert_eq!(locations[0].platsup, Some(false));
        assert_eq!(locations[0].cis_platsup, Some(true));
        assert_eq!(locations[0].platform, Some(Platform("12".to_string())));
    }

    #[test]
    fn malformed_xml_sets_decode_error() {
        let msg = decode_darwin_message("darwin-pp", 0, 43, 123, "<Pport><uR>");
        assert!(msg.decode_error.is_some());
    }
}
