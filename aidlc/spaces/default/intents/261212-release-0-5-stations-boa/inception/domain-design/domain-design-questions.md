# Domain Design — Questions

Release 0.5 "Stations & boards". Inputs: approved requirements (FR1 to FR10, NFR1 to NFR10), the 27 stories (decisions D1 to D22), the codebase map and the team practices. Answer each by writing a letter after `[Answer]:` (add words to qualify it). Recommended options are marked.

## What the code looks like today (so the options make sense)

- **Server** (`apps/local-timetable/server/src`): `/board` is built by `buildBoardAnswer` in `trainViews.ts`. It loads every stop of every service for the station (no window, no limit, no time filter). It uses the plain London calendar date, so there is no service-day cutover today. Board rows sort by plain minutes (no midnight wrap).
- **Android :domain**: two separate board projectors. `StationBoardProjector` feeds Home, Station Detail and the refresh worker; it takes the first N rows in server order (past trains included). `projectStationVBoard` feeds only the explore screen; it filters past trains and wraps at midnight. `server/src/stopTime.ts` and `fe/src/stopTime.ts` are identical copies.
- **Android :app**: the Station Detail screen loads the board once and has a manual refresh; there is no polling and no board cache. The board path ignores `forceRefresh`. Search returns a bare station code to its caller through `savedStateHandle` (the `Pick*` routes). `FavouritesStore` is an unordered string set. There is no shared clock; "now" is read in many places, some in the device zone. Room is version 2 with a destructive migration.

## Already settled by the stories, so not asked again

Server parameters `after` (inclusive), `before` (exclusive), `limit`, `mode` and additive `hasMore` flags on the effective time (D14, US5.2, US5.8); cutover default 04:00 from a server environment setting (D19); strict Departures and Arrivals modes; `Toward ★` makes one request per favourite, at most 5 (D6); saved copy valid only in the current service day, bad entry is a miss (D7); the Nearby peek is one request and not polled (D11, D16); station names are trimmed in the Android mapper (D10); web stays "must not break" (D20); the board cache is outside Room (FR3.6); a cancelled service with no calling points is left out of filtered results (US5.8).

## Q1. [Architect] How the server board code is organised

`buildBoardAnswer` is one large function in `trainViews.ts` next to the pair and service views. The release adds the window, limit, mode, paging flags, calling hint, cutover and service-day order to it.

A. A new `server/src/board/` folder with separate pieces: a service-day module (cutover, effective time, ordering key), a board query (reads rows, applies filter, window and limit) and a response shaper. `trainViews.ts` keeps pair and service detail and calls the new code (Recommended)
B. Extend `buildBoardAnswer` in place and add helper functions in the same file
C. Move the service-day logic into the existing `stopTime.ts` and share it with the web copy
X. Other (please specify)

[Answer]:A

## Q2. [Architect] How the window times are written on the wire

The stories fix the names and the validation cases (`2460`, `24:00` and `abc` are invalid). They do not fix what a valid value means after midnight. At 23:50 the user asks for "what is coming up", and a train at 00:10 must sort after 23:55.

A. Four-digit `HHMM` clock times, read in service-day order: any time before the cutover counts as later than the evening. The response also says which service day it answered (`serviceDate`), so the client can check the saved copy (Recommended)
B. `HHMM` plus an optional `date` parameter, so a client can ask for an exact service day
C. Minutes from the cutover (0 to 1,439) as a number, which is unambiguous but not human readable
X. Other (please specify)

[Answer]: A, built as one pure comparator `serviceDayKey(hhmm, cutover)` used for sorting, upcoming, the window and the strip. (The person asked whether a comparator could do this with less code. It can: the date is not part of the comparator, because every row on a board is in one service day. The server picks the day itself as `serviceDate(now, cutover)` and echoes it.) Confirmed: "Q2:A".

## Q3. [Architect] How the Android app learns the cutover

FR6.5 needs the server and the app to agree on the cutover. The server reads it from an environment setting; the app has no such setting.

A. The server returns its cutover (`HHMM`) in every board response. The app uses that value, and uses 04:00 only for a saved copy or an old response that lacks it (Recommended)
B. Both sides hard-code 04:00 as a named constant, and the shared fixture checks they match
C. The app has its own setting (build config) that must be kept equal to the server's by hand
X. Other (please specify)

[Answer]: A. The cutover is set only on the server and returned in each board response. (The person asked for a startup config call; the response field keeps config only on the server with no new route, no stale value and no extra storage. Confirmed: "Q3:A".)

## Q4. [Designer + Architect] Where the calling hint comes from

US3.8 shows "via …" or the next stops on line two when the data supports it. The board payload has `reachedCrs` and `nextCrs` (live tracking), but no list of onward calls. The server already loads every stop to build each row.

A. The server adds an additive field with the next up to 3 public calls after this station (Departures) or the last up to 3 before it (Arrivals). Clients show it as the hint and omit it if absent (Recommended)
B. The client fetches the service detail for each visible row (one extra request per row)
C. No hint on line two in this release; calling points appear only when a row is expanded
X. Other (please specify)

