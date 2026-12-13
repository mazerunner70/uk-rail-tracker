**Collaborator:** aidlc-quality-agent

## Contribution

Lens: testing posture, coverage tooling, CI quality gates, and test gaps for Release 0.5 (stations search and boards across server, web, Android). Nothing was executed; counts and gaps come from file listings, the package scripts, the workflow, and `code-quality-assessment.md` (re-checked where noted). The shell was partly blocked, so I did not re-verify the location of `stations.xml`.

### 1. Assessment of the draft Testing Posture

**Methodology (test-after) and ordering: consistent with the baseline and the evidence, with two small risks.**
- Test-after matches the framework default, the baseline `team.md`, and what the suites look like (tests sit beside pure projection functions, not behind a test-first seam). No evidence argues for TDD/BDD. Keep "no Gherkin, G/W/T on stories only".
- The draft tightens the ordering to "write and run that layer's tests *before the next layer starts*". That is stricter than the baseline ("Implement each applicable testable layer, then write and run that layer's tests"). It is workable for one person, but it is not stated what the layers are. For 0.5 the layers are not obvious, because the same behaviour (board projection, `isUpcoming`, stop-time) is hand-ported three times (fe, server, Android `:domain`; debt item 7). Without a named layer order, "each layer" is ambiguous. Propose naming it (see Positions, P1).
- Risk 1: station identity (catalogue) is a *cross-cutting* layer that every client depends on. Under strict "layer then its tests", the catalogue check would be the first layer. The draft does say a check "needs adding with that change", which is right, but does not say it is first.
- Risk 2: "keep each suite we touch green" is a weak bar for Android because the touched code (repositories, `StationDao.search`, ViewModels) has **no tests at all** today. Green-on-an-empty-suite proves nothing. The rule should require new tests for the changed behaviour, not only a green run.

**Coverage: "no gate, no tool, suite green" is accurate and defensible.** Evidence agrees: no JaCoCo/Kover/c8/coverage.py anywhere. A numeric gate on a first introduction would be noise (large untested files: `dom.ts` 1,820 lines, `controller.ts` 1,236, `networkSchematic.ts` 1,160). The draft's phrase "no coverage tool is configured" is fine. What is missing is a **substitute bar**: a per-acceptance-criterion test mapping (every Release 0.5 story's Given/When/Then has a named test or a named manual check). That keeps "coverage is a guide" without adding tooling.

**Suite inventory in the draft: accurate with these corrections/additions.**
- Server `pnpm test` runs `node --import tsx --test` over `mca-load`, `timetable-query`, `kafka-overlay` (24 files incl. two `helpers.ts`, 3 `.mca` fixtures). Correct. **`tsx` does not type-check**, and `pnpm test` does not run `tsc`; `pnpm build` (`tsc`) is separate. A green `pnpm test` can coexist with a type error. The draft says TS `strict` is a gate, but nothing runs it as part of "green".
- Web: the `fe` `pnpm test` is `node --import ./test/register-hooks.ts --import tsx --test test/*.test.ts` (12 test files + `register-hooks.ts`). The `noEmit` type-check config has **no script**, so web type-check is not a gate at all, even locally. The `fe` build is esbuild, which also does not type-check. The draft's "TypeScript `strict` ... are the only style gates" is therefore overstated for `fe`: strict is configured but never executed.
- Android: `:domain:test` (JUnit 4 only, 6 files) and `:app:testDebugUnitTest` (JUnit 4.13.2, coroutines-test, MockWebServer, `org.json`; 1 file, `LocalTimetableApiClientTest`). The draft says "Instrumented tests stay off" and gives no Robolectric; that is right for local-timetable (Robolectric is only in the *other* Android app, per baseline). Baseline `team.md` still names Robolectric, so the integration should drop it for this app to avoid a stale instruction. Note this is 7 files total as the draft says; for stations, 6 of the 7 are domain-level and none touch Room or ViewModels.
- Server `/board` today: `trainViews.test.ts` ("trainViews board": LM trains at a CRS, `toCrs` match and reversal, cancellation row) and `httpServer.test.ts` (400 when `crs` missing, 503 `{reason:"missing"}`, 200 for `CRE`, `CRE→BHM`). There is **no `/stations` endpoint on the server** (only `/board` references exist in `httpServer.ts`), so "stations search" is currently client-side only. That is a design decision for 0.5 that drives testing (see Section 3).

