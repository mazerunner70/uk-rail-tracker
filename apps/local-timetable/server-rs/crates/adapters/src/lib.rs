//! SQLite schema, CIF/MSN/bank-holiday decoders, Push Port spool reader with
//! S3 gap recovery, and always-on `INV-06` persist check (`SCRUM-122`).

pub mod cif_decoder;
pub mod codecs;
pub mod darwin_decoder;
pub mod persist;
pub mod reference;
pub mod replay;
pub mod schema;
pub mod spool_reader;

pub use cif_decoder::{classify_activity, decode_cif};
pub use darwin_decoder::decode_darwin_message;
pub use persist::{apply_cif_file, apply_darwin_message, load_slice, verify_inv06, AffectedKeys};
pub use reference::{
    load_msn_into_db, load_stations_xml_fallback_into_db, load_tiploc_crs_map, parse_msn,
    parse_stations_xml, BankHolidayCalendar, TiplocEntry,
};
pub use schema::{db_size_bytes, init_db, prune_retention, PruneReport, TARGET_SCHEMA_DDL};
pub use spool_reader::{
    list_local_spool_files, read_local_spool_since, read_spool_with_gap_recovery, ArchiveReader,
    S3ArchiveReader, SpoolRecord,
};

pub fn adapters_version() -> &'static str {
    kernel::kernel_version()
}
