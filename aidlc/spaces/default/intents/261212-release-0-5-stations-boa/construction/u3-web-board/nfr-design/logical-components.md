# Logical components: U3 `u3-web-board`

The logical inventory for Infrastructure Design (which, for this release, adds nothing: the Unit is built into the existing screen container). Components are named as in `inception/domain-design/components.md`. "Pure" means no clock, file, network or DOM. Performance and security solutions are in `performance-design.md` and `security-design.md`. Stack choices are in `../nfr-requirements/tech-stack-decisions.md`. Performance and security targets are in `../nfr-requirements/performance-requirements.md` and `../nfr-requirements/security-requirements.md`. Live contracts are C2, C3 and C4 in `inception/contract-design/contract-summary.md`. There is no `functional-spec` (functional design was skipped).

| Component | Kind | Failure domain | NFR patterns applied |
|---|---|---|---|
| `WebBoardProjection` (`stationBoard.ts`, changed) | pure | none | upcoming + cancelled-row filter (AC5.4.1); O(n log n) projection (NFR1.1) |
| `WebScreen` (`controller.ts`, `dom.ts`, `main.ts`, unchanged behaviour except consuming projection) | edge: poll, held answer, paint | the browser tab | one board fetch path (NFR1.2); text paint (NFR7.6); held answer on comms loss |
| `ApiClient.getBoard` (unchanged URL shape) | edge | the request | legacy query only (NFR4.1, NFR7.2) |
| `ApiClient.getService` (unchanged) | edge | the request | not called for `serviceGuid` null (NFR7.5) |
| Board JSON types (`types.ts`, additive fields) | types | none | C2 additives and unknown-key ignore (NFR7.1, NFR4.4) |
| `stopTime.ts` (byte copy of the server file) | pure | none | NFR6.5 |
| Shared fixture reader (tests) | test | none | C4 `web` cases (NFR6.4, AC5.4.2) |

## Failure domains and blast radius

| Domain | A failure here | Reaches |
|---|---|---|
| A `/board` ask | comms lost or train-failure | the board pane keeps the last good `boardHeld`; status line may say comms is lost |
| Decode of an additive answer | a type or runtime mismatch | the board pane; other views stay up |
| Projection of one bad row | a train with no usable time | that row is dropped; the rest of the board still paints |
| The tab | reload | board starts empty until the next successful `/board` |

## Shared resources

| Resource | Shared by | Isolation |
|---|---|---|
| Held board answer | projection and paint | replaced only on a successful `/board` |
| Screen refresh interval | all views | one timer; board does not add another |
| `stopTime.ts` | web and server | byte-identical copies; change both in one edit |

## Handover to Infrastructure Design

No new process, container, volume or secret. The screen container stays as it is.