**CI gates: the draft is accurate and should add the consequence.**
- One workflow, `local-timetable-android.yml`: push and PR, path-filtered to `apps/local-timetable/android/**` plus itself; runs `./gradlew :domain:test :app:testDebugUnitTest --stacktrace` on JDK 17. No `tsc`, no server/web tests, no pytest, no catalogue check. So for Release 0.5, **two of three clients' contract surface (server `/board`, web) have no automated gate**; the only automated gate guards the surface with the *fewest* relevant tests.
- CI contradiction to state, not hide: the draft keeps "This classic workflow skips the CI-pipeline stage" while evidence shows CI already exists. Whether that stage is still skipped is the human's call (Gap G7), but the wording "no CI for server/web" must stay literal and not imply "no CI".
- The Android workflow does not run on a change to server/`fe`/`stations.xml`, even when that change alters the data the Android tests assume. A server-only station-identity change cannot fail the Android job.
- Coverage of the catalogue by CI: depends on where `stations.xml` lives relative to the filter; the baseline assessment states it is outside `android/**`. I did not re-verify that.

**Test/code pattern observations that the interview and construction should respect:**
- Server tests use synthetic fixtures (`valid-lm.mca`, `with-non-lm.mca`, `bad-hd.mca`) and `helpers.ts`; they never open the multi-GB MCA or a broker. This convention is sound and the draft states it; it should extend to station data: **tests use a small synthetic station fixture, not the 54.7 MB production `stations.xml`/`stations.json`** (Android reads the whole asset into a `ByteArray`; a test that does so is slow and fragile).
- Functional style with I/O at the edges means projections (`stationBoard`, `trainViews`, `StationVBoard`) are unit-testable as pure functions. That is why the pure layers are well tested and the edge layers (repositories, DAO, ViewModels, HTTP client wiring) are not. The 0.5 gap sits in the edges.
- Parity-by-comment ("FE parity"): there is no shared fixture, so three implementations can drift silently. This is the single highest regression risk for "boards across server, web, Android".

### 2. Concrete gaps for Release 0.5 (stations search + boards)

Evidence-backed from the code-quality assessment (listing-verified for Android, grep-verified for server). Ordered by impact.

