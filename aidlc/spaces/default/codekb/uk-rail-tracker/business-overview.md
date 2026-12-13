# Business Overview — uk-rail-tracker

## Purpose

UK Rail Tracker helps UK rail travellers plan and follow journeys: station boards, commute home, and on-train session state on Android, backed by National Rail Darwin (LDB HTTP) and local Python proofs of concept that load a London Midland timetable and overlay Darwin Push Port messages. A planned server-side harvest API remains design-only (`server/PLAN.md`).

**Update 2026-12-12.** The local timetable viewer described in `docs/future-intents/local-timetable.md` now exists as `apps/local-timetable/` (Node/TypeScript server, static web screen, second Android app, AWS deploy). It is a separate product line from the original `android/` app and the `server/poc/` proofs of concept. It does not read the live-sched SQLite file. It loads the MCA itself into its own `db/timetable.sqlite`. Its schema owner does not import `live-sched` or `schedule_poc` (header of `server/src/sqliteSchema.ts`). The constraint stays: neither it nor any successor may import `schedule_poc`.

## Domain

- **Stations / CRS** — board queries and route filters. The national station catalogue is the repo-root `stations.xml`: 2,612 stations, each with a unique 3-letter CRS (detail in `api-documentation.md`).
- **Services / journeys** — Darwin `serviceID` (ephemeral) vs durable `service_guid` (`SVC-{originCrs}{destCrs}{runDateYYMMDD}{originStdHHMM}`)
- **Calling points / schedule codes** — CIF record types (`TI`/`BS`/`BX`/`LO`/`LI`/`LT`/`ZZ`) and Push Port overlays
- **Commute / session** — walk-up → on-train lifecycle (Android M6)
- **Timetable feed sequence** — 3-digit code, modulo 1000, stored under `feed_meta.key = 'feed_sequence'`. `live-sched cfa-update` reads it from the CFA HD Current File Reference (columns 33–39). The zip basename is ignored. See `architecture.md` for the gate and `api-documentation.md` for the command contract.
- **Deviation** — a calling point's forecast time differs from its booked public time, or the journey status is `deactivated`. Booked times stay the published timetable.
- **Station pair** — two calling points in stop order. The journey's overall origin and destination are the ends of the whole journey.
- **Station board** (local timetable) — the list of today's services calling at one CRS, shown as departures or arrivals. The server returns the whole-day list; clients project it (see `api-documentation.md`).
- **Station identity** (local timetable) — CRS to name, search, and coordinates. Not a server feature. Held in `stations.xml` and two derived client or data files with no generator (see `architecture.md`).
- **Station operator** (catalogue) — the station management brand (`stationOperator`, for example Northern, ScotRail), not the train operator. It cannot say which stations the loaded timetable serves.

## Key functionality (as implemented)

| Area | Status |
|------|--------|
| Android consumer (boards, commute, session, Room, geofence) | Implemented (M6) |
| OpenLDBWS arr/dep + service details | Implemented (OkHttp) |
| Offline LM CIF → SQLite + Kafka harvest/replay | Implemented in `server/poc/schedule/` |
| Kafka consume / classify transport patterns | Exploratory in `server/poc/kafka/` |
| **Live-sched POC** (`server/poc/live-sched/`) | **Present** — MCA full-refresh, CFA daily zip apply, and a duration-bounded Kafka JSON overlay (default 3600 seconds) |
| **Local timetable app** (`apps/local-timetable/`) | **Present** — server (6 HTTP routes), web screen, Android app, docker compose, AWS Terraform. Everything is TOC `LM` only |
| Station board for one CRS | Present on web screen and both Android board screens. Server returns the whole day; client projects (Android Station Detail diverges, see `code-quality-assessment.md`) |
| Station search | Android only (Room over a bundled copy of `stations.xml`). No server search endpoint. The web screen has no station search or picker, only two 3-character CRS fields |
| Station catalogue (`stations.xml`) | **Present** — 2,612-station JSON asset, tracked in git, consumed only by the Android Gradle build. Most of its 27 keys (alerts, facilities, accessibility, platforms) are not used by any code |
| Planned `/v1` harvest API + AWS topology | Design only (`server/PLAN.md`). No S3, Glue, or Athena client in the live-sched tree. `apps/local-timetable/deploy/aws` deploys the local timetable server only |

## Live-sched (focused deep scan, 2026-10-25)

`live-sched` is an installed Python package (`live-sched` 0.1.0, console script `live-sched` → `live_sched.cli:main`). It does not import `schedule_poc`. There is no HTTP server. Three commands:

