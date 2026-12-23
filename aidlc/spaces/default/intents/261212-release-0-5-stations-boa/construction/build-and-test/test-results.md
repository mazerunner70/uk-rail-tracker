# Test results

## Glossary

| Term | Meaning |
|---|---|
| Warm tap | A Station open with the process already running and a saved copy present. |
| D9 | Approved stories ruling: density pass line is at least 3 full rows; 6 is not a limit. |

## Build status

Success. Contract type-check, server type-check and `tsc` build, web type-check and esbuild, and `:app:assembleDebug` all exited 0 on 2026-12-22.

## Suite totals

| Suite | Command | Total | Pass | Fail | Skip |
|---|---|---|---|---|---|
| Contract | `pnpm --dir apps/local-timetable/contract test` | 28 | 28 | 0 | 0 |
| Server | `pnpm --dir apps/local-timetable/server test` | 419 | 418 | 0 | 1 |
| Web (Node + Happy DOM) | `pnpm --dir apps/local-timetable/fe test` | 156 | 156 | 0 | 0 |
| Android `:domain` | `:domain:test` | 197 | 197 | 0 | 0 |
| Android `:app` | `:app:testDebugUnitTest` | 253 | 253 | 0 | 0 |
| U9 UI classes | `BoardUiLayoutTest`, `BoardUiSemanticsTest`, `BoardUiRefreshTest` | 24 | 24 | 0 | 0 |

The one server skip is the existing metro-layout MILP case (`pulp`/`highspy` not installed). It is not a board test.

Catalogue: `catalogue agrees: 2612 stations, 2612 names, 2612 coordinates`.

No coverage report was required. There is no line-coverage floor.

## Performance and deferred U2 checks

`pnpm --dir apps/local-timetable/server bench:board` on 2026-12-22, synthetic timetable 14,523 schedules, 31.3 MB:

| Statement | Station | Median (ms) | p95 (ms) | Statements run |
|---|---|---|---|---|
| departures, no limit | BUS | 57.0 | 68.8 | 12 |
| departures, limit=10 | BUS | 41.6 | 55.0 | 12 |
| departures, no limit | TYP | 17.6 | 19.4 | 12 |
| legacy (crs only) | BUS | 80.8 | 96.9 | 11 |

NFR1.1 MET, NFR1.2 MET. `statements.test.ts` asserts at most four `readBoardData` statements.

Same-file baseline against the pre-U2 server at `be69ad5`:

- Legacy `/board?crs=BUS`: old median 64.01 / p95 110.62; new median 31.86 / p95 65.68. NFR1.7 MET.
- `/service?guid=bus-0`: old median 5.03 / p95 7.86; new median 1.80 / p95 2.19. NFR1.8 MET.

NFR10.1: 300-call fixture, no-limit body 93,294 bytes / 200 rows; `limit=10` body 4,824 bytes / 10 rows; ratio 0.0517. MET.

NFR10.4: 120 station calls, 2,000 vs 4,000 non-calling schedules; medians 7.53 ms and 7.16 ms; change 4.9%. MET.

NFR1.9 arithmetic: 2 requests/s × 57.0 ms = 0.114 of one core (budget 0.3); typical 2 × 17.6 ms = 0.035 (budget 0.06). MET.

U3 NFR1.1: 613-train projection, default cap, median 1.965 ms over 30 runs. MET.

U5 NFR1.5: `NFR1.5 map-plus-phrase medianMs=0`. MET (budget 50 ms).

U6 NFR1.6: `NFR1.6 cache read-plus-project median ms=3`. MET (budget 50 ms).

## Emulator record

NFR1 warm-tap record remains the U6 one-off on AVD `ukrail_pixel8pro_api35`, API 35: warm taps 156 / 32 / 39 / 29 / 41 ms, median 39 ms (budget 1000).

Density recount on the same AVD, 2026-12-22, current debug APK, APS Departures, first view without scrolling: **10** fully visible rows. Screenshot: `emulator-aps-board.png`. D9 pass line (at least 3) MET. U6 had noted 8 rows on the earlier first page.

## Failures

None in the executed commands.

## Target Verification Matrix

