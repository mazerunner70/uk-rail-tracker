//! Reference-data loaders: `.MSN` (primary), `stations.xml` (fallback), and
//! committed static UK `bank-holidays.json` calendar (`X`/`E`/`G` rules).

use anyhow::{Context, Result};
use chrono::Utc;
use kernel::{BankHolidayCode, DateYyMmDd};
use quick_xml::events::Event;
use quick_xml::Reader;
use rusqlite::{params, Connection};
use serde::Deserialize;
use std::collections::{BTreeMap, BTreeSet};

const BANK_HOLIDAYS_JSON: &str = include_str!("../data/bank-holidays.json");

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TiplocEntry {
    pub tiploc: String,
    pub crs: Option<String>,
    pub station_name: Option<String>,
    pub stanox: Option<String>,
    pub source: &'static str,
}

/// Parses National Rail `.MSN` fixed-width master station names file.
///
/// Record layout (`A` = station detail, 82 bytes):
/// - `0..1`: record type `'A'`
/// - `5..35`: station name (30 chars)
/// - `36..43`: TIPLOC (7 chars)
/// - `49..52`: CRS / 3-alpha code (3 chars)
pub fn parse_msn(input: &str) -> Vec<TiplocEntry> {
    let mut entries = Vec::new();
    for line in input.lines() {
        let bytes = line.as_bytes();
        if bytes.len() < 52 || bytes[0] != b'A' {
            continue;
        }
        let name = slice_trimmed(bytes, 5, 35);
        let tiploc = slice_trimmed(bytes, 36, 43).to_ascii_uppercase();
        if tiploc.is_empty() {
            continue;
        }
        let crs_raw = slice_trimmed(bytes, 49, 52).to_ascii_uppercase();
        let crs = if crs_raw.len() == 3 && crs_raw.bytes().all(|b| b.is_ascii_alphabetic()) {
            Some(crs_raw)
        } else {
            None
        };
        entries.push(TiplocEntry {
            tiploc,
            crs,
            station_name: (!name.is_empty()).then_some(name),
            stanox: None,
            source: "msn",
        });
    }
    entries
}

/// Parses `stations.xml` fallback (`<Station>` / `<Location>` elements with
/// `tpl`/`tiploc`, `crs`, `name`/`locname`, `stanox` attributes).
pub fn parse_stations_xml(xml: &str) -> Result<Vec<TiplocEntry>> {
    let mut reader = Reader::from_str(xml);
    reader.config_mut().trim_text(true);
    let mut buf = Vec::new();
    let mut entries = Vec::new();

    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Empty(ref e)) | Ok(Event::Start(ref e)) => {
                let tag = e.name();
                if matches!(tag.as_ref(), b"Location" | b"Station" | b"station") {
                    let mut tiploc = None;
                    let mut crs = None;
                    let mut station_name = None;
                    let mut stanox = None;
                    for attr in e.attributes().flatten() {
                        let key = attr.key.as_ref();
                        let val = attr
                            .decode_and_unescape_value(reader.decoder())
                            .unwrap_or_default()
                            .trim()
                            .to_string();
                        if val.is_empty() {
                            continue;
                        }
                        match key {
                            b"tpl" | b"tiploc" | b"TIPLOC" => {
                                tiploc = Some(val.to_ascii_uppercase());
                            }
                            b"crs" | b"CRS" => {
                                let up = val.to_ascii_uppercase();
                                if up.len() == 3 && up.bytes().all(|b| b.is_ascii_alphabetic()) {
                                    crs = Some(up);
                                }
                            }
                            b"locname" | b"name" | b"stationName" => {
                                station_name = Some(val);
                            }
                            b"stanox" | b"STANOX" => {
                                stanox = Some(val);
                            }
                            _ => {}
                        }
                    }
                    if let Some(tpl) = tiploc {
                        entries.push(TiplocEntry {
                            tiploc: tpl,
                            crs,
                            station_name,
                            stanox,
                            source: "stations_xml",
                        });
                    }
                }
            }
            Ok(Event::Eof) => break,
            Err(err) => return Err(err).context("failed parsing stations.xml"),
            _ => {}
        }
        buf.clear();
    }

    Ok(entries)
}

