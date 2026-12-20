# Performance design: U5 `u5-board-first-page`

How the Station page meets first paint, first-load feedback, manual refresh, mapping cost and density. Requirements are in `../nfr-requirements/performance-requirements.md` and `../nfr-requirements/tech-stack-decisions.md`. Step order is in `../functional-design/functional-spec.md`. Timeouts, the 200-row ceiling and C7 are in `contract-summary.md`.

UI kind: scalability, reliability and observability design files are not produced. The patterns those categories need for this Unit are recorded here and in `logical-components.md`.

## First-paint path

Catalogue miss shows Station not found and sends no board request. Catalogue hit: reduce `Opened`, emit `LoadBoard` with `BoardRequest(crs, Departures)` and no window, and paint placeholders with a usable header in the same frame. Distance is a separate coroutine: a missing or delayed fix never holds placeholders or the first Rows pane (NFR1.1, NFR1.2).

```
open(crs) -> lookup
  miss  -> NotFound
  hit   -> reduce Opened -> LoadBoard(Departures)
           paint Loading placeholders
           start distance lookup (off path)
           start 5 s Tick job
```

When the first successful answer has upcoming rows, map those rows and stop. The other-mode ask is not on that path (NFR1.2).

## Empty first answer

When the first answer has no upcoming rows, Functional Design applies the empty-train and paging-flag rules, then may issue one other-mode default request. NFR1.3 keeps Loading up until that other-mode ask finishes, and allows at most two board requests on first open. NoData is never shown from a failure (NFR3.2).

## Patterns

| Pattern | Design |
|---|---|
| Off-path location | `LocationProvider` read runs beside the first board ask. Header distance fills when a fix arrives. No fix: CRS only, never `0 m`. |
| Single in-flight request | Refresh and Try again are ignored while a board request is in flight. No 15 s poll in U5 (NFR1.6). |
| Last good board | Refresh failure with a good board keeps the rows. No automatic retry (`contract-summary.md` Q6 A). |
| Pure mapping | `BoardProjector` then row mapping and `RowPhraseBuilder` do no I/O. The 200-row map-plus-phrase budget is 50 ms median (NFR1.5). |
| Ceiling | Default request sends no `after`, `before` or `limit`. `ceilingCut` is accepted. Rows the projector returns are listed (NFR10.1). |
| Timing | Debug `tap_to_first_board` when the first content or message pane appears. Release writes nothing (NFR1.7). |

## Design points

| ID | Solution |
|---|---|
| NFR1.1 | Loading placeholders and the header are shown as soon as the catalogue hit is known. Location is not awaited. |
| NFR1.2 | Upcoming rows paint from the active-mode projection. Distance and any other-mode ask wait. |
| NFR1.3 | Empty first answers follow Functional Design's other-mode rule. Loading stays until that extra ask, if issued, finishes. First open makes at most two board requests. |
| NFR1.4 | The view model owns the 5 s timer and emits `Tick` with the injected clock. The reducer only changes copy when `stillLoading` applies. Under 5 s the slot stays "Loading". |
| NFR1.5 | Timed harness maps a synthetic 200-row list 30 times and records the median in the Unit test notes. |
| NFR1.6 | One `LoadBoard` per refresh. In-flight ignore. No repeating timer. |
| NFR1.7 | View model records `tap_to_first_board` once per Station visit when the first pane leaves Loading for content or a message. U4 recorder `enabled` stays bound to the debug build. |
| NFR3.1 | Refresh failure with `hasGoodBoard` keeps the last projection. |
| NFR3.2 | First-load non-503 failure is FirstLoadError. 503 reasons are NotReady. Neither is NoData. |
| NFR9.1 | Row mapping uses U4 `platformDisplay`, which is "—" when the platform is unknown. |
| NFR9.2 | First view is header plus rows. Forbidden chrome tokens stay out of strings. Visible 3-to-6 count is noted with the later NFR1 emulator record. |
| NFR10.1 | List every upcoming row from the default answer. Do not drop rows to hide `ceilingCut`. |
| NFR10.2 | Open asks Departures with no window. Other-mode check and Show other mode ask the other mode. Refresh and Try again ask the session's current mode, still with no window. U7 adds the planner. |
| NFR6.1 | Reducer and phrase builder in `:domain`. View model, screen and design system in `:app`. |
| NFR6.3 | Time arrives on events. Tests inject a fixed London clock. |
| NFR6.4 | Existing OkHttp timeouts; no retry. |
| NFR6.5 | Existing location provider; distance on device. |

## Budgets

| Budget | Target | Where measured |
|---|---|---|
| First-load copy | "Still loading…" at or after 5 s | View-model test of the Tick job |
| Map plus phrase | 50 ms median, 200 rows, 30 runs | Timed unit harness |
| Warm tap median | 1 s, after saved copy | U6 one-off emulator record |

## Patterns not used

No board cache, no 15-second poll, no window, no retry with backoff, no circuit breaker. Those belong to U6, U7, or the existing client contract.