| # | Gap | Where | Why it matters for 0.5 |
|---|-----|-------|------------------------|
| G1 | **No test reads the station catalogue or compares its three copies** (`stations.xml`, `stationNames.ts`, `station-geo.json`), nor the Android `stations.json` asset. No check that every CRS in a `/board` answer resolves to a station (34 of 213 calling-point CRS on the sample day do not). | all | Stations search is the headline feature; identity drift directly breaks it. |
| G2 | **Known catalogue defects have no regression test**: six trailing-space names (`'East Croydon '`, ...), `BUU` longitude 2.308, `X*`/`Z*` pseudo-stations, unreliable `sixteenCharacterName`, 171 parenthetical names. | catalogue + parsers | Name search, sorting, and the nearby sort mis-behave on exactly these; "every defect gets a test". |
| G3 | **Android search is untested**: `StationDao.search`, `StationRepositoryImpl.search`, `StationsJsonParser`, `SearchViewModel`, `RecentSearchStore`, `NearbyViewModel`. `LIKE '%q%'` does not escape `%`/`_` (so `_` matches all); no accent folding; limit 50; `search` skips `ensureImported()`. | android app | The user-facing search has zero tests and a known correctness bug. |
| G4 | **Android Station Detail board is untested and likely wrong**: `StationBoardProjector`, `McaBoardMappers` (`isArrival=false`), `DepartureRepositoryImpl`, `StationDetailViewModel` have no tests. `StationVBoard` (tested, 208 lines) is the correct reference. | android app | Boards parity: early-morning services may show all day. Test by convergence with `StationVBoard` and a shared fixture. |
| G5 | **Web has no station search/picker, and no name-search test.** Only `dom.test.ts` and `networkSchematic.test.ts` mention `stationNames`/`station-geo` (by file-name grep). `controller.test.ts` (1,076 lines) and `dom.test.ts` (942) were not read, so what they pin for stations is unknown. | fe | New web UI has no existing test seam for search ranking, trimming, or empty states. |
| G6 | **`/board` contract is thin**: no tests for unknown vs no-LM-service vs no-trains-left, CRS normalisation (case, whitespace), invalid CRS, overnight sort (`boardTimeSortKey`), `activity` filtering (operational stops), arrivals vs departures, or the N+1/`applied_updates` cost. Today the response cannot distinguish "unknown station" from "no trains". | server | If 0.5 changes `/board` semantics, tests must be written first-class; there is no baseline to detect regressions against. |
| G7 | **No server `/stations` (search) endpoint or contract test exists** (decision: client-side only, or add server search?). If added: query escaping, ranking, limits, and 400/empty behaviour need a spec before tests. | server | The decision shifts where the tests live (server HTTP tests vs Android DAO tests only). |
| G8 | **No cross-client parity/contract test**: `stopTime`, `isUpcomingHhmm`, `stationBoard`/`StationVBoard`, `londonYyyymmdd` (defined twice in the server) exist in 3 languages with "FE parity" comments only. | server, fe, android | Boards across three clients is exactly where drift shows up. |
| G9 | **Type-check is not part of "green"** (server `tsc` not in `pnpm test`; fe `noEmit` has no script). | server, fe | A type error can ship with a green suite; `strict` is not actually enforced. |
| G10 | **No CI for server, fe, or catalogue**, and Android CI is blind to server/catalogue changes. | CI | See Section 1. |
| G11 | **Room schema risk**: `fallbackToDestructiveMigration()`, `version = 2`, `exportSchema = false`, `STATIONS_ASSET_VERSION = 2` manual bump. A stations schema/index change wipes `JourneyLogEntity` and a catalogue change without a bump leaves stale rows. There is no migration or asset-version test. | android app | Direct 0.5 hazard if FTS/columns are added or `stations.xml` changes. |
| G12 | **Not read, so unknown**: Kafka overlay test contents, `controller.test.ts`/`dom.test.ts` stations content, Android UI, Terraform. Counts of tests are from the knowledge base, not execution; baseline suites were not run in this stage. | all | Do not state suite health beyond "counted, not executed". |

### 3. Proposed testing contract for Release 0.5 (for the human to affirm or reshape)

Intended to slot into `## Testing Posture` as additive bullets, not a new methodology.

1. **Station fixture, not production data.** Add one small, synthetic station fixture (about 10 to 20 rows) containing: a trailing-space name, a parenthetical disambiguator, an `X*` and a `Z*` code, a `BUU`-style out-of-range coordinate, and a CRS present in the timetable DB but absent from the catalogue. All client tests share its *contents* (not necessarily the same file format).
2. **Catalogue check (cheap, deterministic, in `pnpm test` on the server or a small script):** the three copies agree on the CRS set; no name has leading/trailing whitespace after trim policy is applied; coordinates in a UK bounding box; every CRS in a fixture `/board` answer resolves or is explicitly allow-listed. Failing it is a failed gate.
3. **Per-layer tests, in dependency order:** catalogue check, then server (`/board`, and `/stations` if added), then web, then Android `:domain`, then Android `:app` (repository, DAO, ViewModel). Each layer's new tests are written and run before the next layer starts.
4. **Behaviour-first tests for G2, G3, G4, G6** are required before or with the change, because there is no baseline: pin current behaviour (characterisation), then change, so a regression is visible. This is still test-after in cadence (characterise then change is not TDD) and does not contradict the methodology statement.
5. **Definition of "green"** for Release 0.5: server `pnpm test` plus `tsc`; fe `pnpm test` plus its `noEmit` type-check; Android `./gradlew :domain:test :app:testDebugUnitTest`; the catalogue check. All run locally before merge; Android also runs in CI (existing).
6. **Parity guard:** a shared board fixture (JSON) asserted by the three `stationBoard`/`StationVBoard` implementations, or an explicit written exception recorded as accepted risk.
7. **Android on-device check** for G4 (Station Detail board all-day behaviour), recorded as a manual check with date, since `enableAndroidTest = false` and instrumented tests stay off.
8. **Live-sched pytest** stays "run only when that package changes" (accurate; the draft is right, 45 tests counted, not executed).

