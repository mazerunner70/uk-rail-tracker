<!-- INVARIANT: examples are single-line HTML comments so a fresh template parses to total=0 (MEMORY_EMPTY). Do NOT un-comment or split across lines. t100 guards this. -->
> This file is kept up to date automatically while the stage runs.

## Interpretations
- 2026-12-20T19:59:56Z — Age ticks every second while the screen is started so the pill and the 90 s crossing can be implemented; the 15 s poll stays a separate job.
- 2026-12-20T19:59:56Z — Return within 15 s of the last refresh issues no immediate refresh; return after more than 15 s starts one refresh at once (AC2.1.7).
- 2026-12-20T19:59:56Z — Warm NFR1 taps require a running process, a saved copy for that Station, and a first paint from that copy.

## Deviations
- 2026-12-20T19:59:56Z — No NFR Design questions file: cache, poll and isolation choices were already settled in Functional Design, ADR-007 and NFR Requirements.

## Tradeoffs
- 2026-12-20T19:59:56Z — Saved copy stays unencrypted app-private JSON: the payload is the same board answer already on screen, and ADR-007 rejected DataStore and a second Room database.

## Open questions
- 2026-12-20T19:59:56Z — None.
