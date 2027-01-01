//! SQLite schema, CIF/MSN/bank-holiday decoders, and spool reader adapters.
//!
//! Implemented in Epic 3 (`SCRUM-122`).

pub fn adapters_version() -> &'static str {
    kernel::kernel_version()
}