### 4. Questions the interview must resolve (testing-focused)

1. **Gate scope**: is "suite green" enough, or must server `tsc`, fe type-check, and the catalogue check also be green? (G9)
2. **CI**: add a workflow for server + fe tests, `tsc`, and the catalogue check now, or keep local-only? If a new workflow, path-filtered to which paths (include the catalogue and `fe`/`server`)? (G10; ties to the skipped `ci-pipeline` stage)
3. **Search architecture**: client-side only (Android Room, web in-memory) or a server `/stations` endpoint? This decides where search tests live. (G7)
4. **Characterisation-first**: does the human accept writing characterisation tests for the untested Android repositories and the `/board` contract *before* changing them? (G3, G4, G6)
5. **Parity**: accept a shared board fixture across fe/server/Android, or accept the drift risk explicitly? (G8)
6. **Catalogue policy**: trim names at the source (`stations.xml`) or at read time? Correct `BUU` in all copies? How are `X*`/`Z*` handled? Tests assert the chosen policy. (G2)
7. **Room**: is a destructive-migration fallback acceptable for 0.5, or must a schema/asset-version test or migration exist if stations change? (G11)
8. **Coverage tooling**: confirm "no tool, no number" for 0.5, or ask for Kover/c8 reports as information only (no gate)?
9. **Instrumented/device**: confirm instrumented tests stay off and the manual on-device check (G4) is the substitute.

## Positions

- AGREE: Methodology is test-after, with no TDD/BDD and no Gherkin; evidence and baseline both support it.
- AGREE: No line-coverage gate and no coverage tool for 0.5; evidence shows none anywhere and large untested files make any number noise.
- AGREE: Server and web tests use synthetic fixtures and never open the production MCA or a broker; extend the same rule to station data (small synthetic fixture, not the 54.7 MB catalogue).
- AGREE: Android CI runs only `:domain:test` and `:app:testDebugUnitTest`; server, web, `tsc`, pytest, and Terraform are not in CI, as the draft states.
- AGREE: Reader tests must not change the SQLite file; live-sched pytest runs only when that package changes.
- AGREE: The station catalogue has no test today and a catalogue check must accompany any station-identity change.
- OBJECT: (P1) "Each applicable testable layer, then its tests before the next layer" is under-specified for 0.5; name the layer order (catalogue, server, web, Android domain, Android app) so the rule is checkable.
- OBJECT: (P2) "Each suite we touch stays green" is not a sufficient bar where the touched Android code (search, repositories, ViewModels, Station Detail board) has no tests; require new or characterisation tests for changed behaviour, mapped to the story acceptance criteria.
- OBJECT: (P3) "TypeScript `strict` and the Kotlin compile are the only gates" overstates for `fe` and server: `tsx` and esbuild do not type-check, `pnpm test` runs no `tsc`, and the fe `noEmit` config has no script, so strict is not executed; make type-check part of the definition of green.
- OBJECT: (P4) The draft's "No CI for ... server/web" wording sits beside "skips the CI-pipeline stage"; state plainly that CI exists for Android only, and have the human decide explicitly whether Release 0.5 adds a server/fe/catalogue workflow (a path-filtered one is the minimal change), rather than leaving the skipped stage to imply the answer.
- OBJECT: (P5) Robolectric appears in the baseline Android description but not in this app's dependencies (JUnit 4, coroutines-test, MockWebServer, `org.json` only); drop it from the integrated Testing Posture to avoid steering tests to a missing library.
- OBJECT: (P6) The draft omits the cross-client parity risk (three hand-ported `stationBoard`/`StationVBoard`/`isUpcoming` implementations with no shared fixture); add a parity-guard position (shared fixture, or recorded accepted risk).
- OBJECT: (P7) The draft does not record that the Room destructive fallback and manual `STATIONS_ASSET_VERSION` bump make a stations schema change a test-and-data-loss hazard; the interview should decide whether a migration/version test is required.
