# Cross-unit traceability

## Glossary

| Term | Meaning |
|---|---|
| Sensor | `aidlc engine sensor-traceability --stage build-and-test` |
| Deferred | A Unit recorded the criterion as left for a later check. |

## Verdict

**Pass, with recorded follow-up on stale Unit Deferred marks.**

Every story acceptance criterion that a Unit marked built is covered. The sensor `pass` flag is false because seven IDs still resolve through Unit records that were left Deferred:

| ID | Why the sensor lists it | Build and Test finding |
|---|---|---|
| AC1.1.5 | U5 marked the emulator density count Deferred | Counted this stage: 10 full APS rows on `ukrail_pixel8pro_api35`. D9 pass line is at least 3. |
| FR1.1, FR1.2, FR1.9, FR1.10 | Covered through AC1.1.5, which U5 left Deferred | Same density count. |
| NFR1 | U2 left NFR1.7, NFR1.8 and NFR1.9 Deferred for Build and Test | This stage timed the old and new servers and recorded the capacity arithmetic. All three Met. |
| NFR10 | U2 left NFR10.1 and NFR10.4 Deferred for Build and Test | Body ratio 0.0517 and doubling change 4.9%. Both Met. |

No `handed_off` list was printed. No criterion is uncovered because a Unit handed it to another Unit that never built it.

## Per-ID coverage

The sensor coverage list is saved in `traceability-sensor.json`. Built examples:

| ID | Owning Unit | Target |
|---|---|---|
| AC5.10.1 | u9-board-ui-tests | `BoardUiLayoutTest.kt` |
| AC5.10.6 | u9-board-ui-tests | `.github/workflows/local-timetable-android.yml` |
| AC5.1.5 | u2-server-board | `httpBoard.test.ts` |
| AC5.4.1 | u3-web-board | `stationBoard.ts` |
| AC4.1.1 | u8-nearby | `NearbyViewModelTest.kt` |
| NFR9 | u5 / u6 | Platform fallback, chrome, and this stage's visible-row count |

## Uncovered elements

None remain after this stage's deferred checks and the density recount. The Unit `traceability.json` files were not rewritten here.

## Follow-up

Refresh the U2 and U5 Deferred rows if a later record update is wanted. That is documentation, not missing product work.