| Target ID | Source | Expected | Actual | Evidence | Owning Stage | Verdict |
|---|---|---|---|---|---|---|
| NFR1 | requirements.md | Warm tap-to-board median ≤ 1000 ms; ≥ 5 warm taps recorded once | Median 39 ms | U6 code-summary.md NFR1 record | build-and-test | Met |
| NFR2 | requirements.md | One phrase per row; status not colour alone | Phrase and contrast tests green | Full Android suites | build-and-test | Met |
| NFR3 | requirements.md | Last good board kept; search works offline | Reliability suites green | Server + Android suites | build-and-test | Met |
| NFR4 | requirements.md | Backward compatible; mirrored types updated together | Compatibility tests green | Server, web, Android suites | build-and-test | Met |
| NFR5 | requirements.md | Reader never writes SQLite; no `schedule_poc` import; cache outside Room | Hash tests green; grep finds only comments | Server tests; `rg schedule_poc` | build-and-test | Met |
| NFR6 | requirements.md | Suites and type-checks green; catalogue agrees; CI workflow present; `.editorconfig`; secret scanning on | All local suites green; catalogue agrees; workflows present; scanning enabled | This file; `gh api` | build-and-test | Met |
| NFR7 | requirements.md | No new side-effect endpoint; no new secrets; location stays on device | Security tests and dep diff green | Suites; package.json unchanged vs origin/main | build-and-test | Met |
| NFR8 | requirements.md | Debug-only timings | Recorder tests green | Android domain tests | build-and-test | Met |
| NFR9 | requirements.md + stories D9 | At least 3 full rows; count noted; platform fallback; no ticket chrome | 10 visible APS rows; mapper and chrome tests green | emulator-aps-board.png; Android suites | build-and-test | Met |
| NFR10 | requirements.md | Windowed busy-station request need not return the whole day | `limit=10` body is 5.17% of the capped 200-row body | deferred-checks.mjs | build-and-test | Met |
| U2-NFR1.1 | u2 performance-requirements.md | BUS median ≤ 60 ms, p95 ≤ 150 ms | 57.0 / 68.8 | bench:board 2026-12-22 | build-and-test | Met |
| U2-NFR1.2 | u2 performance-requirements.md | TYP p95 ≤ 30 ms | 19.4 | bench:board | build-and-test | Met |
| U2-NFR1.3 | u2 performance-requirements.md | ≤ 4 statements after station check + generation lookup; query-count test | readBoardData ≤ 4; e2e prepare count 12 including schema checks | statements.test.ts; bench | build-and-test | Met |
| U2-NFR1.4 | u2 performance-requirements.md | Known-station set once per generation | knownStations tests green | server suite | build-and-test | Met |
| U2-NFR1.5 | u2 performance-requirements.md | Memo only if NFR1.1 missed | NFR1.1 met; memo not built | this report | build-and-test | Met |
| U2-NFR1.6 | u2 performance-requirements.md | Settings read at start-up | Tests and review of request path | server suite | build-and-test | Met |
| U2-NFR1.7 | u2 performance-requirements.md | Legacy median and p95 no more than today | New 31.86 / 65.68 vs old 64.01 / 110.62 | baseline-compare.mjs | build-and-test | Met |
| U2-NFR1.8 | u2 performance-requirements.md | `/service` no slower; reads one service's updates | New 1.80 / 2.19 vs old 5.03 / 7.86; `buildServiceDetailAnswer` uses `readUpdates` for one guid | baseline-compare.mjs; trainViews.ts | build-and-test | Met |
| U2-NFR1.9 | u2 scalability-requirements.md | ≤ 0.3 core busy, ≤ 0.06 typical at 2 req/s | 0.114 and 0.035 | arithmetic from bench | build-and-test | Met |
| U2-NFR10.1 | u2 performance-requirements.md | limit=10 body ≤ 1/5 of no-limit body on 300-call fixture | ratio 0.0517 | deferred-checks.mjs | build-and-test | Met |
| U2-NFR10.2 | u2 performance-requirements.md | ≤ 200 rows | Ceiling tests green | server suite | build-and-test | Met |
| U2-NFR10.3 | u2 performance-requirements.md | Candidate query bound to station and three dates | statements tests green | server suite | build-and-test | Met |
| U2-NFR10.4 | u2 scalability-requirements.md | Doubling non-calling schedules changes time ≤ 20% | 4.9% | deferred-checks.mjs | build-and-test | Met |
| U2-NFR10.5 | u2 scalability-requirements.md | Candidate result released after the request | statements path holds no post-answer cache | code review | build-and-test | Met |
| U2-NFR10.6 | u2 scalability-requirements.md | Read-only connection; snapshot read; writer tests green | Concurrency tests green | server suite | build-and-test | Met |
| U2-NFR3.1–3.8 | u2 reliability-requirements.md | 503/400/cutover/reload/old schema/writer/500 handle | Reliability tests green | server suite | build-and-test | Met |
| U2-NFR5.2–5.4 | u2 reliability-requirements.md | Reader does not write; no schedule_poc; only run-date writes | Hash tests; grep | server suite | build-and-test | Met |
| U2-NFR4.4–4.6 | u2 reliability-requirements.md | Legacy characterisation; `/service`; web stays green | Characterisation and web suites green | server + web suites | build-and-test | Met |
| U2-NFR7.1–7.8 | u2 security-requirements.md | Bound params; validation; ceiling; GET reader; error bodies; no personal data; no new secret | Hostile-input and HTTP tests green; package.json unchanged | server suite | build-and-test | Met |
| U2-NFR8.1–8.5 | u2 observability-requirements.md | Cutover warning; no per-request board log; 503 reason; bench table in this report | logSilence tests; this file's bench table | server suite | build-and-test | Met |
| U3-NFR1.1 | u3 performance-requirements.md | 613-train projection median < 50 ms over 30 runs | 1.965 ms | timed Node run | build-and-test | Met |
| U3-NFR1.2 | u3 performance-requirements.md | One board fetch path | Controller tests green | web suite (Happy DOM) | build-and-test | Met |
| U3-NFR4.1 | u3 performance-requirements.md | Web `/board` omits mode/after/before/limit | apiClient tests green | web suite | build-and-test | Met |
| U3-NFR10.1 | u3 performance-requirements.md | No web windowing | WebScreen unchanged | U3 code-summary | build-and-test | Met |
| U3-NFR4.2 | u3 performance-requirements.md | fe test and typecheck pass | 156 pass; typecheck 0 | web commands | build-and-test | Met |
| U3-NFR7.1–7.6 | u3 security-requirements.md | Additive decode; legacy query; no personal data; no new dep; cancelled row no `/service`; text paint | Tests green; no `innerHTML` in `fe/src` | web suite; grep | build-and-test | Met |
| U4 security/tech | u4 nfr-requirements | Timing allow-list; no location on requests; decode; no new runtime dep beyond later units; cancelled guid refused | Foundation tests green | Android suites | build-and-test | Met |
| U5-NFR1.1–1.7 | u5 performance-requirements.md | Placeholders; first rows; other-mode; 5 s copy; map harness; refresh; debug timing | Session/VM tests green; harness 0 ms | Android suites | build-and-test | Met |
| U5-NFR3.1–3.2 | u5 performance-requirements.md | Last good board; first-load error panes | Session tests green | Android suites | build-and-test | Met |
| U5-NFR9.1–9.2 | u5 performance-requirements.md | Platform on every row; no ticket chrome; visible count noted | Mapper tests green; count 10 | Android suites; emulator screenshot | build-and-test | Met |
| U5-NFR10.1 | u5 performance-requirements.md | Default request has no window | Request tests green | Android suites | build-and-test | Met |
| U5 security | u5 security-requirements.md | Location stays on device; map URL; no new secret | Privacy and sheet tests green | Android suites | build-and-test | Met |
| U6-NFR1.1–1.7 | u6 performance-requirements.md | Cache first paint; warm median; 15 s poll; in-flight; return refresh; cache harness; delayed write | VM tests green; harness 3 ms; warm median 39 ms | Android suites; U6 record | build-and-test | Met |
| U6-NFR3.1–3.4 | u6 performance-requirements.md | Stale last board; cache miss; minute reproject | Session and cache tests green | Android suites | build-and-test | Met |
| U6-NFR9.1 | u6 performance-requirements.md | Pill in header; visible count noted | Header visible on emulator; count 10 | emulator-aps-board.png | build-and-test | Met |
| U6-NFR10.1 | u6 performance-requirements.md | Poll/refresh send no window | Request tests green | Android suites | build-and-test | Met |
| U6 security | u6 security-requirements.md | Cache C12 keys only; private files; no schedule_poc | Cache tests green | Android suites | build-and-test | Met |
| COV-FLOOR | Testing Contract / team posture | No line-coverage gate | Suites green | this file | build-and-test | Met |
| CI-BEFORE-MERGE | Testing Contract | Run selected tests in CI before merge | Plan runs no CI Pipeline | aidlc-state.md `ci-pipeline` SKIP | ci-pipeline | N/A |
| LIVE-SCHED | team posture | pytest only when live-sched changes | Package unchanged this release | git paths | build-and-test | Met |

## Readiness from results

All executed commands passed. Every applicable target is Met. CI-BEFORE-MERGE is N/A.