/// Loads `.MSN` entries as primary into `tiploc_map` (overwriting prior rows).
pub fn load_msn_into_db(conn: &Connection, entries: &[TiplocEntry]) -> Result<usize> {
    let now = Utc::now().to_rfc3339();
    let tx = conn.unchecked_transaction()?;
    let mut stmt = tx.prepare(
        "INSERT INTO tiploc_map (tiploc, crs, station_name, stanox, source, updated_at)
         VALUES (?1, ?2, ?3, ?4, 'msn', ?5)
         ON CONFLICT(tiploc) DO UPDATE SET
             crs = COALESCE(excluded.crs, tiploc_map.crs),
             station_name = COALESCE(excluded.station_name, tiploc_map.station_name),
             stanox = COALESCE(excluded.stanox, tiploc_map.stanox),
             source = 'msn',
             updated_at = excluded.updated_at",
    )?;
    for e in entries {
        stmt.execute(params![e.tiploc, e.crs, e.station_name, e.stanox, now])?;
    }
    drop(stmt);
    tx.commit()?;
    Ok(entries.len())
}

/// Loads `stations.xml` entries as fallback into `tiploc_map` without
/// overwriting existing `.MSN` entries.
pub fn load_stations_xml_fallback_into_db(
    conn: &Connection,
    entries: &[TiplocEntry],
) -> Result<usize> {
    let now = Utc::now().to_rfc3339();
    let tx = conn.unchecked_transaction()?;
    let mut stmt = tx.prepare(
        "INSERT INTO tiploc_map (tiploc, crs, station_name, stanox, source, updated_at)
         VALUES (?1, ?2, ?3, ?4, 'stations_xml', ?5)
         ON CONFLICT(tiploc) DO UPDATE SET
             crs = COALESCE(tiploc_map.crs, excluded.crs),
             station_name = COALESCE(tiploc_map.station_name, excluded.station_name),
             stanox = COALESCE(tiploc_map.stanox, excluded.stanox),
             updated_at = CASE WHEN tiploc_map.source = 'msn' THEN tiploc_map.updated_at ELSE excluded.updated_at END
         WHERE tiploc_map.source != 'msn' OR tiploc_map.crs IS NULL OR tiploc_map.station_name IS NULL",
    )?;
    let mut affected = 0usize;
    for e in entries {
        affected += stmt.execute(params![e.tiploc, e.crs, e.station_name, e.stanox, now])?;
    }
    drop(stmt);
    tx.commit()?;
    Ok(affected)
}

/// Reads the current `tiploc -> Option<crs>` lookup table from SQLite.
pub fn load_tiploc_crs_map(conn: &Connection) -> Result<BTreeMap<String, Option<String>>> {
    let mut stmt = conn.prepare("SELECT tiploc, crs FROM tiploc_map")?;
    let rows = stmt.query_map([], |r| Ok((r.get::<_, String>(0)?, r.get::<_, Option<String>>(1)?)))?;
    let mut out = BTreeMap::new();
    for row in rows {
        let (tpl, crs) = row?;
        out.insert(tpl, crs);
    }
    Ok(out)
}

#[derive(Debug, Deserialize)]
struct BankHolidayEvent {
    date: String,
}

#[derive(Debug, Deserialize)]
struct BankHolidayDivision {
    events: Vec<BankHolidayEvent>,
}

#[derive(Debug, Deserialize)]
struct BankHolidaysFile {
    #[serde(rename = "england-and-wales")]
    england_and_wales: BankHolidayDivision,
    scotland: BankHolidayDivision,
}

/// UK bank-holiday calendar loaded from the committed static snapshot of
/// gov.uk `bank-holidays.json`.
#[derive(Debug, Clone)]
pub struct BankHolidayCalendar {
    england_and_wales: BTreeSet<DateYyMmDd>,
    scotland: BTreeSet<DateYyMmDd>,
}

impl BankHolidayCalendar {
    /// Loads the embedded static JSON snapshot committed under `crates/adapters/data/`.
    pub fn embedded() -> Result<Self> {
        Self::from_json(BANK_HOLIDAYS_JSON)
    }

    pub fn from_json(json: &str) -> Result<Self> {
        let parsed: BankHolidaysFile =
            serde_json::from_str(json).context("failed parsing bank-holidays.json")?;
        Ok(Self {
            england_and_wales: parse_dates(&parsed.england_and_wales.events),
            scotland: parse_dates(&parsed.scotland.events),
        })
    }

    pub fn is_england_wales_holiday(&self, date: DateYyMmDd) -> bool {
        self.england_and_wales.contains(&date)
    }

    pub fn is_scotland_holiday(&self, date: DateYyMmDd) -> bool {
        self.scotland.contains(&date)
    }

