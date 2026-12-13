# Requirements Analysis — Clarifying Questions

Release 0.5 "Stations & boards". Inputs: the Confluence pages (Release 0.5 parent, Feature breakdown, Station boards UX deep dive, Jira epics), the code knowledge base, and the approved team practices. The Confluence pages already settle the big decisions (reshape the existing Station Detail screen into the board; keep the existing route; Android app is the target). The questions below cover only what those pages leave open or what the code scan changed.

## Question 1: Optional pieces

The Confluence breakdown marks some items optional, thin or best-effort. Which of these ship in 0.5? (select all that apply)

A. A next-departure peek on the closest card in the Nearby list
B. A dismissible chip on the board for disruption affecting this station
C. A pin (star) for favourite stations, and the "Toward ★" filter chip that uses it (the filter only works if a favourites list exists)
D. A calling hint on each row ("via …") and an expand-row view with the full calling points (Track and Alert buttons stay as stubs)
E. None of these; ship only the core board, mode switch, time filter, earlier strip, freshness and "You're here"
X. Other (please specify)

[Answer]:A, B, C, D

## Question 2: Server changes

The plan keeps the work in the Android app and touches the server only if fields are missing. The code scan found that the server's board endpoint returns every West Midlands Trains service calling at the station for the whole day, and that it can include operational stops that are not public calls. How much server change does 0.5 include?

A. None. Android only; live with the whole-day payload and filter on the phone
B. Small correctness fixes only: leave out non-public (operational or pass-through) stops and make sure the fields the new board needs are returned. No new parameters
C. B plus a time window and row limit on the board endpoint, so busy stations send less data
X. Other (please specify)

[Answer]:C + do allow scroll back to see trains already departed

## Question 3: Web screen

The web screen (the browser board in `apps/local-timetable/fe`) has its own copy of the board logic. Does 0.5 touch it?

A. No. Android only; the web screen is unchanged
B. Android first, and the web screen gets the same board improvements (cancelled rows stay listed, upcoming-only filter) so the two stay in step
X. Other (please specify)

[Answer]:B

## Question 4: "You're here" distance

The Confluence pages say the "You're here" label shows when your location is within roughly 200 to 300 metres of the station. Pick the cut-off.

A. 200 m
B. 250 m
C. 300 m
X. Other (please specify)

[Answer]:A

## Question 5: Stations with no timetable data

Only about 7% of the 2,612 catalogue stations have any West Midlands Trains services in the loaded timetable, so most station boards will be empty. What should the board and station lists do?

A. Show an honest empty board with a clear message ("No services in our timetable data for this station; coverage is West Midlands Trains only"). Station lists are unchanged
B. Same message, and also mark stations with no data in Nearby and Search results
C. Hide stations with no data from Nearby; keep them searchable by name
X. Other (please specify)

[Answer]:A, future versions will expand TOC covered

## Question 6: Station catalogue data fixes

