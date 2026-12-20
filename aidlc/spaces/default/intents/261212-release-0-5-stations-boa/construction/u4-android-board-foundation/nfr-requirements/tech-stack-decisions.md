# Technology decisions: U4 `u4-android-board-foundation`

No new runtime dependency and no new tool. The Unit uses the Android stack already recorded in `technology-stack.md` and the functional design in `../functional-design/functional-spec.md` and `../functional-design/rules.md`. Timeouts, seams C6, C8 and C9, and additive decode come from `contract-summary.md`. Quality and compatibility targets come from `requirements.md` (NFR4, NFR6, and the Android share of NFR1, NFR3, NFR5, NFR8 and NFR9).

| ID | Decision | Choice | Rationale | Alternative rejected | Upstream |
|---|---|---|---|---|---|
| NFR6.1 | Language and modules | Kotlin, `kotlin.code.style=official`; pure rules in `:domain`; HTTP, load gate and log sink in `:app` | Team convention; ADR-020 placement of C6 types | Putting the projector in `:app` | NFR6 |
| NFR6.2 | Clock | Injected `Europe/London` clock (`java.time`); never the JVM default zone | AC5.3.4; every time test also runs with another default zone | Reading `ZoneId.systemDefault()` | NFR6 |
| NFR6.3 | JSON | Existing kotlinx.serialization DTOs; additive defaults for missing board fields | NFR4; Home and Explore keep compiling | A second answer type beside `BoardAnswer` | NFR4, NFR6 |
| NFR6.4 | HTTP | Existing OkHttp client; 15 s connect and 30 s read; no automatic retry | C6 / Q6 A; `LocalTimetableApiClient` already uses these timeouts | Adding a retry loop in this Unit | NFR4, NFR6 |
| NFR6.5 | Test framework | JUnit 4, coroutines-test, MockWebServer; `:domain:test` and `:app:testDebugUnitTest`; no Robolectric and no instrumented tests | Team Android posture | Adding Robolectric for this Unit | NFR6 |
| NFR6.6 | Shared fixture | Assert every current case whose scope names `android`; assert `explore` cases against unchanged `StationVBoard` | AC5.3.1, AC5.3.2, BR8.1 | Copying expected rows into ad-hoc fixtures | NFR6 |
| NFR6.7 | Characterisation | Pin Home and the refresh worker on the legacy repository and projector before the new path lands | AC5.3.3 | Changing Home in this Unit | NFR6 |
| NFR6.8 | Coverage floor | No line-coverage gate; every changed Android behaviour has a new or characterisation test tied to its story | Affirmed testing posture | Adding JaCoCo or Kover for this Unit alone | NFR6 |
| NFR6.9 | Green | A layer is done when its unit tests pass. The Construction verification command already includes the Android suites. | NFR6 | Treating a compile-only run as green | NFR6 |
| NFR4.2 | Legacy request | `getBoard(crs, toCrs)` and `getService(guid)` stay as today. The new repository always sends `mode` and may send the optional window fields. | ADR-018; BR2.2 | Switching Home and Explore onto the new request in this Unit | NFR4 |
| NFR4.3 | Failure mapping | Four 503 reasons, 400, 401/403, timeout, transport, 500 and decode map to `BoardFailure`. The repository returns them as data. | C6; BR2.3 | Throwing across the seam | NFR4 |
| NFR1.1 | Timing recorder | Land `BoardTimingRecorder` first: allow-listed debug lines, last load time, lower-middle median on an even count | US5.6; later Units call it. The 1-second warm median is recorded once in U6, after the saved copy exists. | Measuring NFR1 before the cache exists | NFR1, NFR6, NFR8 |
| NFR1.2 | Pure projection | `BoardProjector` and `ServiceDayClock` do no I/O and do not read a clock. The caller passes `nowKey`. | Keeps domain tests deterministic and cheap on a busy-station answer | Reading `now` inside the projector | NFR1, NFR6 |
| NFR3.1 | Typed failure, no cache | `BoardRepository` uses the load gate, returns the raw answer, and does not cache. Last-good paint and the saved copy are U5 and U6. | C6; BR6.1 | Adding a JSON cache in this Unit | NFR3 |
| NFR9.1 | Platform fallback in the model | Missing, empty, whitespace or suppressed platform is null, and `platformDisplay` is the em dash | FR1.5, NFR9; row-model tests cover the fallback. The visible 3-to-6 row count is noted with the U6 timing record. | Leaving a blank platform string for the UI to invent | NFR9 |
| NFR10.1 | Window fields without a planner | The new client can send `after`, `before` and `limit` when a later Unit supplies them. This Unit does not choose a window and does not drop rows the answer holds. | Efficiency of a busy station is U2 and U7; U4 must not hide rows | Windowing inside the projector | NFR10 |
| NFR5.2 | Store names and clocks | Keep `trainUid`, `runDate`, `callIndex`; times stay `HHMM`; dates stay `YYMMDD` | Team code style around the timetable store | Renaming wire fields in the Android models | NFR4, NFR5 |
