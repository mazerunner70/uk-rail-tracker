//! Pure `no_std + alloc` closed transform kernel for uk-rail-tracker.
//!
//! Implements Release 0.7.8 Epic 2 (`SCRUM-121`) with mandatory `kani` proofs
//! for every rule ID in `docs/data-accuracy/05-transform-and-dispositions.md`.
#![no_std]

extern crate alloc;

pub mod cif;
pub mod darwin;
pub mod store;
pub mod types;

#[cfg(kani)]
mod kani_proofs;

pub use cif::{apply_cif, next_cfa_seq, CifExtractType, CifFile, CifHeader, CifRecord, CifTx};
pub use darwin::{apply_darwin, DarwinChild, DarwinMessage, TimePatch, TsLocationUpdate};
pub use store::{MemoryStore, Store};
pub use types::*;

/// Kernel crate version.
pub const fn kernel_version() -> &'static str {
    "0.2.0"
}
