# Contract Design: Questions

Release 0.5 "Stations & boards". This stage pins the agreements between Units, and between the server and its callers, so the Units can be built one at a time without reworking the joins. Inputs: `unit-of-work.md`, `unit-of-work-dependency.md`, `components.md`, `decisions.md` and `requirements.md`. Answer by writing a letter after `[Answer]:`. Recommended options are marked.

## Glossary

| Term | Meaning |
|---|---|
| Contract | A written agreement across a boundary: the data, the shape, the protocol and the failure behaviour. |
| Board answer | The `GET /board` response. |
| Service-day mode, legacy mode | Service-day mode is selected by any of `mode`, `after`, `before`, `limit`. A request with none of them is legacy mode (ADR-018). |
| Row ceiling | The server's hard maximum number of rows in one service-day answer. Contract Design sets its value (ADR-019). |
| Golden response | A saved example answer in the shared fixture folder that the server, web and Android assert. |
| Additive field | A new field that old clients ignore. The board answer may only grow this way. |

## Already settled, so not asked again

- The shape of the existing `/board` fields stays as it is today: `serviceGuid`, `trainUid`, `originCrs`, `destCrs`, `statusLabel`, `problem`, `delayMinutes`, `reachedCrs`, `nextCrs`, `boardTime`, `board` (the stop times), `eventTags`, `cancellationLabel`. Release 0.5 only adds fields (AC5.1.3, ADR-018). The components catalogue calls the `board` object "stopTimes"; the contract uses the real field name `board`.
- New and changed parameters: `crs` and `toCrs` (as today), `mode` (`departures` or `arrivals`), `after` and `before` (four-digit `HHMM`, `after` inclusive and `before` exclusive, on the effective time, in service-day order), `limit` (ADR-002, ADR-019).
- Every invalid parameter is `400 {error}`, checked before the database is opened. A failed database open is `503 {reason}` with one of `missing`, `deleted`, `locked`, `older-schema` (the shared list). Parameter validation runs before the 503 check.
- The answer carries `serviceDate` and `cutover` (ADR-003). The cutover is a server setting only. A missing or invalid setting falls back to 04:00.
- No new route except `GET`. `/load` and `/pair` are not changed.
- No authentication change: the API gateway protects `/api/*`; the Node server does no token check (team deployment note). This stage does not alter that.
- The Room database and the journey log are not part of any contract (ADR-014).

## The contracts I would write

Eight contracts. The first four are real wire or file agreements, so each gets a machine-readable spec. The last four are Kotlin seams inside the app, so each gets a short interface sketch that the Functional Design of its provider Unit fills in.

| # | Provider Unit | Consumer | Mechanism | Owner |
|---|---|---|---|---|
| C1 | U2 server board | U4 Android client (and U5 to U8 through it) | HTTP `GET /board`, service-day mode | U2 |
| C2 | U2 server board | U3 web screen, existing callers | HTTP `GET /board`, legacy mode | U2 |
| C3 | U2 server board | U4 Android client, U3 web screen | HTTP `GET /service` (calling points) | U2 |
| C4 | U1 foundations | U2, U3, U4 (and U7) | Shared fixture folder and the shared 503 reason list | U1 |
| C5 | U1 foundations | The three station-list copies | Catalogue agreement check | U1 |
| C6 | U4 Android foundation | U5, U6, U7, U8 | Kotlin: `BoardRepository` and the board answer model | U4 |
| C7 | U5 first page | U6, U7, U8 | Kotlin: `BoardSession` events, state and effects, with its extension slots | U5 |
| C8 | U4 Android foundation | U5 to U8 | Kotlin: `ServiceDayClock` and the log sink interface | U4 |

## Q1. [Architect] Which boundaries get a written contract

A. The eight contracts above (Recommended)
B. Only C1 to C5, the wire and file agreements; leave the Kotlin seams to each Unit's Functional Design
X. Other (please specify)

[Answer]:A

## Q2. [Architect] The row ceiling

The server never returns more rows than the ceiling in a service-day answer, whether or not the request has a `limit`. A request with no `limit` gets the ceiling. Show more asks for 10 rows more each time, so a ceiling of 200 allows 20 pages. I have not measured how many calls an hour the busiest station has in the loaded timetable, so this is a sizing choice and not a measured one; U2's NFR work (NFR10) checks it against the real data and the ceiling is one setting to change if it proves wrong.

A. 200 rows, and the default for a request with no `limit` is 200 (Recommended)
B. 100 rows, and the default is 100. Smaller answers; Show more stops after 10 pages
C. 500 rows, and the default is 500. Almost never reached; larger answers
X. Other (please specify)

[Answer]:A

## Q3. [Architect] A `limit` above the ceiling

AC5.2.1 says a `limit` "over the cap" is a `400 {error}`. ADR-019 says the answer echoes the limit actually applied (`appliedLimit`) so the client can see the ceiling cut the window. The two cannot both hold for an explicit `limit` above the ceiling.

A. Clamp: any whole `limit` of 1 or more is accepted; above the ceiling the server uses the ceiling and `appliedLimit` says so. Only 0, negatives, decimals and non-numbers are 400. The client needs no copy of the ceiling. This amends the "over the cap" case in AC5.2.1 (Recommended)
B. Reject: a `limit` above the ceiling is 400 `{error}`, as AC5.2.1 says. Then the client must know the ceiling and `appliedLimit` is only ever used for requests with no `limit`
X. Other (please specify)

[Answer]:A

## Q4. [Architect] The shape of the calling hint (`nextCalls`)

ADR-004 adds a list of up to 3 stations: the next public calls after this station in Departures, and the last 3 public calls before it in Arrivals. The Android app already has the station names, so the server need not send them.

A. A list of objects in calling order, `{ "crs": "BHM", "time": "1042" }`, where `time` is the public arrival or departure time as `HHMM`, or null (Recommended)
B. A list of bare station codes, `["BHM", "SOL"]`. Smaller; the hint never needs a time (AC3.8.1 asks only for "via A, B")
X. Other (please specify)

[Answer]:A

## Q5. [Architect] Versioning and breaking changes

A. Additive only, with no version number on the wire. Clients ignore unknown fields and decode a missing field to a default. A breaking change is not made in place: it needs a new opt-in parameter or route agreed in the written contract, with a golden response. The saved copy on the phone keeps its own format version, separate from the wire (Recommended)
B. Add a `contractVersion` number to every board answer, and clients refuse an answer with a higher major number
X. Other (please specify)

[Answer]:A

## Q6. [Architect] Timeouts and retries at the HTTP boundary

The Android client already uses a 15 s connect and 30 s read timeout. The board refreshes itself every 15 seconds while it is on screen.

A. Keep the existing timeouts. No automatic retry: a failed refresh keeps the last good board, and the next 15 s refresh is the retry. Opening an expanded row's calling points is retried only by tapping it again (Recommended)
B. Retry a failed board request once after a short pause, then show the error
X. Other (please specify)

[Answer]:A
