# Technology decisions: U5 `u5-board-first-page`

No new runtime dependency and no new tool. The Unit uses the Android stack already recorded in `technology-stack.md` and the functional design in `../functional-design/functional-spec.md` and `../functional-design/frontend-components.md`. Seams C6, C7, C10 and C11 come from `contract-summary.md`. Quality, accessibility and density targets come from `requirements.md` (NFR2, NFR6, NFR9, and the Android share of NFR1, NFR3, NFR5, NFR7 and NFR8).

| ID | Decision | Choice | Rationale | Alternative rejected | Upstream |
|---|---|---|---|---|---|
| NFR6.1 | Language and modules | Kotlin, `kotlin.code.style=official`; `BoardSession` and `RowPhraseBuilder` in `:domain`; view model, screen and design system in `:app` | Team convention; C7 reducer is pure `:domain` | Putting the reducer in `:app` | NFR6 |
| NFR6.2 | UI toolkit | Existing Jetpack Compose BOM; stateless `StationBoardScreen`; existing Navigation Compose route `station/{crs}` | C10; FR1.1 keeps one board destination | A second board route or a View-system rewrite | NFR4, NFR6 |
| NFR6.3 | Clock | Injected `Europe/London` time on events; never the JVM default zone | AC5.3.4; C7 events carry `now` | Reading `System.currentTimeMillis()` in the reducer | NFR6 |
| NFR6.4 | HTTP | Existing OkHttp client and U4 `BoardRepository`; 15 s connect and 30 s read; no automatic retry | C6 / Q6 A | Adding a retry loop or a second client in this Unit | NFR4, NFR6 |
| NFR6.5 | Location | Existing `LocationProvider` / fused location; distance computed on device; off the first-board path | NFR7; AC1.1.2 | Sending location to the server or blocking first paint on a fix | NFR1, NFR7 |
| NFR6.6 | Test framework | JUnit 4, coroutines-test, MockWebServer; `:domain:test` and `:app:testDebugUnitTest`; no Robolectric and no instrumented tests | Team Android posture | Adding Robolectric for this Unit | NFR6 |
| NFR6.7 | Characterisation | Pin Nearby and Search lists, and that Home, the worker and Explore stay on the legacy board, before the Station page is reshaped | AC1.4.7, AC1.4.8, AC5.3.3 | Changing those lists in this Unit | NFR6 |
| NFR6.8 | Coverage floor | No line-coverage gate; every changed Android behaviour has a new or characterisation test tied to US1.1 to US1.4 | Affirmed testing posture | Adding JaCoCo or Kover for this Unit alone | NFR6 |
| NFR6.9 | Green | A layer is done when its unit tests pass. The Construction verification command already includes the Android suites. | NFR6 | Treating a compile-only run as green | NFR6 |
| NFR2.2 | Accessibility names | Named controls and the one spoken phrase; 48 dp targets; contrast test of the status colours | NFR2, AC1.3.5 | Colour-only status or unnamed overflow and refresh | NFR2 |
| NFR9.3 | Density tokens | `NeonRow` two-line metrics, 3 px strip, existing neon canvas; monospace times | FR1.3, FR1.10, NFR9 | Card stack or a new theme | NFR9 |
| NFR4.2 | View-model replacement | `StationDetailViewModel` and its tests are replaced by `StationBoardViewModel` (ADR-006). Home and the worker stay on the legacy path. | Unit plan | Keeping the old view model beside the new board | NFR4 |
| NFR10.2 | Default request | Always `BoardRequest(crs, Departures)` with no window. U7 adds the planner. | Functional design; C1 service-day mode because `mode` is sent | Inventing a window in U5 | NFR10 |
| NFR5.2 | Store names and clocks | Keep `trainUid`, `runDate`, `callIndex`; times stay `HHMM`; dates stay `YYMMDD` | Team code style around the timetable store | Renaming wire fields in the UI models | NFR4, NFR5 |
