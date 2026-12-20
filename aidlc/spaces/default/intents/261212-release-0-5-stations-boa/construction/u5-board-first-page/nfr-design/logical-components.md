# Logical components: U5 `u5-board-first-page`

The logical inventory for Infrastructure Design (which, for this release, adds nothing: the Unit is built into the existing Android app). Components are named as in `inception/domain-design/components.md`. Requirements are in `../nfr-requirements/`. Behaviour is in `../functional-design/functional-spec.md`. Seams are in `contract-summary.md` (C6, C7, C10, C11).

| Component | Kind | Failure domain | NFR patterns applied |
|---|---|---|---|
| `BoardSession` | pure, `:domain` | none | pane precedence, in-flight ignore, last good board, current request id (NFR1.3, NFR1.6, NFR3.1, NFR3.2) |
| `RowPhraseBuilder` | pure, `:domain` | none | one phrase; no dash spoken (NFR2.1) |
| `StationBoardViewModel` | edge, `:app` | one Station visit | off-path location, 5 s Tick, LoadBoard executor, timing record, no poll (NFR1.1, NFR1.4, NFR1.7, NFR6.5, NFR7.1) |
| `StationBoardScreen` | UI, `:app` | that screen | placeholders, message panes, Station info sheet, named controls (NFR1.1, NFR7.3, NFR7.4, NFR2.2) |
| `BoardDesignSystem` | UI, `:app` | that screen | 3 px strip, neon tokens, 48 dp, contrast (NFR9.3, NFR2.1, NFR9.2, NFR9.4) |
| `AppNavigation` | UI, `:app` | one route | one `station/{crs}` builder (NFR6.2) |
| `BoardRepository` | U4, unchanged here | one board ask | timeouts, typed failures, `mode` sent (NFR6.4, NFR4.1) |
| `BoardProjector` | U4, unchanged here | none | platform dash, upcoming rows (NFR9.1, NFR10.1) |
| `BoardTimingRecorder` | U4, unchanged here | a dropped debug line | allow-list, debug flag (NFR7.2, NFR8.1) |
| `StationCatalogue` | existing | catalogue miss | NotFound, trimmed name, sheet fields (NFR7.3) |
| `LocationProvider` | existing | no fix | distance omitted; never on the wire (NFR7.1, NFR1.1) |
| `LegacyDepartureBoard` | unchanged | Home and the worker | characterisation (NFR6.7, NFR4.1) |
| Search and Nearby lists | unchanged | those lists | characterisation (NFR6.7) |

## Failure domains and blast radius

| Domain | A failure here | Reaches |
|---|---|---|
| Catalogue miss | Station not found; no board request | that Station open |
| First board ask | FirstLoadError or NotReady | that visit; Home and Explore stay legacy |
| Other-mode ask | Functional Design empty-state rule; Loading until settled | that visit only |
| Refresh with a good board | last good rows stay | that visit |
| Location | distance omitted | header subtitle only |
| Timing sink | line dropped or recorder disabled | debug logs only |
| Map URL missing | control hidden | sheet only |
| Legacy path | unchanged | Home, the worker, Explore, Nearby and Search lists |

## Shared resources

| Resource | Shared by | Isolation |
|---|---|---|
| OkHttp client and timeouts | legacy and new requests | same 15 s / 30 s; no retry |
| U4 `BoardRepository` | StationBoardViewModel | one in-flight board ask per visit |
| Injected London clock | view model Tick and events | tests inject a fixed clock |
| Catalogue | search, Nearby, Station page | read-only |
| Location provider | Nearby and header distance | on-device only |

## Handover to Infrastructure Design

Nothing is deployed, scaled or provisioned by this Unit. It adds no port, volume, environment variable or service. The composition root reuses the U4 timing-recorder `enabled` binding.