    /// Evaluates CIF `bank_holiday_running` (`X` / `E` / `G`) for a calendar date.
    /// - `None`: runs regardless of bank holidays.
    /// - `Some(X)`: excluded on England & Wales bank holidays.
    /// - `Some(E)`: runs **only** on England & Wales bank holidays.
    /// - `Some(G)`: excluded on Scotland bank holidays (regional Glasgow/Scotland rule).
    pub fn runs_on(&self, date: DateYyMmDd, code: Option<BankHolidayCode>) -> bool {
        match code {
            None => true,
            Some(BankHolidayCode::X) => !self.is_england_wales_holiday(date),
            Some(BankHolidayCode::E) => self.is_england_wales_holiday(date),
            Some(BankHolidayCode::G) => !self.is_scotland_holiday(date),
        }
    }
}

fn parse_dates(events: &[BankHolidayEvent]) -> BTreeSet<DateYyMmDd> {
    let mut set = BTreeSet::new();
    for ev in events {
        // Format: YYYY-MM-DD -> YYMMDD
        let bytes = ev.date.as_bytes();
        if bytes.len() == 10 && bytes[4] == b'-' && bytes[7] == b'-' {
            let yymmdd = format!(
                "{}{}{}",
                &ev.date[2..4],
                &ev.date[5..7],
                &ev.date[8..10]
            );
            if let Ok(v) = yymmdd.parse::<u32>() {
                set.insert(DateYyMmDd(v));
            }
        }
    }
    set
}

fn slice_trimmed(bytes: &[u8], start: usize, end: usize) -> String {
    let end = end.min(bytes.len());
    if start >= end {
        return String::new();
    }
    String::from_utf8_lossy(&bytes[start..end])
        .trim()
        .to_string()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::schema::init_db;

    #[test]
    fn msn_primary_and_stations_xml_fallback_precedence() {
        let mut line = vec![b' '; 82];
        line[0] = b'A';
        line[5..18].copy_from_slice(b"LONDON EUSTON");
        line[36..42].copy_from_slice(b"EUSTON");
        line[49..52].copy_from_slice(b"EUS");
        let msn = String::from_utf8(line).unwrap();

        let entries = parse_msn(&msn);
        assert_eq!(entries.len(), 1);
        assert_eq!(entries[0].tiploc, "EUSTON");
        assert_eq!(entries[0].crs.as_deref(), Some("EUS"));
        assert_eq!(entries[0].station_name.as_deref(), Some("LONDON EUSTON"));

        let xml = r#"
        <Stations>
          <Location tpl="EUSTON" crs="ZZZ" name="Wrong Override" stanox="72410"/>
          <Location tpl="MILTKYC" crs="MKC" name="Milton Keynes Central" stanox="70250"/>
        </Stations>"#;
        let xml_entries = parse_stations_xml(xml).unwrap();
        assert_eq!(xml_entries.len(), 2);

        let conn = Connection::open_in_memory().unwrap();
        init_db(&conn).unwrap();
        load_msn_into_db(&conn, &entries).unwrap();
        load_stations_xml_fallback_into_db(&conn, &xml_entries).unwrap();

        let (euston_crs, euston_name, euston_src): (String, String, String) = conn
            .query_row(
                "SELECT crs, station_name, source FROM tiploc_map WHERE tiploc='EUSTON'",
                [],
                |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
            )
            .unwrap();
        assert_eq!(euston_crs, "EUS");
        assert_eq!(euston_name, "LONDON EUSTON");
        assert_eq!(euston_src, "msn");

        let (mkc_crs, mkc_src): (String, String) = conn
            .query_row(
                "SELECT crs, source FROM tiploc_map WHERE tiploc='MILTKYC'",
                [],
                |r| Ok((r.get(0)?, r.get(1)?)),
            )
            .unwrap();
        assert_eq!(mkc_crs, "MKC");
        assert_eq!(mkc_src, "stations_xml");
    }

    #[test]
    fn embedded_bank_holidays_apply_x_e_g_rules() {
        let cal = BankHolidayCalendar::embedded().unwrap();
        let xmas_2026 = DateYyMmDd(261225);
        let scot_2nd_jan = DateYyMmDd(260102);
        let normal_day = DateYyMmDd(260615);

        assert!(!cal.runs_on(xmas_2026, Some(BankHolidayCode::X)));
        assert!(cal.runs_on(xmas_2026, Some(BankHolidayCode::E)));
        assert!(cal.runs_on(normal_day, Some(BankHolidayCode::X)));
        assert!(!cal.runs_on(normal_day, Some(BankHolidayCode::E)));
        assert!(!cal.runs_on(scot_2nd_jan, Some(BankHolidayCode::G)));
        assert!(cal.runs_on(scot_2nd_jan, Some(BankHolidayCode::X)));
        assert!(cal.runs_on(xmas_2026, None));
    }
}