[Answer]: A

## Q5. [Architect] How the Android board domain is split

Two projectors exist today (see above), and the new screen needs strict modes, scheduled and expected times kept apart, service-day order, filters and an "Earlier" strip.

A. Write one new `BoardProjector` in `:domain` (using a shared `ServiceDay` and an injected London clock) for Station Detail and the Nearby peek. It replaces `StationBoardProjector`'s role there, while Home and the refresh worker keep the old call. The explore `StationVBoard` is not touched, but it is added to the shared fixture (Recommended)
B. Replace both old projectors with the new one and move Home, the worker and the explore screen onto it
C. Keep both old projectors and add a third, new one for Station Detail only
X. Other (please specify)

[Answer]: A, as restated after the person asked for an explanation of the two projectors: a new `BoardProjector` for Station Detail and the Nearby peek only; Home and the worker keep `StationBoardProjector` (AC5.3.3); the explore `StationVBoard` stays and is covered by the shared fixture. Confirmed: "Q5:A".

## Q6. [Architect] Who holds the board screen state and the 15-second refresh

Station Detail today has `StationDetailViewModel` with a one-shot load. The new screen needs refresh every 15 s while visible, the freshness state, a kept "Show more" depth, expanded rows, strip state, filter and mode, and a Nearby peek that must not move rows.

A. A pure state model in `:domain` (a `BoardSession` reducer: events in, state out, no clock or I/O inside), driven by a thin `StationBoardViewModel` that owns the timer (running only while the screen is started), the repository and the cache. Unit tests drive the reducer directly (Recommended)
B. Grow `StationDetailViewModel` and keep the logic inside it
C. Put the refresh loop in a separate `BoardController` class outside the ViewModel and let the ViewModel observe it
X. Other (please specify)

[Answer]:A

## Q7. [Architect] Where the board cache lives and how big it is

FR3.6 needs the last good board for recently opened stations, outside Room, with no location or personal data, bounded in size. D7 says a copy is valid only for the current service day, and a corrupt entry is a miss and is deleted.

A. One small JSON file per station in the app's private files folder, written atomically, keeping the 10 most recently opened stations (least recently used is removed). The file stores the raw server answer plus its fetch time, so it can be re-projected against the clock (Recommended)
B. A Preferences DataStore holding the same JSON per station under a key, keeping 10 entries
C. A second, separate Room database for boards
X. Other (please specify)

[Answer]:A

## Q8. [Quality] Which runner the board UI tests use (D21)

D21 puts UI tests in scope and leaves the runner to design. The team practice today is "unit tests only, no Robolectric or instrumented tests", so either choice amends the practices file. The tests must run in CI without a physical device.

A. JVM Compose UI tests with Robolectric in `app/src/test` (`createComposeRule`). Fast, no emulator in CI, and NFR1 stays the only on-device check. Cannot prove real font rendering or real TalkBack (Recommended)
B. Instrumented Compose tests in `androidTest` on a CI emulator. Closer to a real device, but slow, and it amends NFR1's "only on-device check" and adds an emulator job
C. A screenshot-comparison library on the JVM (for layout only), plus plain unit tests for semantics
X. Other (please specify)

[Answer]:A

## Decisions I will take unless you object (shown in `decisions.md` for the gate)

These follow the existing code patterns closely enough that I do not think they need a question. Say so at the gate if you want any changed.

1. **"Calling at…" picker** reuses the existing Search-as-picker pattern: a new `Pick…` route that returns the chosen station code through `savedStateHandle`. No change to the other pickers.
2. **Favourites become ordered** with a new ordered key in the same `FavouritesStore` DataStore, read once from the old set when the new key is absent (D6). The `CommuteFavouritesAccess` interface is unchanged.
3. **Disruption chip** reuses `DeriveBoardDisruption`, given a new overload that takes the loaded board rows. Home keeps the old overload.
4. **Clock** is one injectable London clock in `:domain` (`java.time.Clock` with `Europe/London`) used by the new code only. Existing `System.currentTimeMillis()` callers are not migrated.
5. **Shared fixture and contract** live in one new folder `apps/local-timetable/contract/board/` (golden responses, board cases, the 503 reason list). The Android build copies it in; the server and web tests read it directly. The written contract is a KDD in `docs/kdd/`, glossary first (US5.1).
6. **Room** is not changed in this release (station names are trimmed in the mapper, the board cache and favourites are outside Room), so the destructive-migration risk is not triggered. The design records that any later change to the stations table must not touch the journey log table.
7. **Row identity** for lists and the Track train action is the service identity; a cancelled service has none, so its key is built from scheduled time, destination and platform (not expandable, per FR2.9).
8. **Web** gets no new server parameters (D20); it keeps its own projector and is covered by the shared fixture.

**Mode:** chat. Answers given 2026-12-13 (11:39 and 11:42 UTC): Q1 A, Q2 A (as a comparator), Q3 A, Q4 A, Q5 A, Q6 A, Q7 A, Q8 A. The eight "decisions I will take unless you object" stand.