1. **Load** — stream-parses a full MCA, persists TOC `LM` only, rebuilds `service_day`, and rewrites the schedule-code markdown. When the database path is an existing file, the command deletes that file first, which drops offsets, feed sequence, aliases, forecasts, and applied updates.
2. **cfa-update** — one-shot scan of a watch folder (default `server/poc/live-sched/data/cfa-inbox`). Eligible `*.zip` files stay in the folder. Exactly one CFA member is required. The sequence must be the stored code plus one (seed `990` when the store is empty). Accepted zips apply LM `N` / `R` / `D` in one SQLite batch and rebuild `service_day` only for UIDs that changed.
3. **Consume** — polls one Kafka topic for `--duration` seconds (default 3600). Every message is appended to `output/kafka-messages.csv` before classification. Only `TS`, `schedule`, and `deactivated` that resolve to an existing journey change live state. `TS` writes forecast times; booked public times stay as loaded.

A checked-in full-MCA summary (counts and why the raw CIF is the wide scan) was recorded on 2026-10-20 in `architecture.md`. This run did not open the generated docs. Lookup keys and the queries a local reader still lacks are in `api-documentation.md`.

## Local timetable app (focused deep scan, 2026-12-12)

What a user can do today, per the code read:

- **Web screen** (`fe/`, nginx on 8081): live schedule, route and station LED board, network map. Its "search" box matches CRS codes and service guids on loaded trains, never station names. The LED board is reached through a route track (tap a station on the map or "focus route"), not through a station picker.
- **Android app** (`android/`, package `com.ukrailtracker.localtimetable`): home, nearby, search, station detail, journeys, explore, geofencing. Search is Room `LIKE` over a station list imported from the bundled catalogue. Station Detail shows a departures board. Search also serves as the station picker for five other flows (favourite, commute window, walk-up override, journey origin and destination).
- **Server** (`server/`, port 8080): loads an MCA into SQLite on demand (`POST /load`), serves board, service, network, network-map, and station-pair views over read-only SQLite, and can overlay Darwin Kafka updates.

Scope limits that shape any station feature: only TOC `LM` is loaded, so a station LM never calls at has an empty board that looks the same as "no services now". The catalogue holds 2,612 stations but the loaded local DB sample day references only 179 of them (about 7 %), and 34 calling-point CRS have no catalogue entry (figures and caveats in `architecture.md`). Station names, search, and coordinates live outside the server's SQLite. Detail → `architecture.md` (Key Design Decisions) and `api-documentation.md`.

## What the local timetable page reads (original intent, 2026-10-25)

The page in `docs/future-intents/local-timetable.md` was written against the live-sched file. The shipped server reads its own file with an equivalent shape, so the facts below still describe the data model:

- The file holds London Midland schedules (`toc = LM`). "All trains" means those journeys.
- Which journeys run on a calendar day is `service_day`. `journeys.run_date` is the CIF window start, not that calendar day.
- The network view lists LM journeys that run today and are not cancelled.
- A train deviates when a forecast time differs from the booked public time, or `journeys.status` is `deactivated`.
- A station pair is two `calling_points` CRS codes in `seq` order. Origin and destination on the journey row are the whole-journey ends.
- Where the train is means the latest calling point at or before now, and the next calling point. The database has no GPS track.
- Issues on a pair are those deviations, plus a today-row in `service_day` marked cancelled.
- **Load** deletes an existing database file in both stacks. **cfa-update** and **consume** (live-sched) keep it. A reader has to tolerate the file disappearing on a full reload; the local timetable reader does so through its 503 contract.
- The live-sched package has no method that lists services for one calendar date, and none that finds a journey by an ordered pair of CRS codes. The TypeScript server supplies both (`trainViews.ts`). Live-sched detail is in `api-documentation.md`.

## Intent relevance

| Intent | Relevance |
|--------|-----------|
| `261011-live-schedule-poc` (prior) | Delivered the live-sched MCA + Kafka package shape under `server/poc/live-sched/` |
| `261017-cfa-daily-updates` (prior) | CFA zip intake, sequence gate, and N/R/D apply are now present in that package |
| `athena-timetable-lake` (prior) | Built the previous store. The package separates raw intake from the tables it writes. No object-store or query-engine code exists in this tree to copy |
| `local-timetable-viewer` (prior) | Described the reader. Its target now exists as `apps/local-timetable/`; this store records what that tree does |
| `261212-release-0-5-stations-boa` (current) | Release 0.5 stations and boards. Builds on the local timetable board and search findings above and in `architecture.md`, and on the `stations.xml` catalogue recorded in `api-documentation.md` |

## Cross-references

- Architecture, decisions, and transaction flows → `architecture.md`
- Components → `component-inventory.md`
- CLI, HTTP, SQLite lookup, and station catalogue contracts → `api-documentation.md`