The scan found two data problems: Burnham-on-Crouch (BUU) has a longitude about 100 km out (the same wrong value is in the server's geo file), and six station names have trailing spaces. Does 0.5 fix them?

A. Fix both: correct the coordinates in the catalogue and the geo file, and trim names when loading
B. Only trim names when loading; leave the coordinates
C. Leave both; record them as known issues
X. Other (please specify)

[Answer]:B

## Question 7: How many rows does the board show?

The Station Detail screen today shows only the first 4 rows. The new board is meant to show 3 to 6 dense rows without scrolling, with the rest reachable by scrolling. What should "All" show?

A. Every upcoming service for the rest of the day, scrollable, with earlier services in a collapsed "Earlier today" strip
B. The next 20 upcoming services with a "Show more" control, plus the "Earlier today" strip
C. The next 10 upcoming services with a "Show more" control, plus the "Earlier today" strip
X. Other (please specify)

[Answer]:C , can there also be a filter for a station the trains pass through or to?

## Question 8: How do we prove the acceptance criteria?

The Confluence acceptance criteria include things unit tests cannot show well: a warm board opens in under one second, TalkBack reads one row as one phrase, and the platform shows on most soon-to-depart rows. Android instrumented tests are switched off today.

A. Unit tests for the projection, status and the TalkBack phrase, plus a short manual device checklist (recorded in the test report) for open speed, TalkBack and layout
B. A, and also add Compose UI tests (instrumented) for the board screen
C. Unit tests only; no manual checklist
X. Other (please specify)

[Answer]:X give me C also can the key load time be logged in emulator so timings can be checked?

# Follow-up questions

Your answers added three things that need pinning down before I write requirements: scrolling back to trains that have already left, a filter for a station the train goes through or to, and logging load times.

## Follow-up 1: How far back can you scroll?

You asked for scroll-back to trains already departed (Question 2, with Question 7's "Earlier today" strip). How far back should it go?

A. All the way back to the first service of the current service day
B. The last 60 minutes of departures, with a "Show earlier" control that loads another 60 minutes each time
C. The last 2 hours only, then stop
X. Other (please specify)

[Answer]: B

## Follow-up 2: How does the "calling at" filter work?

You asked for a filter by a station the train passes through or goes to (Question 7). The server board endpoint already accepts a second station and returns trains that call at the board's station and then at that one (this includes trains that end there). The "Toward ★" chip from Question 1 does the same for your favourite stations. How should the new filter behave?

A. One extra chip, "Calling at…", that opens station search; pick any station and the list shows only trains that call at it after this station. The "Toward ★" chip stays as a shortcut for favourites
B. Replace the "Toward ★" chip with the "Calling at…" chip; favourites appear as quick picks inside the station search
C. Only trains that end at the chosen station ("Going to"), not ones that pass through
X. Other (please specify)

[Answer]: A

## Follow-up 3: What load-time logging do you want?

You asked for key load times to be logged in the emulator. Which timings, and where?

A. In debug builds only, log to Logcat with a single tag (for example `BoardTiming`): time from tapping a station to the first board on screen (warm and cold cache), board request time, and time from poll to refreshed screen. I'll record the numbers in the test report against the 1-second goal
B. As A, plus show the last load time on the board's refresh line in debug builds
C. Only the time from tapping a station to the first board on screen
X. Other (please specify)

[Answer]: B

# Review follow-up questions

These come from the product lead's review of the first draft of the requirements. Before asking, I checked the code: a favourites store already exists (an on-device set of station codes with add, remove and toggle, and an existing use case that already loads next-hour direct services from a station to each favourite). The board has no cache today (the board mapper hard-codes "not from cache").

## Review 1: What happens at midnight?

The server sorts board rows by minutes since midnight and has no after-midnight handling. The loaded timetable is one service day that includes trains running past 00:00. At 23:50, should "Next 60 min" include 00:10 trains? At 00:20, should "Earlier today" show 23:xx departures?

A. Rolling window: "Next 60 min", "Earlier today" and "Show earlier" are always relative to the current London time and cross midnight freely. The board ends where the loaded timetable ends, and scroll-back stops at the start of the loaded timetable (Recommended)
B. Calendar day: at 00:00 the board switches to the new date. "Earlier today" shows only departures since 00:00, and "Next 60 min" stops at 23:59
C. Service day: the day runs until 04:00, so trains after midnight belong to the previous day until then
X. Other (please specify)

[Answer]: C, make that time configurable at build time

## Review 2: What does each mode show for trains that start or end here?

Today the departures board includes trains that end at the station (it shows their arrival time). Arrivals mode needs the origin instead of the destination.

A. Strict: Departures lists trains that leave this station (including ones that start here), with the destination and departure time. Arrivals lists trains that arrive here (including ones that end here), with the origin and arrival time. A train that starts here is not in Arrivals, and a train that ends here is not in Departures (Recommended)
B. Both modes list every train that calls here. Each shows the time that applies in that mode, and a train that starts or ends here is marked "starts here" or "terminates here"
X. Other (please specify)

[Answer]: A

## Review 3: Board cache for the Cached and Stale states

The Confluence plan says a board cache exists, but the code has none. The requirements use a "Cached" state and an offline last-good board.

A. Add a small on-device cache that keeps the last good board per station, so a cold start or no network shows the last board with its age
B. Keep the last good board in memory only: it survives leaving and returning to the screen but not an app restart
C. No cache. Drop the "Cached" state; on a failed refresh the board already on screen stays and is marked "Stale"
X. Other (please specify)

[Answer]:A

## Review 4: How do we sign off the speed target?

You chose unit tests only and asked for load times to be logged. The review points out that nothing yet says who judges the under-1-second target.

A. Record the `BoardTiming` numbers once, on the emulator, in the test report before release. Pass line: median time from tapping a station to the first board is 1 second or less with a warm board (the same station opened again), with the cold-start number recorded for information
B. Logging only; no recorded numbers and no pass line
X. Other (please specify)

[Answer]:A

## Review 5: Web screen scope

You chose that the web screen gets the same board improvements. The review notes it is not clear whether that includes the new window and row-limit options.

A. Only the behaviour fixes: cancelled rows stay listed and only upcoming services show by default. The web screen does not use the window and limit
B. Also use the window and limit (next 10 plus "Show more", and scroll-back) on the web screen
X. Other (please specify)

[Answer]:A

## Review 6: Rules I propose for the smaller review points

Please accept these, or tell me which to change.

- **Empty states (three).** No data: "No services in our timetable data for this station; coverage is West Midlands Trains only." No more today: "No more services today." Filter with no match: "No trains match this filter" with a control to clear it.
- **Platform and rows.** The platform shows whenever the data has one and "—" otherwise. The "most rows" wording is dropped. The density target is 3 to 6 rows visible without scrolling on a typical phone.
- **Favourites.** The pin star uses the existing favourites store (a set of station codes, so several favourites). `Toward ★` shows trains that call at any favourite after this station, by asking the server once per favourite and merging the results, as the existing favourite-departures use case already does.
- **Calling at.** `Calling at…` matches public calls only (not pass-through points). Cancelled rows have no service identity, so they cannot be expanded and `Track train` is disabled for them; they still match a `Calling at…` filter when the server can tell.
- **Counting and filters.** Cancelled services count toward the next 10. `Show more` and the `Earlier today` strip also work under `Toward ★` and `Calling at…`. `Next 60 min` shows everything in the window with no row cap.
- **Refresh keeps your place.** The 15-second refresh keeps your `Show more` depth, expanded rows, the earlier strip state and scroll position.
- **Freshness states.** The refresh interval is 15 seconds, give or take 3. `Live` means the last successful refresh is 90 seconds old or less. `Stale` means it is older than 90 seconds, or a refresh failed and the board on screen is the last good one. `Cached` (only if you chose a cache above) means the board shown came from the cache and no live refresh has succeeded yet.
- **You're here.** The label shows for the closest station within 200 m, only when the location fix is accurate to 100 m or better. If two stations are inside 200 m, only the closest gets it. The next-departure peek is left out if the request fails or the station has no data.
- **Names.** Names are trimmed in the Android catalogue when it loads. The three-way agreement test compares station codes, trimmed names and coordinates (within 0.01 degrees).
- **Design choices fixed now.** On-time is cyan, delayed is amber, cancelled is magenta. Station information opens in a bottom sheet from an overflow menu. The `Alert` action is shown disabled with the label "Coming soon".

A. Accept all of these
B. Accept with changes (tell me which)
X. Other (please specify)

[Answer]:A
