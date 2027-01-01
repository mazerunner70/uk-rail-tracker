//! Pure `no_std + alloc` closed transform kernel for uk-rail-tracker.
//!
//! Implemented in Epic 2 (`SCRUM-121`) with mandatory `kani` proofs for every
//! rule ID in `docs/data-accuracy/05-transform-and-dispositions.md`.
#![no_std]

extern crate alloc;

/// Placeholder version helper to verify `no_std` compilation.
pub const fn kernel_version() -> &'static str {
    "0.1.0-scaffold"
}

#[cfg(test)]
mod tests {
    use super::kernel_version;

    #[test]
    fn scaffold_compiles() {
        assert_eq!(kernel_version(), "0.1.0-scaffold");
    }
}
