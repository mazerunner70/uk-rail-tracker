# Technology decisions: U6 `u6-freshness-disruption`

No new runtime dependency and no new tool. The Unit uses the Android stack already recorded in `technology-stack.md` and the functional design in `../functional-design/functional-spec.md`. Seams C6, C7, C10 and C12 come from `contract-summary.md`. Quality targets come from `requirements.md` (NFR1, NFR3, NFR5, NFR6, NFR7).

| ID | Decision | Choice | Rationale | Alternative rejected | Upstream |
|---|---|---|---|---|---|
| NFR6.1 | Language and modules | Kotlin; `BoardFreshnessPolicy` and `BoardDisruptionRule` in `:domain`; `BoardCache` and the view-model timer in `:app` | C7: reducer stays pure; cache is file I/O | Putting the cache in `:domain` or in Room | NFR5, NFR6 |
| NFR6.2 | Saved-copy store | One JSON file per Station in app private files / `board-cache`, `kotlinx-serialization-json` already on the classpath | ADR-007; existing serializer; outside Room | DataStore, a second Room database, or the journey log | NFR5, NFR6 |
| NFR6.3 | Clock | Injected `Europe/London` time on events and cache validity | AC5.3.4; C7 | Device default zone inside the reducer | NFR6 |
| NFR6.4 | HTTP | Existing OkHttp client and U4 `BoardRepository`; 15 s connect and 30 s read; no automatic retry; next poll is the retry | C6 / Q6 A | A retry loop on a failed tick | NFR1, NFR3, NFR6 |
| NFR6.5 | Test framework | JUnit 4, coroutines-test, MockWebServer; virtual time for the 15 s poll; no Robolectric and no instrumented tests | Team Android posture | Robolectric for this Unit | NFR6 |
| NFR6.6 | Characterisation | Pin `DeriveBoardDisruption` before `BoardDisruptionRule` is written; then a test that the two rules agree on the same rows | AC2.3.1, ADR-011 | Changing Home's derivation in this Unit | NFR6 |
| NFR6.7 | Coverage floor | No line-coverage gate; every changed Android behaviour has a new or characterisation test tied to US2.1, US2.2, US2.3 and AC1.3.6 | Affirmed testing posture | Adding JaCoCo or Kover | NFR6 |
| NFR6.8 | Green | A layer is done when its unit tests pass. The Construction verification command already includes the Android suites. | NFR6 | Treating a compile-only run as green | NFR6 |
| NFR6.9 | Timing record | Reuse U4 `BoardTimingRecorder`. The NFR1 median is one emulator run recorded in the Unit test report. | NFR1, NFR8 | A new timing library or a required device checklist | NFR1, NFR8 |
| NFR2.2 | Pill and chip names | Spoken pill age keeps "ago"; chip close is "Dismiss disruption"; 48 dp close target | `interaction-spec.md`, AC1.3.6, AC2.3.1 | Colour-only pill or an unnamed close mark | NFR2 |
| NFR5.4 | Cache bound | Constant 10 Stations; least recently opened is removed | ADR-007, AC2.2.5 | Unbounded files or a time TTL instead of LRU | NFR5 |
