**Collaborator:** aidlc-design-agent

## Contribution

Lens: user experience and persona fidelity. Findings are ordered by how likely a real user is to hit them. Where a point needs a new rule that the approved requirements do not state, I mark it **(clarifies FR/NFR x)** so the product lead can accept it as a clarification and not as a new requirement. Origin of every addition is this review of the drafts against the requirements.

### 1. Top findings (read these first)

1. **No story says what the user sees while a board is loading, or when the first load fails with no saved copy.** AC2.1.4 only covers "last good board stays". A first-ever open on a weak signal (Alex's main pain point) has no good board to keep. Without a rule, the empty-state messages of US1.4 can flash ("No more services today") while the request is still running, which is a false statement. See §3 (new AC1.4.6 to AC1.4.8).
2. **The acceptance criteria are not in Given/When/Then form.** `phases/inception.md` ("User stories follow Given/When/Then (BDD) format for acceptance criteria") and `team.md` ("Given/When/Then on Inception stories is the story format") both require it. The drafts use flat statements. Suggested conversion for the user-visible ACs is shown per story below; for Task stories (Epic 5) flat statements are acceptable only if the team rules agree.
3. **`Earlier today` is the wrong label across midnight, and the strip says "departed" in Arrivals mode.** At 00:20 the strip lists 23:xx trains, which a passenger calls "yesterday evening", and in Arrivals mode the trains have "arrived", not "departed" (AC3.3.2). See US3.3.
4. **MoSCoW contradiction.** AC3.2.1 (Must) lists `Toward ★`, and AC1.1.2 (Must) puts the pin star in the header, but Q4 answer A made `Toward ★` and the pin star Should Have (US3.4). If US3.4 is cut, the board would show a star that does nothing and a chip that is always disabled. Fix in US1.1 and US3.2.
5. **A saved board can be hours or a service day old, and will be painted first as if usable** (US2.2). Opening a station tomorrow morning would paint yesterday's trains, and "Upcoming" is recalculated against today's clock. The saved copy needs an age ceiling the user can rely on, and its freshness line must say how old it is.
6. **"On time" can be shown for a train with no live information.** AC1.2.1 offers `+N`, `On time` or `Cancelled` but not "no forecast yet". A scheduled-only train labelled "On time" in cyan overstates certainty. See US1.2.
7. **Row order can jump under the user's thumb.** AC3.1.4 orders by expected time if known. Every 15-second refresh can reorder rows as delays change, so a tap can land on a different train. See US2.1/US3.1.
8. **Switching to Arrivals while `Toward ★` or `Calling at…` is active is undefined** (AC3.1.6 disables the chips but does not say what happens to the active filter). See US3.1.
9. **The refresh button in the header (AC1.1.2) and the manual-refresh interaction have no acceptance criteria.**
10. **User-facing stories carry implementation words** ("projection", "payload", "projector", "mappers", "UI model", "service identity", "route", "FavouritesStore", "public calls", "second-station parameter"). Replacement wording is in §5.

### 2. Persona fit

**Overall:** Alex and Sam are credible and match the board's real context (standing, one hand, glance, patchy signal). Three adjustments:

- **P1 Alex, "Stories: Epics 1, 2, 3 (modes, filters, row depth) and 4"** contradicts the story file, where every Epic 3 story is assigned to P2 Sam. Either change the persona line to "Epics 1, 2 and 4, plus 'Show more' from Epic 3", or assign the row-depth part of US3.2 (`All` shows 10, "Show more") to Alex. Alex is the one who needs "next few trains", so the 10-row default is Alex's story.
- **Missing the most common real first experience.** Only about 7% of the 2,612 catalogue stations have data (requirements ground truth). A traveller outside the West Midlands (Alex's "occasional traveller" role) will open a station and get an empty board far more often than a board with trains. The persona table should say so under Context or Pain points ("Often opens a station outside West Midlands Trains coverage and needs to understand why there are no trains"), and US1.4 should be treated as a first-class path, not an edge case. Suggested addition to the Alex Pain points row: "An empty board with no explanation."
- **Add the physical context that shapes the layout.** Alex and Sam use one hand while standing or walking, in bright light. Put into the persona Context rows: "thumb reach, large text setting, glare". This justifies two ACs that are missing today: minimum touch target of 48 dp for the header icons, chips, pin star and dismiss controls, and text/status colours meeting 4.5:1 contrast on the dark canvas (cyan, amber and magenta each).
- **Dev (P3)** is fine as the voice for Jira Tasks. Suggest each Epic 5 story add one line "User outcome it enables" (for example US5.1: "Alex sees only trains that really stop here, and busy stations open fast"), so a Task is never read as value-free.
- Relationship line "Sam's extra needs sit on top of Alex's needs, never in front of them" is not met by the layout in AC1.1.2: mode control, four chips and the freshness line all sit above the first row, and an Earlier-today strip and a disruption chip can add two more lines. Keep the persona line, and make AC1.1.6 measure it (see US1.1).

### 3. Story-by-story suggestions

#### US1.1 Board-first layout

- **AC1.1.1** is route wording. Replace with: "Given I open a station from Nearby, Search or Home, When the screen opens, Then I see that station's board with its name at the top. There is one station screen for every entry."
- **AC1.1.2** header: "distance" must say what shows when there is no location: "distance is omitted (not '0 m') when the device has no good location fix". The header also needs the two station-info/pin controls described as controls the user can name: "pin star (outline when not pinned, filled when pinned)", "More (overflow) menu", "Refresh".
- **AC1.1.2 / US3.4 contradiction:** either mark "pin star" as "present from US3.4" or move the star to US3.4 entirely. Recommended: keep the star out of US1.1's AC and add to US3.4 "The header shows a pin star".
- **AC1.1.6** "3 to 6 rows" has no useful upper bound (a tall phone can show more). Replace with: "Given a station with at least 3 services in the shown list, When the board first appears on the emulator's default phone with no strip or chip expanded, Then at least 3 full rows are visible without scrolling." Keep the one-off count record.
- **New AC1.1.7 (touch and contrast)**: "Every tappable control on the board is at least 48 dp square, and status text and strip colours are readable on the dark canvas at 4.5:1 or better." (clarifies NFR2/NFR9; origin: persona context).
- **Consider (design hand-off)**: the freshness line could share a line with the mode control or sit in the header to give rows more room; not a story change.

#### US1.2 Dense rows

- **AC1.2.1** needs a real example for every state, because line one is dense and ambiguous. Proposed examples (Departures):
  - On time with a forecast: `18:42 → On time   Birmingham New Street   P4`
  - Delayed: `18:42 → 18:47 +5   Birmingham New Street   P4`
  - Cancelled: `18:42 → Cancelled   Birmingham New Street   —`
  - **No forecast yet**: `18:42 → —   Birmingham New Street   P4` and line two says "Scheduled".
  Add: "A train with no live forecast is never labelled 'On time'." (clarifies FR1.3/FR1.7.)
- **Line two duplicates line one.** AC1.2.1 puts delay words on line one (`+N`, `On time`, `Cancelled`) and "status" on line two. Both then say the same thing. Settle one reading in the story: line one = times and delay number, line two = operator and status word ("On time", "Delayed 5 min", "Cancelled", "Scheduled"). If the requirement text stays, say what line-two status adds (for example "Delayed", "Departing", "At platform").
- **Narrow screens and large text:** add "Given a long destination or a large text setting, Then the destination is shortened with an ellipsis, and the times, delay, platform and status are never cut off. A row stays at most two lines at the default text size." (Clarifies FR1.3, NFR9.)
- **AC1.2.4** colour: keep, and add contrast per US1.1 AC1.1.7.
- **AC1.2.5 "deactivated"** is not a passenger word. Replace: "A cancelled or withdrawn service stays in the list, shown as Cancelled with a magenta strip and a struck-through destination."
- **AC1.2.2 and AC1.2.6** are test statements about the projector, mapper and UI model. Keep them as verification lines under the user-visible AC. Suggested user-visible versions: "Given a delayed train, Then I see both the booked time and the expected time on its row." and "Given a train that was cancelled and whose time has passed, When I open the Earlier strip, Then it is still listed as Cancelled."
- **Early running** (expected earlier than booked) is not covered. Add "A train expected earlier than booked shows the expected time with `On time`" or define `-N`. Pick one; passengers do see early trains.

#### US1.3 One spoken phrase per row

- Keep AC1.3.1 to AC1.3.5. **AC1.3.6 says "all five cases"** but lists four (departure, arrivals, cancelled, no platform). Name the five: "delayed departure, on-time departure, arrival, cancelled, no platform" (or whichever five the team means).
- Add spoken text for on time and for "no forecast": "18:42 to Birmingham New Street, platform 4, on time", "…, platform 4, scheduled, no live time yet".
- **Beyond rows, add a short list of other spoken controls** (Alex "sometimes uses TalkBack"; Sam relies on chips). New AC1.3.7: "Each control is announced with its name and state: the mode control says which mode is selected; each chip says selected or not, and a disabled chip says why ('Toward favourites, unavailable: pin a station first'); the pin star says 'Pin <station>' or 'Remove <station> from pins'; an expandable row says collapsed or expanded." (clarifies NFR2.)
- **Auto-refresh must not talk.** New AC1.3.8: "A 15-second refresh does not interrupt TalkBack or move its focus. A change to Stale or back to Live is announced once." Without this, TalkBack users would be pulled out of the list every refresh.

#### US1.4 Honest empty states (and the missing loading/error states)

- **AC1.4.1 wording** (user terms): "I only have timetable data for West Midlands Trains, so there is no board for <station>. You can still search for another station." with a **Search stations** action. Hide the mode control, filter chips and freshness line in this state (a "Live · Updated 3 s ago" line on a board with no data is misleading) or show them disabled; pick one in design, but never show `Live`.
- **AC1.4.2** must be mode-aware and offer a way out: "No more departures today" / "No more arrivals today". When the other mode still has upcoming trains, add: "Arrivals still has trains" (and the reverse), because a terminus in Departures late at night is empty while Arrivals is not. (Clarifies FR3.7.)
- **AC1.4.3 "no match"** is a developer word and one message cannot fit four filters. Proposed:
  - `Next 60 min`: "No trains in the next 60 minutes." Action: **Show all**.
  - `Toward ★`: "No trains toward your pinned stations." Action: **Show all**.
  - `Calling at <X>`: "No trains from here stop at <X>. Only trains that stop there are shown." Action: **Clear filter**. (This also explains the pass-through limit, AC3.2.5, in the place the user will meet it.)
- **AC1.4.4** "exactly one of the three messages" becomes "exactly one message, and never while a load is in progress".
- **New AC1.4.6 (loading, clarifies FR3.3/NFR3):** "Given I open a station with no saved board, When the first load is running, Then I see placeholder rows (the header, mode control and chips are already usable) and no empty-state message. After 5 seconds the freshness line says 'Still loading…'."
- **New AC1.4.7 (first load fails, clarifies FR3.3):** "Given I open a station with no saved board, When the load fails, Then I see 'Couldn't load the board. Check your connection.' with a **Try again** action, not a blank screen and not an empty-state message."
- **New AC1.4.8 (timetable not ready, clarifies FR3.4):** "Given the timetable is being updated, Then I see 'Timetable is being updated. Try again in a moment.' with **Try again**. If a good board is already on screen it stays and the freshness line shows `Stale`." (This replaces the user-invisible "existing timetable-not-ready handling" in AC2.1.5.)

#### US2.1 Refresh and freshness

- **User-term states:** `Cached` and `Stale` are developer labels. Suggest the visible words **Live**, **Saved copy** (cached) and **May be out of date** (stale) with a distinct colour/icon (amber for stale) so colour is not the only cue. Keep `Cached/Stale/Live` as internal names in the story glossary.
- **Age text:** "Updated Ns ago" becomes unreadable past a minute. Add "after 60 seconds the age reads '1 min ago', then '2 min ago', and so on". For a saved copy show the age of the copy: "Saved copy · 12 min ago · updating…".
- **"Updating…" signal:** add "While a refresh is running the freshness line shows a small activity indicator, without moving rows." Without this the saved-copy state looks frozen.
- **Manual refresh (header icon), new AC2.1.7:** "When I tap Refresh, Then the board is requested at once and the activity indicator shows. If it fails I see 'Couldn't refresh' and the board stays with its age." Pull-to-refresh is optional, not required.
- **Returning to the screen, new AC2.1.8 (clarifies FR3.1):** "When I come back to the board after leaving the app, Then it refreshes immediately rather than waiting up to 15 seconds, and shows `May be out of date` until it has." (FR3.1 says no background polling, so the board is by definition old on return.)
- **Recovery:** "When the connection returns, the board goes back to Live at the next refresh with no action from me."
- **Order stability (new AC2.1.9, clarifies FR2.1a/FR2.11):** "When a refresh changes a delay, the board does not reorder rows under my finger: rows are ordered by booked time, and a delayed train keeps its place and shows its new expected time." (Ordering by expected time, as AC3.1.4 reads, causes jumping; real boards order by booked time. "Upcoming" and `Next 60 min` can still test the expected time.) If the team keeps expected-time ordering, add: "a row I have just tapped or expanded stays under my finger."
- **Expanded row that changes identity:** a cancelled service has no service identity (AC3.5.4). New AC: "If an expanded train becomes Cancelled on refresh, its row stays in place, collapses and shows Cancelled."
- **AC2.1.6** is good: also add "and the chosen mode and filter".
- **AC2.1.5** in user words: see AC1.4.8.

#### US2.2 Board opens from the saved copy

- **Age ceiling, new AC2.2.7 (clarifies FR3.6):** "A saved board from an earlier service day, or older than <N> minutes (set in design), is not shown as the board. I see the loading state instead." The user-visible bar is: never paint a board that is plainly yesterday's.
- **Re-filter on paint, new AC2.2.8:** "A saved board is shown against the current time, so a train that has already left is not listed as upcoming."
- **No flash:** "When the live result arrives the rows update in place, keeping my scroll position, with no blank frame in between." (This is the user-visible half of AC2.2.2.)
- AC2.2.1, AC2.2.3, AC2.2.4 and AC2.2.5 are storage rules. Keep them as "Verification" lines (or move to a Task) and keep the story's user-visible ACs to AC2.2.2, AC2.2.6 and the two new ones.
- AC2.2.6 "tap to first board": say the user terms: "I see a board within 1 second of tapping, when I have opened that station before."

#### US2.3 Disruption chip

- The AC never says **what the chip says or does when tapped**. Add: "The chip shows a one-line summary ('Disruption affecting <station>'). Tapping it shows the full text. It has a visible close control (48 dp)." If tap-through is not wanted, say "tapping the chip text does nothing; only the close control dismisses it".
- **Layout shift:** AC2.3.4 reserves no space, so a chip that appears on refresh pushes every row down while the user may be tapping. Add: "When a chip appears during a visit the visible rows do not move (the list keeps the first visible row in place)."
- "For the session" in user words: "stays dismissed until I close the app."

#### US3.1 Departures / Arrivals

- Reword AC3.1.1: "When I tap Arrivals or Departures the list changes at once, with no loading state, and goes back to the top." Drop "projection of the same payload".
- **Default and memory, new AC:** "The board opens in Departures. My mode choice is kept while I stay on this station (through refresh, filters and the Earlier strip). Opening another station starts in Departures." (State the intended rule; either rule is fine if stated.)
- **AC3.1.6 hole:** "Given `Toward ★` or `Calling at <X>` is active, When I switch to Arrivals, Then the filter returns to `All` and the two chips show as unavailable. Switching back to Departures does not restore the old filter." (Plain, predictable.)
- **Disabled-chip reason:** disabled chips must say why. "In Arrivals the two chips are shown dimmed; tapping a dimmed chip shows 'Departures only'." (Also gives the TalkBack text in AC1.3.7.)
- **AC3.1.5** add the Earlier strip label for Arrivals ("Earlier arrivals"); see US3.3.
- AC3.1.2 and AC3.1.3 are right for the user, but add a plain-language line: "A station that is only an end point shows only Arrivals and a start point only Departures." That tells design to expect Departures empty at termini (see AC1.4.2).

#### US3.2 Filter chips and row depth

- **Must/Should split:** AC3.2.1 should list `All`, `Next 60 min`, `Calling at…` as Must, and say "`Toward ★` joins the row when US3.4 ships". (Matches Q4 answer A.)
- **Chip behaviour in words, new AC3.2.7:** "Tapping a chip selects it and the previous one clears. Tapping the selected chip again goes back to `All`. The board opens on `All` every time I open a station; my chip is kept through refresh."
- **`Calling at…` flow (AC3.2.4):** add "After I pick a station the chip reads 'Calling at <Station>' with a close mark; tapping the chip text opens search to change it. If I leave search without picking, the previous filter stays." and "While the filtered list is loading, the chip is already selected and the list shows placeholder rows."
- **Filter result requests** (Toward ★, Calling at) are not instant like the mode switch. New AC: "A filter that needs a new request shows the loading placeholder in the list, not the empty-state message."
- **AC3.2.2:** say how many "Show more" adds ("10 more") and what happens at the end: "When there are no more upcoming trains the Show more control disappears and the list ends." Add "While loading more, a small indicator replaces the label; the rows above stay put."
- **AC3.2.6 and the Earlier strip:** also say "the Earlier strip works under `Toward ★` and `Calling at…`" (FR2.7a covers it, AC3.3 does not).
- **AC3.2.3 "no row cap"** on a busy station can be a very long list. User-facing add: "The chip shows the count when it is selected ('Next 60 min · 14')." (Optional, helps scanning.)
- **AC3.2.5** is a developer rule ("public calls only"). User wording: "A train that goes through a station without stopping is not shown for that station" and use the empty-state sentence in AC1.4.3.

#### US3.3 Earlier strip across midnight

- **Label:** use **"Earlier"** (or "Earlier trains") instead of "Earlier today" so it is not wrong at 00:20, and "Earlier arrivals" in Arrivals mode. If the team keeps "Earlier today", at least change AC3.3.6's expectation to match what the user sees.
- **AC3.3.2 mode wording:** "…the last 60 minutes of trains that already left (Departures) or arrived (Arrivals)…". The current "departed services" is wrong in Arrivals.
- **Visible state:** collapsed strip row reads "Earlier · 6 trains ▸" (count helps; user knows there is something to open). Expanded: oldest at the top, newest just above a thin "Now 18:44" divider, then the upcoming rows. **Show earlier** sits at the very top of the strip.
- **Expanding must not hide the upcoming rows:** "When I expand the strip the upcoming rows stay visible below the Now divider (the view scrolls so the divider stays in view)." Without this, tapping the strip shoves the next train off-screen, which is the opposite of Alex's goal.
- **Empty and end states (missing):** "If no train left in the last 60 minutes the strip says 'No trains in the last hour' and still offers **Show earlier**. When the start of today's timetable is reached the control is replaced by 'Start of today's timetable'."
- **AC3.3.5 and AC3.3.6 in user terms (Given/When/Then):**
  - "Given it is 23:50 and a 00:10 service exists, When I choose `Next 60 min`, Then the 00:10 service is listed after the 23:55 service."
  - "Given it is 00:20, When I open the Earlier strip, Then trains from 23:xx are listed, and I can keep tapping Show earlier until the start of today's timetable (04:00 by default)."
  - Drop "now belongs to the previous service day" as an AC; it is a rule, not what the user sees.
- **Open user-visible ruling needed (03:00 to 04:00).** At 03:30 the draft says "now belongs to the previous service day", so the 04:30 first train is not a later train on that day. A commuter checking the 05:10 at 03:30 would see "No more services today" and an Earlier strip full of the previous evening. State what Sam should see (for example: "Before 04:00 the board shows the remaining trains of the previous service day, and the first trains of the new day are listed under a 'Tomorrow' divider if the loaded timetable has them; otherwise 'No more services today'"). Also consider a thin divider labelled "After midnight" where the list crosses 00:00 so 00:10 after 23:55 does not read as an error. This is Should Have, not Must.
- **Cancelled in the strip (AC3.3.4):** "Given a train that was due at 18:42 was cancelled, When I open the Earlier strip at 18:50, Then it is listed there as Cancelled." This directly serves Sam's missed-or-cancelled question; make that sentence the story's headline AC.

#### US3.4 Pin a station and `Toward ★`

- **Pin star in words:** "The pin star is an outline when this station is not pinned and filled when it is. Tapping it toggles at once, and a short message says 'Pinned <station>' or 'Removed <station> from pins'." (State feedback is currently missing.)
- **Where do I see or remove pins?** Not in this release's stories. Add one line in the story: "Pins are removed with the same star." And confirm whether the existing Home screen list of favourites is unchanged.
- **AC3.4.3 disabled hint:** make it concrete. "`Toward ★` appears dimmed until I have a pinned station other than this one. Tapping it shows 'Pin a station with the star to use this'." Note "other than this one": if the only pin is this station, the filter must not be enabled.
- **AC3.4.4 silent cap:** add "If I have more than 5 pins, the board says 'Showing trains toward your 5 latest pins'." Also "A train that calls at more than one of my pins is listed once."
- **AC3.4.5 partial failure:** add "If some of my pinned stations could not be checked, a one-line note says so ('1 pinned station couldn't be checked') and the others still show. If all of them failed I see the first-load error message, not 'No trains toward your pinned stations'."
- **AC3.4.4 "one request per favourite"** is implementation; keep as a verification line.
- Chip accessible name: "Toward pinned stations".

#### US3.5 Expand a row

- **Affordance:** "A row that can expand shows a small chevron. A cancelled row shows none and tapping it does nothing." (Clarifies AC3.5.4 so a user does not think the app is frozen.)
- **Loading and error (AC3.5.5):** "While calling points load, the expanded area shows 'Loading stops…'. If it fails the area shows 'Couldn't load stops' and **Try again**; the board is unchanged."
- **Content:** "The calling points list shows each stop with booked and expected time, marks this station, and dims stops already passed." If a `Calling at <X>` filter is on, "X is marked". (Small, high value for Sam.)
- **More than one open row:** state it. Recommended: "Several rows can be open at once" (FR2.11 says "which rows are expanded", plural).
- **AC3.5.3 `Alert`:** say "shown dimmed with 'Coming soon'; tapping it does nothing"; for TalkBack "Alert, coming soon, unavailable".
- **AC3.5.1 "fetched from the service detail endpoint"** is implementation. "Tapping a row shows the stops of that train."
- **AC3.5.2** "opens the existing explore route": "opens that train's live view" in user terms; confirm the Back key returns to the same board position and mode.

#### US3.6 Calling hint

- Give an example so design and testers agree: "Line two reads 'West Midlands Railway · via Coventry, Rugby'." and say what happens in Arrivals ("via" shows the stops it came through, or is omitted).
- AC3.6.2/AC3.6.3: good; add "the board looks the same shape with or without the hint".

#### US4.1 "You're here" and Nearby

- **First paint (missing, clarifies FR4.1):** "Given I open Nearby, When the first location fix has not arrived, Then I see 'Finding stations near you…' and a Search action; if no fix arrives within <N> seconds I see Search and the nearest-by-last-known list if there is one."
- **AC4.1.1 and AC4.1.6** are storage/network statements. User form: "Nearby works with no network" and "Nothing about where I am leaves my phone" (keep as the privacy line, in user words).
- **AC4.1.4** add what happens as I move: "'You're here' updates when my location changes while Nearby or the board is open; when I walk away, it disappears." Say in the story whether the board header evaluates at open only or continuously. Also state the distance format ("120 m", "1.4 km").
- **Two close stations (for example Birmingham New Street and Moor Street):** "Only the closest one gets 'You're here'; the other shows its distance." Good as written; add a sentence in the AC so a tester does not expect both.
- **AC4.1.5**: "With no good fix, the closest station is still listed with its distance if a location is known, and 'You're here' is not shown." (Avoid "0 m" when no location.)

#### US4.2 Next-departure peek

- AC4.2.1 should say what to show when the next train is cancelled or late: "The peek shows the next train that is running. A cancelled train is skipped; a delayed train shows its expected time and `+N`."
- **Stale peek:** the peek is not refreshed by US2.1 (board only). Add: "While Nearby is open, the peek refreshes every 15 seconds like the board, and disappears if its time has passed with no newer train."
- **Layout shift:** AC4.2.2 says the list is never delayed, but the card grows when the peek arrives. Add: "The closest card grows downward; cards below move, but the card the user may be about to tap does not move horizontally or vertically." (The closest card is first, so only the cards below move.)
- AC4.2.3 and AC4.2.2 "cancelled / one request" are verification lines.

#### Epic 5 (Dev)

- ACs are fine for Tasks. The only user-visible risk is AC5.2.1: the web board is for a different audience; add "Persona: P3 Dev (the web screen is a debug/ops view)" or name who reads it.
- AC5.3.2 "last load time on the refresh line" is user-visible in debug builds only; fine.

### 4. Cross-cutting rules to add once (instead of repeating)

Add a short "Shared board behaviour" list in the story file, referenced by the stories, so ACs stay small:

1. **Status never by colour alone.** Strip colour + words + icon where colour is the only difference (stale, cancelled).
2. **Touch targets 48 dp, contrast 4.5:1** on the dark canvas.
3. **No layout jumps under the finger:** refresh and late arrivals (chip, peek, strip) never move the row the user is touching.
4. **Predictable resets:** on opening a station the board is Departures, `All`, strip collapsed, scrolled to the top. Mode and filter are kept through refresh and kept while the user stays on that station.
5. **Message pattern:** every error or empty message says what happened, why, and one action (Try again / Clear filter / Show all / Search).
6. **Loading rule:** no empty-state message is shown while a load is running; a saved copy never hides the fact that it is a saved copy.

### 5. Wording in user terms (replacement table)

| Draft wording | In stories use |
|---|---|
| projection / payload / "switches the projection of the same board payload" (AC3.1.1) | "the list changes at once" |
| projector, mappers, UI model (AC1.2.2, AC1.2.6) | keep only in a "Verification" line; AC says "both times are shown" |
| service identity (AC3.5.4, AC1.2.x) | "a cancelled train cannot be opened" |
| route / `station/{crs}` / "No second board route exists" (AC1.1.1) | "one station screen for every way in" |
| public calls only (AC3.2.5) | "trains that stop at <X>; a train that passes through is not shown" |
| second-station parameter, window and limit (US3.2, US3.3, US5.1 dependencies) | only in Task stories |
| `FavouritesStore` (AC3.4.1) | "my pinned stations" |
| deactivated (AC1.2.5) | "withdrawn" or fold into Cancelled |
| Stale / Cached (AC2.1.2) | "May be out of date" / "Saved copy" (internal names kept in glossary) |
| "no match" (AC1.4.3) | per-filter sentences (see US1.4) |
| "Earlier today" across midnight | "Earlier" |
| "departed services" in Arrivals (AC3.3.2) | "trains that already left or arrived" |
| "warm / cold" in glossary and AC2.2.6 | "I have opened this station before" / "first time" |

### 6. Housekeeping

- **Glossary** lacks **Cutover** (used in AC3.3.3 before it is defined) and the three freshness states. Add them. "Public call" belongs in the Task stories only.
- **KDD-002 terms:** the stories use "board", "mode", "service". Prefer the project canon (Station; Through/Terminal where relevant) when stating the "terminus shows only Arrivals" sentence.
- **MoSCoW table:** with the Must/Should split fixed (AC3.2.1, AC1.1.2) no change to the table is needed.
- **Given/When/Then conversion order:** the biggest wins are US1.4 (states), US2.1/US2.2 (freshness, saved copy), US3.1 (mode and filters), US3.3 (strip), and US3.4 (pins). Epic 5 can stay flat.

## Positions

- AGREE: Three personas (Q1 B) and breakdown by epic with Jira epics matching Confluence (Q2 A), because it keeps Alex's board and Sam's extras separate.
- AGREE: Edge-case ruling 1 (Cached board whose first refresh fails shows Stale), because it prevents a false "recent" signal.
- AGREE: Edge-case ruling 4 (past cancelled rows only in the Earlier strip, hidden under Next 60 min), provided the strip's label and Arrivals wording are fixed (US3.3).
- AGREE: Edge-case ruling 5 (Toward ★ and Calling at… disabled in Arrivals), provided a dimmed chip says why and the active filter resets to `All` on switching (US3.1).
- AGREE: Strict Departures/Arrivals modes (AC3.1.2, AC3.1.3) and the dense two-line row with platform always shown (AC1.2.3), because they match what a passenger scans for.
- OBJECT: Acceptance criteria are flat statements, not Given/When/Then as `phases/inception.md` and `team.md` require; convert the user-visible ACs.
- OBJECT: No AC covers the loading state or a first-load failure with no saved copy (US1.4 / US2.1), so the empty-state messages can appear while loading and a blank screen is possible; add AC1.4.6 to AC1.4.8.
- OBJECT: AC3.2.1 and AC1.1.2 (Must) include `Toward ★` and the pin star, which US3.4 (Should) delivers; the Must/Should split contradicts Q4 answer A.
- OBJECT: AC3.1.6 does not say what happens to an active `Toward ★` or `Calling at…` filter when the user switches to Arrivals.
- OBJECT: AC3.3.2 says the strip shows "departed" services in every mode, and the label "Earlier today" is wrong after midnight; use "Earlier" and mode-aware wording.
- OBJECT: US2.2 paints any saved board first with no age ceiling or age display, so a previous day's board can look current; add an age limit and "Saved copy · N min ago".
- OBJECT: AC1.2.1 can show "On time" for a train with no live forecast; add a "no forecast yet" state and forbid "On time" without a forecast.
- OBJECT: AC1.2.1 puts status on both line one and line two with no distinction; define what each line says.
- OBJECT: Ordering by expected time (AC3.1.4) lets rows reorder at every 15-second refresh under the user's finger; order by booked time or anchor the tapped row.
- OBJECT: US2.3, US3.4 and US4.2 omit visible behaviour (chip content and tap, silent 5-pin cap and dedupe, peek refresh and cancelled train); add the ACs in §3.
- OBJECT: Implementation words appear in user-facing ACs (projection, payload, projector, service identity, route, `FavouritesStore`, public calls); replace per §5 or move to Verification lines.
- OBJECT: The persona file assigns Epic 3 to Alex while all Epic 3 stories name Sam, and it omits the frequent empty-board case outside West Midlands coverage; align both.
