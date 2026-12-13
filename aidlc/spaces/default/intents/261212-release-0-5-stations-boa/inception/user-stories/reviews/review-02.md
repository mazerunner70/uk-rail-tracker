## Review

**Verdict:** READY

**Reviewer:** aidlc-product-lead-agent

**Iteration:** 1

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | inception/user-stories/stories.md > AC2.1.7, AC2.1.3 | AC2.1.7 now says the freshness state follows AC2.1.3 (a gap under 90 s is still Live, over 90 s is Stale). The contradiction with FR3.2 is gone. | None. | Resolved |
| R-02 | Major | inception/user-stories/stories.md > D6, AC3.6.5, AC3.5.3 | D6 and AC3.6.5 now fix one request per favourite, at most 5 per refresh, and say the comma list is not used. This matches FR5.3 and AC3.5.3. | None. | Resolved |
| R-03 | Major | inception/user-stories/stories.md > D14, glossary "Effective time", AC5.2.1, AC5.2.4 | D14 sets the paging key to effective time, and AC5.2.1 asserts `after` inclusive and `before` exclusive on it. AC5.2.4 is a `[C]` `[F]` delayed-train and early-train case with no loss and no duplicate. AC3.2.2 cross-references it. | None. | Resolved |
| R-04 | Major | inception/user-stories/stories.md > D15, AC3.4.8, AC5.3.2 | D15 records the accepted inexactness. AC3.4.8 now says the fixture records the expected values, including the known divergence, and AC5.3.2 and AC5.9.1 agree. The two ACs no longer conflict. | None. | Resolved |
| R-05 | Major | inception/user-stories/stories.md > US5.9, US5.4, Jira blocks list | The shared fixture is its own Task, US5.9, with the block list US5.2, US5.3, US5.4, US5.8, US1.2, US3.1, US3.2 and US3.4. The consuming stories list it in their Dependencies lines. SCRUM-35 blocks SCRUM-28, 29, 30, 34, 11, 17, 18 and 20, which is the same set. | None. | Resolved |
| R-06 | Major | inception/user-stories/stories.md > Dependencies lines vs Jira blocks | I checked each Task's header "blocks" list, each story's Dependencies line and the Jira link text against one another. They now agree. US1.4 and US3.2 name US5.3, US5.5 names US5.7, and US3.3, US3.6 and US4.2 name US5.8. The link count of 14 first-push plus 15 added gives 29, as stated. AC2.1.6 says each later story adds its own preserved-across-refresh case. | None. | Resolved |
| R-07 | Major | inception/user-stories/stories.md > D16, AC4.2.1, AC4.2.4; requirements.md > FR4.3 | The human ruled on this. FR4.3 is amended in the approved requirements (15 s refresh, 3-row limit). US4.2 now depends on US5.2 (limit), US5.8 (mode) and US5.3. | None. See R-20 for a residual wording point. | Resolved |
| R-08 | Minor | inception/user-stories/stories.md > D9, AC1.1.5 | D9 now says it reads NFR9 "3 to 6" as at least 3 with 6 as an expectation, and flags it for confirmation at the gate. This is the disposition the review asked for. | None. | Resolved |
| R-09 | Minor | inception/user-stories/stories.md > AC1.1.8, Shared behaviour 2 | AC1.1.8 is a `[U]` luminance-arithmetic check for 4.5:1 and the strip-width constant. | None. | Resolved |
| R-10 | Minor | inception/user-stories/stories.md > AC5.5.1, D10, US5.5 | The SQL ordering and search are named as a residual risk. The AC notes that FR9.1's "when loaded" becomes read time. US5.5 is sized M, and the CI part is split out as a dependency on US5.7. | None. | Resolved |
| R-11 | Minor | inception/user-stories/stories.md > AC2.2.1 | The saved copy is written only from a Departures, `All`, no-window, no-second-station, first-10-rows response. Filtered, Arrivals, deeper, strip and peek responses are never written. | None. | Resolved |
| R-12 | Minor | inception/user-stories/stories.md > AC1.2.1, AC1.2.4, AC3.1.2 | Line one and line two content are stated per field. The midnight-wrap threshold is more than 12 h, and the two examples are consistent with it. Arrivals ordering uses the scheduled arrival time. | None. | Resolved |
| R-13 | Minor | inception/user-stories/stories.md > AC1.2.7, D12 | The expectation is split by platform: Android earlier partition, web hidden. The fixture `scope` field carries each one. | None. | Resolved |
| R-14 | Minor | inception/user-stories/stories.md > D17, AC3.1.8, AC3.7.6 | D17 rules on mode switching with `Next 60 min`, on strip state, and on return from `Track train`. AC3.1.8 and AC3.7.6 each carry a `[U]` case. | None. | Resolved |
| R-15 | Minor | inception/user-stories/stories.md > D18, AC3.2.5, AC1.3.5 | D18 sets the cut line: the pin star slot is hidden and the `Toward ★` chip is not rendered if US3.5 or US3.6 is cut. Strings are asserted in the Should stories. AC3.2.5 is conditional on US3.6. | None. | Resolved |
| R-16 | Minor | inception/user-stories/stories.md > Size summary, US5.2, US5.8 | The human accepted 26 stories, and US5.2 was split into US5.2 and US5.8. The size summary explains the count. | None. | Resolved |
| R-17 | Minor | inception/user-stories/stories.md > US3.2, AC5.3.1 | US3.2 now names P2 with a note that P1 is served too. AC5.3.1 is phrased as assertions the domain tests make. | None. | Resolved |
| R-18 | Minor | inception/user-stories/stories.md > AC1.4.8, Carried to later stages | AC1.4.8 adds the Search-offline `[U]` case. The five carried items are recorded, and the cut line is added as item 5. | None. | Resolved |
| R-19 | Minor | inception/user-stories/stories.md > Jira tracking intro | The text says "all 29 issues carry the Fix Version". The table lists 31 issues: 5 epics (SCRUM-5 to 9), 17 Stories and 9 Tasks (SCRUM-10 to 35). The "29" is the number of blocks links, so the two have been confused. | Change the issue count to 31, or say "29 blocks links" where that is meant. | New |
| R-20 | Minor | inception/user-stories/stories.md > AC4.2.1, AC4.2.2 | The peek request is limited to 3 rows, but AC4.2.1 does not say it is windowed to upcoming rows (`after`=now). AC4.2.2 says the peek is omitted "if every upcoming row is cancelled". With a 3-row limit, three cancelled or past rows could hide a later non-cancelled train. The result is an omitted peek that is wrong, not just empty. | State the request is windowed to effective time at or after now, and that the peek is omitted when all 3 returned rows are cancelled. Accept that the "next non-cancelled" departure may sit beyond the 3 rows. Add a `[U]` case. | New |
| R-21 | Minor | inception/user-stories/stories.md > AC4.2.4 | The 15 s refresh rule shares an AC with the request-failure rule. The failure case and the polling cadence are different pass/fail checks, and there is no test for "one request at a time" or for stopping the poll on leaving the screen. AC4.2.3 cancels the request but does not stop the timer. | Split the polling behaviour into its own AC. Test one-in-flight and that polling stops on leaving the screen. | New |
| R-22 | Minor | inception/user-stories/stories.md > US5.2 header, Size | The US5.2 Size field is "M to L" even after the split and the 5.8 and 5.9 extractions. It is still a range, and the spike outcome is not a pass/fail gate. | Pick a size after the spike, or state the sizing rule in Delivery Planning. | New |

### Summary

All 18 prior findings are resolved. The human rulings (D14 to D16, US5.9, US5.8, and the 26-story count) are reflected consistently, and the dependency lines and Jira links agree. Four new minor points remain: a wrong issue count (31, not 29), a peek-windowing ambiguity, a mixed AC in US4.2 and an unresolved size range. None blocks engineering, so the verdict is READY.
