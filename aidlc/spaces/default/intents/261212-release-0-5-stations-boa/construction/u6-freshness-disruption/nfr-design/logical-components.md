# Logical components: U6 `u6-freshness-disruption`

The logical inventory for Infrastructure Design (which, for this release, adds nothing: the Unit is built into the existing Android app). Components are named as in `inception/domain-design/components.md`. Requirements are in `../nfr-requirements/`. Behaviour is in `../functional-design/functional-spec.md`. Seams are in `contract-summary.md` (C6, C7, C10, C12).

| Component | Kind | Failure domain | NFR patterns applied |
|---|---|---|---|
| `BoardFreshnessPolicy` | pure, `:domain` | none | Cached / Stale / Live, 90 s threshold, age text (NFR1.5 context, NFR3.1) |
| `BoardDisruptionRule` | pure, `:domain` | none | upcoming-row thresholds; agreement with `DeriveBoardDisruption` (NFR6.6) |
| `BoardSession` | pure, `:domain` | none | cache events, last good board, chip dismiss flag, keep-across-refresh (NFR1.1, NFR1.4, NFR3.1, NFR3.2) |
| `BoardCache` | files, `:app` | one Station file | atomic write, miss-delete, 10 LRU, no Room (NFR1.6, NFR3.4, NFR5.1, NFR5.2, NFR5.4, NFR7.1) |
| `StationBoardViewModel` | edge, `:app` | one Station visit | cache read/write executor, 1 s age tick, 15 s poll, 120 s stop, timing record (NFR1.2, NFR1.3, NFR1.5, NFR1.7) |
| `StationBoardScreen` | UI, `:app` | that screen | pill, chip, named close (NFR2.1, NFR2.2, NFR9.1) |
| `BoardDesignSystem` | UI, `:app` | that screen | FreshnessPill, DisruptionChip, contrast (NFR2.1, NFR9.1) |
| `BoardRepository` | U4, unchanged here | one board ask | timeouts, typed failures, default request (NFR6.4, NFR10.1, NFR7.2) |
| `BoardProjector` | U4, unchanged here | none | re-project saved answer against the clock (NFR1.6, NFR3.3) |
| `BoardTimingRecorder` | U4, unchanged here | a dropped debug line | allow-list, debug flag, NFR1 record (NFR1.2, NFR8.1) |
| `ServiceDayClock` | U4, unchanged here | none | current `serviceDate` for cache validity (NFR3.4) |
| `DeriveBoardDisruption` | existing, `:app` | Home and journey | characterisation first; unchanged (NFR6.6) |
| `LegacyDepartureBoard` | unchanged | Home and the worker | characterisation (NFR4.1) |

## Failure domains and blast radius

| Domain | A failure here | Reaches |
|---|---|---|
| Corrupt cache file | miss and delete that file; live load still runs | that Station open |
| Disk full on write | previous file kept; live board stays | that Station's saved copy |
| Live refresh fail | last good or cached rows stay, Stale | that visit |
| Poll while hidden | timer stopped; no repository calls after 120 s | that visit |
| Chip rule green | no chip section | that visit |
| Timing sink | line dropped or recorder disabled | debug logs only |
| Legacy path | unchanged | Home, the worker, Explore |

## Shared resources

| Resource | Shared by | Isolation |
|---|---|---|
| OkHttp client and timeouts | legacy and new requests | same 15 s / 30 s; no retry |
| U4 `BoardRepository` | StationBoardViewModel | one in-flight board ask per visit |
| Injected London clock | events, cache validity, re-project | tests inject a fixed clock |
| App private files / `board-cache` | BoardCache only | not Room; one file per CRS |
| Process-scoped dismissal set | Station visits in this process | in memory; cleared when the process ends |
| Timing recorder | U5 first paint and U6 NFR1 record | debug only |

## Handover to Infrastructure Design

Nothing is deployed, scaled or provisioned by this Unit. It adds no port, volume, environment variable or service. The composition root wires `BoardCache` to a directory under the app's private files folder, outside the Room database directory.
