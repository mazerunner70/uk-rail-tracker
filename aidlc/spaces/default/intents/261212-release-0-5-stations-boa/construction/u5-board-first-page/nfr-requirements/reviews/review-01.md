## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-20T17:26:31Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/performance-requirements.md > NFR1.3 | NFR1.3 requires an other-mode board call whenever the first answer has no upcoming rows, and keeps Loading up until that ask finishes. Functional Design only asks the other mode when the active-mode answer has no trains and `earlierCount`, `hasMoreBefore` and `hasMoreAfter` are all clear; when any of those flags is set the pane is NoMoreToday and that empty-train rule does not ask the other mode. A first answer that has trains but none upcoming is also covered by NFR1.3 and is not named in the empty-train rule. The first-open request count and pane path cannot be built from these two texts together. | Align NFR1.3 with one first-open rule: either always issue the other-mode request when there are no upcoming rows, or skip it when the empty-train paging flags are set, and state the matching Loading, NoMoreToday and request-count measures. | New |
| R-02 | Major | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/tech-stack-decisions.md > NFR10.2 | NFR10.2 says the Station page always sends `BoardRequest(crs, Departures)` with no window. NFR1.3 and the Functional Design other-mode and Show other mode paths send `BoardRequest(crs, Arrivals)`. Manual refresh after that mode change is not told which mode to use. Following NFR10.2 would reload Departures after the person asked for Arrivals. | Rewrite NFR10.2 so the open request is Departures with no window, and the other-mode check, Show other mode, Try again and refresh send the session's current mode with no window. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/performance-requirements.md > NFR1.4 | NFR1.4's how-verified cell is a session test of `Tick`. `BoardSession` is a pure reducer and does not own a clock, so that test never proves the view model emits `Tick` at or after 5 seconds of first load. | Add a view-model check that first-load copy stays "Loading" under 5 seconds and becomes "Still loading…" when a Tick is issued at or after 5 seconds. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/performance-requirements.md > NFR1.7 | NFR1.7 requires one allow-listed `tap_to_first_board` call and does not say which kind U5 passes. U4 `BoardTimingRecorder.recordTapToFirstBoard` requires `BoardTimingKind`. Requirements define warm as a running process plus a cached board, and this Unit has no saved copy, so every U5 sample is cold. | State that U5 records `tap_to_first_board` with `kind=cold`, and that warm samples wait for U6's saved copy. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/security-requirements.md > NFR7.1 | NFR7.1's measure only covers query strings on U5's default Departures requests. The other-mode Arrivals request, refresh after Show other mode, and Try again are also U5 `/board` calls and could send extra parameters without failing that measure. | Extend the NFR7.1 measure so every U5 `/board` request carries `crs` and `mode` only. | New |
| R-06 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/security-requirements.md > NFR3.1 | Security NFR3.1 folds a failed refresh keeping a good board together with a first-load failure never showing NoData, then points at performance NFR3.1 and NFR3.2. Performance splits those two cases under the same IDs. The shared IDs no longer name the same rule. | Keep NFR3.1 and NFR3.2 defined once in performance-requirements.md, and make the security row a reference to those two IDs without restating a combined rule. | New |
| R-07 | Minor | aidlc/spaces/default/intents/261212-release-0-5-stations-boa/construction/u5-board-first-page/nfr-requirements/security-requirements.md > NFR2.1 | NFR2.1's 4.5:1 check names cyan, amber, magenta and `NeonOnBackground`. Functional Design also draws Scheduled rows in `NeonMuted` `#8AA4C8` on the `#0B0F1A` canvas. A Scheduled status word could fail contrast while the named colours still pass. | Add `NeonMuted` on the canvas to the contrast check, or record why Scheduled is excluded. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| required-sections | PASS on security-requirements.md, performance-requirements.md and tech-stack-decisions.md | No template headings are required; the three Markdown outputs keep their own `##` headings. |
| upstream-coverage | PASS | Stage outputs cite the required upstream artifacts. |
| linter | N/A: security-requirements.md does not match `**/*.{ts,js}` | No TypeScript or JavaScript snippet in the reviewed Markdown. |
| type-check | N/A: security-requirements.md does not match `**/*.{ts,tsx}` | No TypeScript snippet to type-check. |
| traceability | PASS: no gaps, orphans, missing IDs or invalid targets | NFR2, NFR6, NFR1, NFR3, NFR4, NFR5, NFR7, NFR8, NFR9 and NFR10 each have OK rows to `NFRx.y` targets that exist in the three Markdown outputs. |

### Summary

U5's NFR set is mostly measurable and matches the U4 seams (`BoardRepository.board`, `BoardProjector.project`, `BoardTimingRecorder` allow-list). Two Major gaps remain: NFR1.3's other-mode first-open rule disagrees with Functional Design's empty-train flags, and NFR10.2's always-Departures request disagrees with the Arrivals paths. Those are rework risks for the human to weigh; they do not by themselves make the Unit unimplementable under the READY threshold of two Major findings.
