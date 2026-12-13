# User Stories — Story Plan and Questions

Release 0.5 "Stations & boards". Input: the approved `requirements.md` (FR1 to FR10, NFR1 to NFR10). Answer each question by writing a letter after `[Answer]:` (add words after the letter if you want to qualify it). Recommended options are marked.

## Question 1: Personas

Who are the stories written for?

A. Two personas: a walk-up traveller (at or near a station, wants the next train now) and a regular commuter (has favourite stations, wants trains toward home or work)
B. Three personas: the two above plus a maintainer (the developer who keeps the server, web screen, catalogue, CI and timing logs working). Server, data and tooling stories are written for the maintainer. (Recommended)
C. One persona: "the traveller" only. Server, data and tooling work appears as technical tasks, not stories
X. Other (please specify)

[Answer]:B 

## Question 2: How to break the stories down

A. By epic, matching the Confluence epics: Epic 1 board-first page, Epic 2 freshness and disruption, Epic 3 modes, filters and favourites, Epic 4 Nearby, plus one platform epic for server, web, catalogue and instrumentation (Recommended)
B. By persona
C. By requirement group (FR1 to FR10), one story group each
X. Other (please specify)

[Answer]:A and put these stories in jira inside epics corresponding to confluence

## Question 3: Story size

A. Small: about 25 to 30 stories, one per behaviour, two to four acceptance criteria each
B. Medium: about 15 to 18 stories, each covering one user-visible capability with five to eight acceptance criteria, still individually testable (Recommended)
C. Large: about 10 stories, one per feature
X. Other (please specify)

[Answer]:B

## Question 4: Priority (MoSCoW)

You chose to ship all four optional pieces (Nearby peek, disruption chip, pin star with `Toward ★`, calling hint with expand row). Which are protected and which are the first to cut if time presses?

A. Must: board page, modes, filters except `Toward ★`, freshness, board cache, server fixes and window, Nearby "You're here", catalogue trimming, timing logs. Should: pin star with `Toward ★`, expand row with calling points. Could: Nearby peek, disruption chip, calling hint (Recommended)
B. Everything is Must; nothing is cut
C. Let me set the priorities (describe in the answer)
X. Other (please specify)

[Answer]: A 

## Question 5: Edge cases the review left to the stories

The review left five small points for design or the stories. These are my proposed rulings. Accept them all, or say which to change.

1. A cached board whose first live refresh fails shows `Stale`, not `Cached`.
2. The 3 to 6 visible rows target passes if the count is 3 to 6 on a station with at least 3 services in the shown list; stations with fewer are exempt.
3. Strict modes apply to Android only. Service-day ordering applies to the server and Android. The web keeps its own sort and only gets the FR7.1 fixes.
4. Past cancelled rows appear in the earlier strip only. The earlier strip is hidden under `Next 60 min` (that filter is "from now" only).
5. `Toward ★` and `Calling at…` are disabled in Arrivals mode. `Toward ★` merges at most the 5 most recently pinned favourites on each refresh.

A. Accept all five (Recommended)
B. Accept all except the ones I list in the answer
X. Other (please specify)

[Answer]:A

## Question 6: Row order on the board (raised by the design review)

The board refreshes every 15 seconds. If rows are ordered by expected time, a delay can move a row while your thumb is on it, so a tap lands on a different train. Real station boards order by booked time. Which rule do you want?

A. Order by booked (scheduled) time. A delay changes the expected time shown on the row, not its place. "Upcoming" and `Next 60 min` still use the expected time. (Recommended)
B. Order by expected time (as the requirements read today), and keep the row you just tapped or expanded where it is until you leave it
X. Other (please specify)

[Answer]:

## Question 6: Row order on the board (raised by the design review)

The board refreshes every 15 seconds. If rows are ordered by expected time, a delay can move a row while your thumb is on it, so a tap lands on a different train. Real station boards order by booked time. Which rule do you want?

A. Order by booked (scheduled) time. A delay changes the expected time shown on the row, not its place. "Upcoming" and `Next 60 min` still use the expected time. (Recommended)
B. Order by expected time (as the requirements read today), and keep the row you just tapped or expanded where it is until you leave it
X. Other (please specify)

[Answer]:A
