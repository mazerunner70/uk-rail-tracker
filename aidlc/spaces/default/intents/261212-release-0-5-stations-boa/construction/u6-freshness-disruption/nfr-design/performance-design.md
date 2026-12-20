# Performance design: U6 `u6-freshness-disruption`

How the board meets saved-copy first paint, the 1-second warm median, the 15-second poll, freshness age, last-good-board keep, and clock re-projection. Requirements are in `../nfr-requirements/performance-requirements.md` and `../nfr-requirements/tech-stack-decisions.md`. Step order is in `../functional-design/functional-spec.md`. Timeouts and C12 are in `contract-summary.md`.

UI kind: scalability, reliability and observability design files are not produced. The patterns those categories need for this Unit are recorded here and in `logical-components.md`.

## First-paint path

Catalogue miss stays U5 NotFound. Catalogue hit: reduce `Opened`, emit `ReadCache`, then either paint the saved copy as Cached or show Loading. The live `LoadBoard` starts at once in both cases. Cache write, chip derivation and location fill never hold that first paint (NFR1.1, NFR1.7).

```
open(crs) -> lookup
  miss  -> NotFound
  hit   -> reduce Opened -> ReadCache
           hit  -> paint Cached rows or empty pane from the copy
                   LoadBoard at once
           miss -> paint Loading
                   LoadBoard at once
           cache write and chip derivation after paint
```

A valid copy is re-projected against the current clock before it is listed, so a train that has left is not upcoming (NFR3.2).

## Poll and timers

The view model owns three jobs while the screen is started:

| Job | Cadence | Effect |
|---|---|---|
| Age tick | every 1 s | `Tick` updates pill age and the 90 s Live/Stale crossing |
| Re-project | at least every 60 s | project the last good answer against `now` |
| Poll | 15 s give or take 3 | `RefreshRequested` unless a load is in flight |

Hide stops all three at once. After 120 s hidden there are no repository calls (NFR1.3). Return within 15 s of the last refresh issues no immediate refresh; the poll timer restarts. Return after more than 15 s starts one refresh at once (NFR1.5). Manual refresh starts one refresh and restarts the poll timer.

U5's 5 s "Still loading…" tick stays the first-load case with no copy. After a board exists, `Tick` is the age job.

## Patterns

| Pattern | Design |
|---|---|
| Cache-aside paint | Read the saved copy first. Miss loads live. Live success writes the copy off the paint path. |
| Single in-flight request | Poll, refresh and Try again skip while a board request is in flight (NFR1.4). |
| Next poll is the retry | No automatic retry. A failed tick marks Stale; the next due tick retries (NFR1.4, C6). |
| Last good board | Refresh or not-ready failure keeps rows and shows Stale age (NFR3.1). |
| Atomic file cache | Write temp, then rename. A half write is never read as a copy (NFR3.4). |
| LRU bound | 10 Station files. Least recently opened is removed (NFR5.4). |
| Default request | Poll and refresh keep `BoardRequest(crs, Departures)` with no window (NFR10.1). |

## Design points

| ID | Solution |
|---|---|
| NFR1.1 | Suspending repository test: Cached board and one repository call before the repository finishes. No copy: Loading. |
| NFR1.2 | Warm setup: process already running, saved copy present for that Station, then at least 5 taps. Each timed first paint is the saved copy. Median ≤ 1000 ms from `BoardTiming`. Cold numbers informational. Record AVD, API level and Logcat. |
| NFR1.3 | Virtual time: poll in 12–18 s while started. After 120 s hidden, repository call count stays put. |
| NFR1.4 | In-flight skip. Failed tick → Stale. Next due tick issues a new request. No wait on a timetable load cycle. |
| NFR1.5 | Return after > 15 s: one refresh. Return within 15 s: no immediate refresh. Manual refresh: one request and timer restart. |
| NFR1.6 | Timed harness reads and projects a synthetic default-view answer of up to 200 trains, 30 runs, median under 50 ms. |
| NFR1.7 | Delayed cache write, delayed chip derivation, and delayed location lookup still leave first paint on the copy or the live answer. |
| NFR3.1 | Failed refresh keeps rows, Stale pill, age from last receipt or `fetchedAt`. |
| NFR3.2 | Copy paints Cached, then live replaces it. First live fail after a copy keeps rows and marks Stale. |
| NFR3.3 | After 60 s of ticks with no new answer, a past train leaves upcoming. |
| NFR3.4 | Corrupt, truncated, old-format or other-day file is deleted; live load still runs; no crash. |
| NFR9.1 | Pill in the header row. Subtitle ellipsises. Visible 3-to-6 row count noted with the NFR1 record. |
| NFR10.1 | Poll and refresh send no `after`, `before` or `limit`. |
| NFR6.1 | Freshness policy and disruption rule in `:domain`. Cache and timer in `:app`. |
| NFR6.3 | Time arrives on events. Tests inject a fixed London clock. |
| NFR6.4 | Existing OkHttp timeouts; next poll is the retry. |
| NFR6.9 | U4 `BoardTimingRecorder` writes through `BoardTimingSink`. The NFR1 median is one emulator run. |

## Budgets

| Budget | Target | Where measured |
|---|---|---|
| Warm tap median | 1 s, saved-copy first paint | One-off emulator record |
| Cache read plus project | 50 ms median, up to 200 trains, 30 runs | Timed unit harness |
| Poll interval | 15 s ± 3 s | Virtual-time view-model test |
| Stale crossing | 90 s Live; 90 s + 1 ms Stale | Freshness policy test |
| Hidden stop | no repository calls after 120 s | Virtual-time view-model test |

## Patterns not used

No circuit breaker, retry with backoff, second HTTP client, Room cache, or background poll. Show more and a window stay U7.
