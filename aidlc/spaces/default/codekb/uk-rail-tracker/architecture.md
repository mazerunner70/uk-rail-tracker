# Architecture — uk-rail-tracker

## Architecture Analysis

### System Overview

Polyglot brownfield: a **Kotlin Android modular client** consuming Darwin OpenLDBWS, **local Python POCs** under `server/poc/` for CIF timetable load and Kafka Push Port experiments, and a second product line, the **local timetable app** under `apps/local-timetable/` (Node/TypeScript server, static web screen, Android app, AWS deploy). A repo-root data asset, `stations.xml` (JSON, 2,612 stations), is the national station catalogue for that second line. Product docs describe a future AWS harvester and `serviceGUID` bridge (`server/PLAN.md`); that harvester is not built.

**Focused update (2026-10-25):** `server/poc/live-sched/` is a sibling of Schedule POC. It stream-loads an LM MCA into SQLite, applies a daily CFA zip through a 3-digit sequence gate, and overlays a duration-bounded Kafka JSON consumer. Raw intake stays on disk (MCA path, zip left in the watch folder, Kafka CSV). Queryable state is the SQLite tables. The package does not import `schedule_poc`. There is no S3, Glue, or Athena client in this tree.

**Focused update (2026-12-12):** `apps/local-timetable/` realises the reader that `docs/future-intents/local-timetable.md` described. It does not read the live-sched file. `server/src` loads the MCA itself into `db/timetable.sqlite` (TOC `LM` only), owns its own seven-table schema (`sqliteSchema.ts`, which imports neither `live-sched` nor `schedule_poc`), and serves it read-only over six HTTP routes. The web screen (`fe/`) and the Android app (`android/`) are separate clients of that API. A revision the same day widened the scan to the Kafka overlay, the MCA date and header modules, the schematic bridge and Lambda handler, the web and Android station wiring, the AWS intake scripts, and `stations.xml`. Only `networkSchematic.ts` and a few small server helpers remain skimmed (see `reverse-engineering-timestamp.md`).

### Architectural Style

**Hybrid modular client + exploratory backend POCs** (not microservices, not serverless). Evidence: single `:app` Gradle module; schedule and live-sched as importable libraries plus a CLI or demo; kafka as sibling scripts; planned `server/{api,ingest,infra}` trees absent. Live-sched is one process and one SQLite file, with three CLI entry points over that file.

**Local timetable app:** a modular monolith server (plain `node:http`, no framework) with a single SQLite file as the read model, two thin clients (framework-free TypeScript web screen; Kotlin Compose app with a pure-Kotlin `:domain` module), and a Terraform-managed AWS edge (CloudFront, API Gateway JWT, Cognito, EC2:8080). Locally the same pieces run under `compose.yaml` (fe 8081, server 8080). Clients carry the presentation logic: the server returns data, and the web and Android clients project it. The Kafka overlay runs in a worker thread of the same server process.

### Constraints

- Do not import `schedule_poc` from `live-sched`, from `apps/local-timetable`, or from any successor package. This constraint is honoured: the server code has no such import.
- Kafka credentials stay in the environment. This architecture does not list them. Setting names are in `api-documentation.md`.
- Release-0.5 work on the local timetable must preserve the read-only reader contract and the 503 `{reason}` failure contract (decisions below). `tsc`, the Kotlin DTOs, and `fe/src/types.ts` change together.

### Component Relationships

```mermaid
flowchart LR
  User["Traveller"] --> Android["Android Application"]
  Android --> DarwinACL["Darwin LDB Clients"]
  DarwinACL -->|"HTTPS x-apikey"| OpenLDB["RDM OpenLDBWS"]
  Android --> Room["Room SQLite"]
  Sched["Schedule POC"] -->|"CIF MCA"| SQLiteSched["SQLite journeys"]
  Sched -->|"classify harvest replay"| KafkaPOC["Kafka PubSub POC"]
  KafkaPOC -->|"SASL_SSL"| PubSub["RDM Darwin PubSub"]
  LiveSched["Live-sched POC"] -->|"MCA load replaces file"| SQLiteLive["live_sched.sqlite"]
  LiveSched -->|"CFA zip N R D"| SQLiteLive
  LiveSched -->|"consume JSON overlay"| PubSub
  LTWeb["Local Timetable Web Screen"] -->|"HTTP /api"| LTServer["Local Timetable Server"]
  LTAndroid["Local Timetable Android App"] -->|"HTTP API_BASE_URL"| LTServer
  LTAndroid --> LTDomain["Local Timetable Android Domain"]
  LTServer -->|"read only"| LTDb["timetable.sqlite"]
  LTServer -->|"MCA load replaces file"| LTDb
  LTServer -->|"Kafka overlay worker"| PubSub
  LTDeploy["Local Timetable AWS Deploy"] -.->|"hosts"| LTServer
  Catalogue["Station catalogue stations.xml"] -->|"Gradle copyStationsAsset at preBuild"| LTAndroid
  Catalogue -.->|"same 2612 CRS, no generator"| FeNames["fe stationNames.ts"]
  Catalogue -.->|"same 2612 CRS, no generator"| Geo["server station-geo.json"]
  LTWeb --> FeNames
  LTServer -->|"schematic layout only"| Geo
  Plan["Server Harvest Plan"] -.->|"planned v1"| Android
  Docs["Product Documentation"] -.-> Android
  Docs -.-> Plan
```

**Text fallback.** A traveller uses the Android application, which calls Darwin LDB clients over HTTPS and stores session state in Room. The Schedule POC loads a CIF MCA into its own SQLite file and can use the Kafka PubSub POC, which talks to Darwin PubSub. The Live-sched POC is separate: MCA load replaces its SQLite file, a CFA zip applies N/R/D into that same file, and consume overlays JSON from Darwin PubSub. The local timetable app is a third stack: its web screen and its Android app call the Local Timetable Server over HTTP, the server reads `timetable.sqlite` read-only and replaces it on an MCA load, and a Kafka overlay worker thread can write Darwin updates. The AWS deploy hosts the server. The station catalogue `stations.xml` is copied into the Android build as an asset. Two other files, `fe/src/stationNames.ts` and `server/data/station-geo.json`, carry the same 2,612 CRS but are not generated from it by any script in the tree. The web screen reads the first and the server reads the second. The server harvest plan and product docs describe future or surrounding behaviour. They are not running services.

### Data Flow

1. **Boards / details** (prior scan): UI → OkHttp OpenLDBWS → DTO/repo → Room/UI state.
2. **CIF baseline (schedule POC)** (prior scan, tree not opened this run): MCA stream → `cif_loader` (TOC `LM`) → `ScheduleRepository` / SQLite.
3. **CIF baseline (live-sched):** MCA stream from `--mca` or `SCHEDULE_DIR`/`SCHEDULE_FILE` → `cif_loader.load_lm_schedules`. Only TOC `LM` is persisted. The CLI deletes the SQLite file first when the path is an existing file. `HANDLED_CODES` are `HD`, `TI`, `BS`, `BX`, `LO`, `LI`, `LT`, `ZZ`. The BS transaction byte is not read. Feed sequence is not written on this path.
4. **CFA daily (live-sched):** one-shot listing of `*.zip` → exactly one CFA member → HD Current File Reference columns 33–39 (member name only if that field has no three-digit run; zip basename ignored) → N/R/D in one deferred batch → `service_day` rebuilt for touched UIDs → sequence stored in the same batch. A refuse does not change schedule rows. Later zips in the same run are still attempted. Zips are not moved or marked. An accepted `R` sets journey status back to `published` and clears forecast times on that journey.
5. **Live overlay (live-sched):** Kafka poll → CSV append → JSON classify → apply `TS` / `schedule` / `deactivated` when the journey already exists → `applied_updates` plus `output/db-changes.md`. `TS` writes forecast columns only. `deactivated` sets journey status. `schedule` stores the child and leaves booked times as loaded.
6. **Live overlay (schedule POC)** (prior scan): harvest / replay patterns on the sibling stack.
7. **Planned server** (prior scan): PLAN.md AWS harvest → `serviceGUID` API → Android. Not implemented. No object-store layout exists in the analyzed tree.
8. **Local timetable MCA load (TypeScript):** `POST /load` → load controller (`start.ts`) → `mcaLoadSteps`. The steps use `dayMcaLocator` to find exactly one file in `/mca` whose name contains today's London `YYYYMMDD`, `headerGate` (HD record must be `F` or `U`, sequence token from the `RJTT[FC]nnn` filename), `mcaStream` (1 MiB chunks with progress), `cif.ts` (TOC `LM` only), and `serviceDays.resolveServiceDays` (expands each train UID by CIF `daysRun` over its date window and picks a winner per day by STP precedence: C cancels, then O, P, N). `sqliteReplacer` then deletes and recreates the DB in one transaction (WAL). After the DB swap `/load` also triggers the schematic build (item 10). Progress is polled with `GET /load`. Diagram below. The order of the modules inside the load steps is taken from their roles; each was read, but the call order was not line-traced.
9. **Local timetable board read:** client → `GET /board?crs=&toCrs=` → `trainViews.buildBoardAnswer` → read-only SQLite → whole-day `BoardAnswer` → client-side projection (arrivals or departures, upcoming filter, row cap). Diagram below.
10. **Local timetable network schematic:** after a load, `writeNetworkDiagram` (`networkSchematicFile.ts`) reads LM journeys' CRS sequences from SQLite and the coordinates in `station-geo.json`, then lays them out through `metroLayoutBridge.ts`. `METRO_LAYOUT_ENGINE` is `milp` (spawned `metro_layout.py`, HiGHS, default 1,200 s timeout), `geo` (in-process geographic layout, also the fallback when MILP fails), or `external` (skip; the AWS Lambda wrote the file). The result is written atomically to `db/network-schematic.json`, and `GET /network-map` serves that file only (`readNetworkDiagram`). `networkSchematic.ts` (1,160 lines, the layout core) was skimmed.
11. **Local timetable Kafka overlay:** worker thread (`kafkaWorker`) → `kafkaConsumer` (kafkajs) → `pushPort` decode → `overlayPlan` (pure) → `overlayWriter` (the only non-loader writer) → live columns, `applied_updates`, and `kafka_offsets` in one transaction. Diagram below.
12. **Station catalogue import and search (Android):** Gradle copy of `stations.xml` → APK asset `stations.json` → first-use `ensureImported` → Room `stations` → `StationDao.search`. The web screen and the server have no equivalent path. Diagram below.
13. **AWS MCA intake:** S3 upload event → Lambda (`handler.py`: ETag dedupe through `artifacts/latest/manifest.json`; the zip is stamped, laid out with MILP, and uploaded as `artifacts/{day}/{mca,network-schematic.json,manifest.json}`) → SSM command → `apply-mca-artifacts.sh` on the EC2 host (pull MCA to `/mca`, `POST /load`, poll, install the schematic file). `ingest-mca-from-s3.sh` is the manual EBS-path variant. `run-server.sh` defaults `METRO_LAYOUT_ENGINE=external`.

Scale signal from the checked-in summary of one full MCA pass, recorded on 2026-10-20 and not re-opened since: 15,724 LM journeys persisted; 9,064,174 records counted; 7,102,336 of those are `LI`; about 439,000 basic schedules in the full file before the LM filter. `AA` (6,344) and `CR` (97,900) were counted and not applied. The calendar read uses `service_day` `(train_uid, calendar_date)` after STP resolution, so that read does not walk every schedule window again. Lookup keys are specified in `api-documentation.md`. The local timetable's own loaded sample day (read-only check of `apps/local-timetable/db/timetable.sqlite`, 2026-12-12) holds 14,523 journeys.

A daily CFA has schedule records and no TI extract in the case the tests lock. Origin and destination CRS are filled from calling points the MCA load already stored. `load` removing the file also removes that CRS map, the feed sequence, and Kafka offsets.

### Key Design Decisions

The first group of decisions is what the live-sched tree does (2026-10-25). Security notes the exposure of that choice. Alternatives Rejected are the other shapes the same package could have taken. The local timetable decisions follow in their own group.

#### Sibling package, no import of schedule_poc

- **Context.** A project rule requires `live_sched` not to import `schedule_poc`. The full-load and daily paths both parse CIF fixed-width records. The local timetable reader is a successor in the same sense.
- **Decision.** `live-sched` is its own setuptools package. It does not import `schedule_poc`. CIF schedule parsing in `cfa_apply.py` is a copy of the loader rules, not a shared module. This synthesis did not open `server/poc/schedule`.
- **Consequences.** The package installs and tests without the sibling on `PYTHONPATH`. Column-offset fixes must be applied in more than one file or the two paths diverge. A third copy lives in `scripts/compare_mca_to_db.py`. The TypeScript server in `apps/local-timetable` is a further independent CIF parser (`cif.ts`).
- **Alternatives Rejected.** Import `schedule_poc.cif_loader` and call it from both commands. Extract one column-layout module inside `live_sched` and use it from `cif_loader`, `cfa_apply`, and the compare script. Both were set aside so the MCA replace path and the incremental path stay independent for this proof of concept.
- **Security.** The process does not load sibling package code. Kafka credentials stay in the environment loaded by `config.py` (`override=False`) and are not a column in the CSV archive. This text does not list those settings. The integrity exposure is parser drift: the same CIF bytes can be stored differently on the full-load path and the daily path. The full-load parser ignores the BS transaction byte; the CFA parser implements `N` / `R` / `D`.

#### Feed sequence from the HD Current File Reference

- **Context.** Daily zips must be applied in order. A renamed file in the watch folder must not choose the sequence.
- **Decision.** The actual code is the three-digit run in HD columns 33–39 (slice `[32:39]`). Expected value is the stored code plus one, modulo 1000, zero-padded (`999` wraps to `000`). Empty store seeds `990`. The zip basename is ignored. If the header has no three-digit run, the code raises; only then, when a member name was supplied, the code is taken from that inner name.
- **Consequences.** A mismatch raises before `begin_batch`, so schedule rows and the stored code stay unchanged (`test_refuse_wrong_sequence_leaves_db`, prior-scan name; this run confirmed the refuse path in `tests/test_cfa_apply.py`). An accepted code is written inside the same batch as the N/R/D writes, so a later error rolls the sequence back too. A second run of an already accepted zip refuses it, because the file is left in the folder and the stored code has moved on. This run confirmed the member-name path: a zip named `timetable_update_991.zip` can still yield `991` from the inner member when the HD field has no digits (`test_member_name_sequence_when_hd_has_no_digits`).
- **Alternatives Rejected.** Take the three digits from the zip basename. Refuse whenever columns 33–39 contain no three-digit run, with no member-name fallback. The basename alternative is rejected by the project rule and by the code. The member-name fallback is narrower than a hard refuse: it runs only after the header itself has no three digits, and it still ignores the zip basename.
- **Security.** Renaming the zip cannot advance the sequence. A CFA member whose HD lacks digits can still present a code from the inner filename, which is a weaker check than refusing that header. Sequence refusal does not stop the rest of the lexicographic list, so a later well-formed zip can still commit in the same process. Bytes are decoded as UTF-8 with replacement characters, so a bad byte becomes U+FFFD rather than failing the zip closed.

#### One SQLite file for plan, calendar, live state, and cursors

- **Context.** The proof of concept queries journeys, stops, and "what runs on this date" on one machine, and it must resume Kafka and the feed code across CLI invocations.
- **Decision.** `db.py` holds seven tables in one file: `journeys`, `calling_points`, `service_day`, `service_aliases`, `feed_meta`, `kafka_offsets`, `applied_updates`. `init_schema` is `CREATE TABLE IF NOT EXISTS` plus four indexes. There is no schema version. The TypeScript server's `sqliteSchema.ts` defines the same seven table names independently.
- **Consequences.** `load` deletes an existing file and clears plan, live overlays, offsets, and feed sequence together. `cfa-update` does not delete the file and will not alter an older file's columns. `applied_updates.service_guid` has no `ON DELETE CASCADE`. `delete_journey` deletes the journey row only. With foreign keys on, a journey that already has `applied_updates` rows cannot be deleted. CFA `D`, and `R` when the new `service_guid` differs, call `delete_journey` inside the zip batch. Keys and the missing reader queries are in `api-documentation.md`.
- **Alternatives Rejected.** Separate files for the timetable plan, the feed cursor, and the Kafka cursor, so a full MCA replace cannot drop resume state. A migration table with an explicit schema version, instead of create-if-not-exists. The single file is the implemented choice.
- **Security.** The file is local and gitignored. This package does not describe encryption at rest. Foreign keys are on. A journey delete can fail while apply history still points at the journey. That path is not covered by the tests this run opened.

#### Archive every Kafka value, then apply a JSON subset

- **Context.** The consumer must keep a local copy of what arrived and must resume after a restart, including Ctrl+C.
- **Decision.** `csv_archive` appends every message first. Decode and apply run after that append. Only `TS`, `schedule`, and `deactivated` that resolve to an existing journey mutate live columns. The consumer assigns partitions itself and stores `message.offset + 1`. `enable.auto.commit` is false.
- **Consequences.** Undecodable text is still on disk. XML and Avro `--format` values select a topic and then pass bytes through the JSON decoder, so those messages are archived and ignored. `schedule` is stored as JSON and does not rewrite booked times. `TS` writes forecast columns and leaves booked public times. `deactivated` sets `journeys.status` to `deactivated`.
- **Alternatives Rejected.** Apply without retaining the raw value. Commit offsets through the broker group instead of `kafka_offsets`. The local CSV plus manual assign is the implemented choice.
- **Security.** The CSV header is `received_at`, `offset`, `partition`, `topic`, `payload`. The payload can hold Push Port operational content on local disk; it is gitignored and not encrypted by this package. Kafka credentials stay in the environment. They are not CSV columns. This architecture does not list them. There is no inbound HTTP listener on this package.

#### The live-sched file is not the local timetable read model

- **Context.** `docs/future-intents/local-timetable.md` described a Dockerised database, server, and UI that would read the live-sched SQLite file. That plan was superseded in the tree (focused scan 2026-12-12).
- **Decision (as built).** `apps/local-timetable/server` owns its loader, schema, and reader in TypeScript. The live-sched package gained no reader methods. `ScheduleRepository` still cannot list every service for one calendar date or find a journey by an ordered CRS pair, and `connect` still creates a missing file, so a reader built on it would write.
- **Consequences.** There are now two independent MCA loaders and two copies of the seven-table schema (Python and TypeScript). Neither imports the other. Live-sched remains the only package with CFA daily apply. The local timetable has no CFA path in the code read.
- **Alternatives Rejected.** Add the three views as methods inside `live_sched`. Import `schedule_poc` for a query layer (blocked by the project rule).
- **Security.** Credentials are not columns in either SQLite file. A reader must not print them.

#### Local timetable: one read-only reader, two writers

- **Context.** The server serves many concurrent reads while the file can be replaced by an MCA load or updated by a Kafka overlay.
- **Decision.** `sqliteReader.ts` opens the DB `{readonly: true, fileMustExist: true}` with `busy_timeout=5000` and never writes. The only writers are `sqliteReplacer.ts` (delete and recreate, one transaction, WAL) and `overlayWriter.ts` (Kafka overlay).
- **Consequences.** Any new endpoint must read through the reader. A missing, deleted, locked, or older-schema file surfaces as the 503 failure contract below. Each request opens the DB and queries again; there is no server-side station cache.
- **Alternatives not taken.** Reads through a writable connection; in-memory caching of boards.
- **Security.** `POST /load` is unauthenticated at the Node server and can trigger a full DB replacement. The server trusts the edge (API Gateway JWT in AWS). Locally, 8080 and 8081 are exposed without auth. `docs/aws-deployment-plan.md` §3 says the Node server also verifies Cognito JWTs; no such code exists in the server source read, so the plan and the code differ. `run-server.sh` binds all interfaces, so the EC2 security group and the API Gateway JWT are the only locks.

#### Local timetable: 503 `{reason}` failure contract

- **Context.** Both clients need to tell "no database yet" from "no trains".
- **Decision.** Reader failure returns HTTP 503 `{reason: "missing" | "deleted" | "locked" | "older-schema"}`. The reasons are mirrored by `FailureBody` in `fe/src/types.ts` and `FAILURE_REASONS` in `LocalTimetableApiClient.kt`. `/board` also answers 400 when `crs` is missing; `/service` answers 404 for an unknown guid.
- **Consequences.** The TypeScript server, the web DTOs, and the Kotlin DTOs are hand-synchronised (no generated contract). A new reason or route changes all three.

#### Local timetable: `/board` returns the whole day; clients project

- **Context.** Boards need arrivals or departures, an "upcoming" window, and a row cap.
- **Decision.** `GET /board?crs=XXX[&toCrs=YYY]` returns every LM service calling at the CRS today, sorted by `boardTime`, with no mode, time window, or limit parameter (`buildBoardAnswer`, `trainViews.ts:640`). Clients do the projection: `projectStationBoard` in `fe/src/stationBoard.ts`, `projectStationVBoard` in Android `:domain` `StationVBoard.kt`, and a diverging `StationBoardProjector.kt`.
- **Consequences.** Payload and query cost grow with the services at a station (N+1 `loadCallingPoints` queries; `loadEventTagsByGuid`, `trainViews.ts:359`, scans all of `applied_updates`). `boardTimeSortKey` sorts by minutes-of-day with no overnight handling. The query does not filter on `calling_points.activity`, so operational stops can appear as board calls (check against real MCA data). Terminating and originating services are labelled client-side only. `crs` and `toCrs` are neither upper-cased nor checked against any station list on the server, so an unknown, lower-case, or non-LM CRS answers 200 with an empty `trains` list (there is no 404 for an unknown station). Projection logic is hand-ported across web, server, and Android with no shared fixtures, and the two Android projections disagree (`code-quality-assessment.md`).
- **Alternatives not taken.** A server-side mode, window, or limit; paging.

#### Local timetable: LM-only scope

- **Context.** The loader and every query are tied to one operator.
- **Decision.** Only TOC `LM` is stored (`isLmToc`, `sqliteReplacer.insertJourney`, `toc = 'LM'` in each query).
- **Consequences.** A station LM never serves returns an empty board, indistinguishable from "no services now". There is no "stations with timetable data" signal for search, and the catalogue cannot supply one (see the next decision). `OPERATOR_LM = "West Midlands Trains"` is hard-coded in `StationBoardProjector`.

#### Local timetable: three station sources with one origin and no generator

- **Context.** Name search, name display, coordinates, and layout all need station identity.
- **Decision (as built).** There is no station search or metadata endpoint, and SQLite has no `stations` table. Identity lives in three files:

| Source | Content | Consumer |
|--------|---------|----------|
| `stations.xml` (repo root, JSON) | 2,612 stations, 27 keys each (schema in `api-documentation.md`) | Android Gradle build only (`copyStationsAsset`), then Room |
| `apps/local-timetable/fe/src/stationNames.ts` | CRS to name map, 2,612 entries, sorted by CRS, no source reference or version | Web screen, name display only (`dom.ts`, 21 call sites; `stationName(crs)` falls back to the CRS) |
| `apps/local-timetable/server/data/station-geo.json` | list of 2,612 `{crs, lat, lon}` rows | Schematic layout in the server and the Lambda (`pipeline.py` `DEFAULT_GEO`) |

- **Verified relationship (2026-12-12).** The three sets are CRS-identical: zero CRS present in one and absent from another, and CRS are unique within `stations.xml`. For matching CRS, `station-geo.json` and `stations.xml` coordinates differ by no more than 0.01 degrees anywhere. Names in `stationNames.ts` equal `stations.xml` `name` for every record sampled and for all six trailing-space names (a full per-name diff was not run). So the divergence risk is drift over time, not a present mismatch: no script, version, or contract test ties the three together, and a refresh of `stations.xml` (the file is dated 2026-08-02) leaves the other two stale. The Android asset also needs a manual `STATIONS_ASSET_VERSION` bump to re-import.
- **The catalogue cannot say which stations the server serves.** `stations.xml` has no operator code `LM`: `stationOperator` is the station management brand (top counts: Northern 474, ScotRail 362, Transport for Wales 248, Great Western Railway 201, South Western Railway 179, Southeastern 165, Southern 154, Greater Anglia 136). A read-only check of the loaded local DB (`calling_points` over 14,523 journeys on the loaded sample day) found 213 distinct CRS, of which 179 are in the catalogue and 34 are not (about 7 % of the 2,612 catalogue stations have West Midlands Trains data that day). The 34 without an entry are `ALE`, `ARP`, `BPL`, `HNY`, `LIF`, `SCN`, `SGQ`, `SMW`, `WEO`, `WER` and X-prefixed codes (`XBJ`, `XCO`, `XGJ`, `XGQ`, `XHK`, `XHN`, `XIM`, `XIR`, `XMD`, `XMN`, `XOD`, `XOE`, `XOH`, `XOI`, `XON`, `XOS`, `XOZ`, `XPJ`, `XRA`, `XSW`, `XSY`, `XWI`, `XWZ`, `XYJ`). This is one loaded day in a local database; do not generalise it to other days or to the live service.
- **Data defects shared by all three copies** (6 trailing-space names, the `BUU` longitude) are recorded once in `code-quality-assessment.md`.
- **Consequences.** The web screen's search only filters trains already loaded (`matchesSearch` in `controller.ts`). Android `StationRepositoryImpl.search` does not call `ensureImported()` (unlike `getAll` and `getNearby`), so callers such as `SearchViewModel` must import first. The server cannot validate or normalise a CRS because it holds no station list.
- **Alternatives not taken.** A server station catalogue endpoint (`server/PLAN.md` sketches `GET /v1/stations`; nothing built). A slim generated asset shared by clients and server.

#### Local timetable: Kafka overlay as a worker thread beside the reader

- **Context.** Darwin Push Port updates (forecast times, platforms, cancellations) need to reach boards without a reload, while the DB file can be replaced by `/load`.
- **Decision.** `kafkaOverlay.ts` controls a worker thread (`kafkaWorker.ts`) with pause and resume messages around `/load`. The worker's `kafkaConsumer.ts` uses kafkajs (SASL/plain, `autoCommit: false`, group id from `KAFKA_GROUP_ID`) on one JSON topic. `pushPort.decodePushPort` unwraps `{bytes: "<json>"}` envelopes, and `updateItems` accepts `uR` and `sR` wrappers carrying `TS`, `schedule`, and `deactivated`. `overlayPlan.ts` plans the write purely, and `overlayWriter.ts` applies it transactionally.
- **Consequences.** Each item binds to a journey through `service_aliases` by RID, else through `service_day` by `(train_uid, calendar_date)`; an unmatched item is dropped as a "miss". Writes are `calling_points.forecast_arr` / `forecast_dep` / `platform` / `platform_suppressed` / `train_length` per TIPLOC, `service_day.cancelled`, and `journeys.status = 'deactivated'`. Every applied item also appends the full payload and event tags to `applied_updates`. Offsets are stored per partition in `kafka_offsets` in the same transaction as each message; a partition with no saved offset starts at the high watermark (live end). The overlay never touches station identity. `applied_updates` grows without a prune path, and `LiveConsumer` rethrows an apply failure inside `eachMessage`, which lets kafkajs retry or crash the group member.
- **Alternatives not taken.** Broker-managed offsets; applying outside the DB transaction.
- **Security.** Kafka credentials stay in the environment (`kafkaSettings.ts`). RDM allows one consumer per group id. Push Port payloads are stored in `applied_updates` in the unencrypted local DB.

### Improvement Opportunities

- The raw-versus-query split is the shape a later reader has to keep: MCA bytes and the zip remain the intake, the Kafka CSV remains the live intake, and `journeys` / `calling_points` / `service_day` are the reads. The live-sched package still has no calendar-day or station-pair read. Do not treat the `list_journeys()` UID fallback in `apply.py` as a read pattern; it scans every journey and can bind a `rid` to the wrong STP row. Detail is in `code-quality-assessment.md`.
- Parser copies can drift. The project rule keeps them independent for this proof of concept; a shared layout test is the check that does not collapse the packages. The same applies to the hand-ported fe, server, and Android projections, and to the three station sources.
- `server/{api,ingest,infra}` from PLAN.md are still absent. Android (`android/`) still centres on ephemeral Darwin `serviceID`.
- For release 0.5: decide where station identity lives (server endpoint versus a slim generated asset versus the 54.7 MB bundled file), whether `/board` gains a mode or window and CRS validation, how search treats stations with no timetable data, and converge the Android Station Detail board on `StationVBoard` logic instead of extending `StationBoardProjector`.

## Interaction Diagrams

### Station catalogue import and search (Android)

```mermaid
sequenceDiagram
  participant G as "Gradle copyStationsAsset"
  participant VM as "SearchViewModel"
  participant Repo as "StationRepositoryImpl"
  participant Src as "AssetStationsDataSource"
  participant P as "StationsJsonParser"
  participant Store as "StationStore and Room"
  participant Meta as "StationMetaStore"
  participant Nav as "AppNavHost"
  participant Dep as "DepartureRepositoryImpl"
  G->>G: copy repo root stations.xml to assets stations.json before preBuild
  VM->>Repo: ensureImported
  Repo->>Meta: read stations_db_version and count
  alt version equals 2 and count above 0
    Repo-->>VM: already imported
  else first use or version bump
    Repo->>Src: fetchBytes reads the whole asset
    Src-->>Repo: 54.7 MB byte array
    Repo->>P: parse with streaming JsonReader
    P-->>Repo: stations with 9 kept fields
    Repo->>Store: replaceAll deleteAll then insertAll in chunks of 500
    Repo->>Meta: setImportedVersion 2
  end
  VM->>VM: user types, 200 ms debounce
  VM->>Repo: search query
  Repo->>Store: StationDao.search LIKE on name and crs, CRS match first, limit 50
  Store-->>VM: station rows
  VM->>Nav: user picks a station
  Nav->>Dep: station detail for the CRS
  Dep->>Dep: GET /board with the CRS, see the board request flow
```

**Text fallback.** At build time Gradle copies the repo-root `stations.xml` into the app assets as `stations.json`, and a missing source file makes that copy a silent no-op. When the user opens search, `SearchViewModel` calls `ensureImported`. If the stored version is 2 and the table has rows, nothing happens. Otherwise the whole 54.7 MB asset is read into memory, streamed through `StationsJsonParser` (which keeps 9 fields and ignores 20 of the 27 keys), and written to Room with `deleteAll` then chunked `insertAll`, and the version is stored. Typing is debounced by 200 ms, then `StationDao.search` runs `LIKE '%q%'` over name and CRS (CRS matches first, limit 50). The same screen is the picker for five other flows. Choosing a station opens `station/{crs}`, which asks `DepartureRepositoryImpl` for the board from the server. The web screen has no counterpart: it only maps a CRS to a name through `stationNames.ts`.

### Local timetable board request (client to SQLite)

```mermaid
sequenceDiagram
  participant C as "Client (web screen or Android)"
  participant H as "httpServer"
  participant T as "trainViews.buildBoardAnswer"
  participant R as "sqliteReader (read only)"
  participant DB as "timetable.sqlite"
  C->>H: GET /board?crs=XXX and optional toCrs=YYY
  alt crs query parameter missing
    H-->>C: 400
  else crs present
    H->>T: buildBoardAnswer for the CRS
    T->>R: open readonly with fileMustExist and busy_timeout 5000
    T->>R: loadEventTagsByGuid scanning applied_updates
    R->>DB: LM journeys calling at the CRS for today via service_day
    T->>R: loadCallingPoints per matching service
    alt reader fails (missing, deleted, locked, older-schema)
      H-->>C: 503 with reason
    else rows read
      T-->>H: BoardAnswer for the whole day sorted by boardTime
      H-->>C: 200 JSON, gzip when 1 KB or more
      C->>C: project arrivals or departures, upcoming filter, row cap
    end
  end
```

**Text fallback.** A client calls `GET /board` with a CRS and an optional destination CRS. The server answers 400 when the CRS is missing. Otherwise `buildBoardAnswer` opens the database read-only, scans `applied_updates` for event tags, finds today's non-cancelled LM services calling at the CRS (joining `service_day`), then issues one calling-points query per service. The CRS is used as given, so an unknown or lower-case CRS simply yields an empty list. If the reader fails, the server answers 503 with a reason (`missing`, `deleted`, `locked`, or `older-schema`). Otherwise it returns the whole-day `BoardAnswer` sorted by board time, and the client projects arrivals or departures, filters to upcoming services, and caps the rows (4). On Android Station Detail the projection is `StationBoardProjector`, which takes the first N rows with no upcoming filter and departures only; the explore route board uses `projectStationVBoard`, which filters to upcoming.

### Local timetable MCA load (TypeScript)

```mermaid
sequenceDiagram
  participant C as "Client"
  participant H as "httpServer"
  participant S as "start.ts load controller"
  participant M as "mcaLoadSteps"
  participant L as "dayMcaLocator and headerGate"
  participant St as "mcaStream and cif.ts"
  participant D as "serviceDays"
  participant W as "sqliteReplacer"
  participant DB as "timetable.sqlite"
  participant Sch as "networkSchematicFile"
  C->>H: POST /load
  H->>S: start a load
  H-->>C: 202 with LoadProgress state howFar sentence
  S->>M: run load steps
  M->>L: find the one MCA file for today and check HD is F or U
  M->>St: stream 1 MiB chunks and parse CIF records
  St-->>M: LM journeys and calling points only
  M->>D: resolve service days by daysRun and STP precedence
  M->>W: replace the database
  W->>DB: delete the file, recreate schema, insert in one transaction, WAL
  S->>Sch: write network diagram after the load
  Sch->>Sch: MILP layout, geo fallback, or skip when external
  C->>H: GET /load polled
  H-->>C: LoadProgress state howFar sentence
```

**Text fallback.** `POST /load` starts the load controller and answers 202 with a progress record (`state`, `howFar`, `sentence`). The load steps locate exactly one MCA file in `/mca` whose name contains today's London date, check the HD record (`F` or `U`) and take the sequence token from the `RJTT[FC]nnn` filename, then stream the file in 1 MiB chunks through the CIF parser, which keeps only TOC LM journeys and their calling points. `serviceDays` expands each train UID over its run days and picks a winner per day by STP precedence. `sqliteReplacer` deletes the database file, recreates the schema, and inserts everything in one transaction with WAL. The schematic file is then written (MILP layout through `metro_layout.py`, the in-process geo layout as fallback, or skipped when the engine is `external` because the Lambda wrote it). The client polls `GET /load` for progress. While the file is absent or being replaced, readers see the 503 failure contract, and the Kafka worker is paused around the load. The exact call order inside the load steps is inferred from module roles.

### Local timetable Kafka overlay

```mermaid
sequenceDiagram
  participant Ctl as "kafkaOverlay (main thread)"
  participant W as "kafkaWorker (worker thread)"
  participant K as "kafkaConsumer (kafkajs)"
  participant Kafka as "RDM PubSub JSON topic"
  participant PP as "pushPort"
  participant Plan as "overlayPlan (pure)"
  participant Wr as "overlayWriter"
  participant DB as "timetable.sqlite"
  Ctl->>W: start worker
  W->>K: connect SASL plain, autoCommit off
  K->>DB: read kafka_offsets per partition
  K->>Kafka: seek saved offsets, else the high watermark
  Kafka-->>K: message
  K->>PP: decodePushPort, unwrap bytes envelope
  PP-->>K: uR or sR items with TS, schedule, deactivated
  K->>Plan: plan the write for each item
  Plan-->>K: bind by RID alias, else train_uid and calendar_date
  alt journey found
    K->>Wr: apply in one transaction
    Wr->>DB: forecast_arr, forecast_dep, platform, platform_suppressed, train_length
    Wr->>DB: service_day cancelled, journeys status deactivated
    Wr->>DB: append applied_updates with event tags, store next kafka_offsets
  else no match
    K->>K: drop the item as a miss
  end
  Ctl->>W: pause before POST /load, resume after
  Note over K: an apply failure is rethrown inside eachMessage
```

**Text fallback.** The main thread starts a worker. The worker connects kafkajs with SASL/plain and no auto-commit, reads saved offsets per partition from `kafka_offsets`, and seeks them (a partition with no saved offset starts at the live end). Each message is decoded (a `{bytes}` envelope is unwrapped) into `uR` or `sR` items carrying `TS`, `schedule`, or `deactivated`. The plan binds an item to a journey by RID alias, else by train UID and calendar date; unmatched items are dropped. A matched item is applied in one transaction that writes forecast times, platform, train length, cancellation or deactivated status, appends the payload to `applied_updates`, and stores the next offset. `/load` pauses the worker and resumes it afterwards. An apply failure is rethrown inside `eachMessage`, so kafkajs retries or the group member crashes. This is distinct from the live-sched Kafka flow below, which archives every message to CSV first.

### CIF MCA load (live-sched)

```mermaid
sequenceDiagram
  participant CLI as "live-sched load"
  participant Loader as cif_loader
  participant Id as identity
  participant Repo as ScheduleRepository
  participant DB as SQLite
  participant Docs as docs_gen
  CLI->>CLI: unlink SQLite when the path is an existing file
  CLI->>Loader: load_lm_schedules
  Loader->>Loader: parse HD TI BS BX LO LI LT ZZ
  Note over Loader: BS transaction byte is not read and feed sequence is not stored
  Loader->>Id: service_guid
  Loader->>Repo: upsert journeys and calling_points for TOC LM
  Repo->>DB: write and rebuild service_day
  CLI->>Docs: rewrite schedule-code markdown
```

**Text fallback.** `live-sched load` deletes the SQLite file when that path is an existing file. `cif_loader` parses HD, TI, BS, BX, LO, LI, LT, and ZZ. It does not read the BS transaction byte and it does not store the feed sequence. `identity` builds `service_guid`. The repository upserts journeys and calling points for TOC LM, writes them, and rebuilds `service_day`. The CLI then rewrites the schedule-code markdown.

### CFA daily apply (live-sched)

```mermaid
sequenceDiagram
  participant CLI as "live-sched cfa-update"
  participant Zip as cfa_zip
  participant Apply as cfa_apply
  participant Gate as feed_sequence
  participant Repo as ScheduleRepository
  participant DB as SQLite
  CLI->>Zip: list eligible zip files in lexicographic order
  Zip->>Apply: extract the single CFA member
  Apply->>Gate: read HD Current File Reference columns 33-39
  alt header has no three-digit run
    Gate-->>Apply: raise, then member name only if one was supplied
  else code is not stored plus one mod 1000
    Apply-->>CLI: refuse with schedule rows unchanged
  else code matches expected
    Apply->>Repo: apply N or R or D in one deferred batch
    Repo->>DB: journeys, calling_points, service_day, feed_meta
    Note over Repo,DB: R sets status back to published and clears forecast times
    Apply-->>CLI: accepted with total new override duplicate deletes
  end
  Note over CLI: a later zip that still matches the current expected code can be accepted in the same run
```

**Text fallback.** `live-sched cfa-update` lists eligible zips in lexicographic order. `cfa_zip` extracts the single CFA member. `feed_sequence` reads HD Current File Reference columns 33–39. If that field has no three-digit run, the code raises and then may take the inner member name. The zip basename is ignored. If the code is not the stored code plus one, modulo 1000, the zip is refused and schedule rows stay unchanged. If the code matches, N, R, or D run in one deferred batch against journeys, calling points, `service_day`, and `feed_meta`. R sets status back to `published` and clears forecast times. The CLI prints accepted with the new, override, duplicate, and delete totals. A later zip in the same run can still be accepted when it matches the expected code that remains.

### Kafka consume overlay (live-sched)

```mermaid
sequenceDiagram
  participant CLI as "live-sched consume"
  participant Cons as consumer
  participant Kafka as "RDM PubSub"
  participant Classify as kafka_classify
  participant CSV as csv_archive
  participant Apply as apply
  participant DB as SQLite
  participant Log as change_log
  CLI->>Cons: run_live_consumer for the duration seconds
  Cons->>Kafka: assign every partition and poll SASL_SSL
  Kafka-->>Cons: message bytes
  Cons->>CSV: append received_at offset partition topic payload
  Cons->>Classify: decode a JSON object or an envelope bytes field
  alt type is TS or schedule or deactivated and a journey resolves
    Cons->>Apply: apply the child object
    Apply->>DB: forecast columns or status or applied_updates
    Apply->>Log: append a markdown section
  else other type or JSON parse failure
    Cons->>Cons: count ignored after the CSV row is written
  end
  Cons->>DB: store next offset as message offset plus one
```

**Text fallback.** `live-sched consume` runs the consumer for the duration. The consumer assigns every partition and polls Darwin PubSub. Each message is appended to the CSV first (`received_at`, offset, partition, topic, payload). Classification decodes a JSON object or an envelope `bytes` field. When the type is `TS`, `schedule`, or `deactivated` and a journey resolves, apply writes forecast columns, status, or `applied_updates`, and appends a markdown section. Any other type, or a JSON parse failure, is counted as ignored after the CSV row exists. The consumer then stores the next offset as the message offset plus one.

### Original intended local timetable read (superseded)

The 2026-10-25 plan had a reader of the live-sched file. The built reader is the board request flow above, over its own file. The three views remain the requirements: LM journeys that run today and are not cancelled; journeys whose calling points include both CRS codes in order; the latest stop at or before now and the next stop. A deviation is a forecast that differs from the booked public time, or a journey status of `deactivated`. No module in `server/poc/live-sched` performs this read; `trainViews.ts` does.

### CIF load and identity (schedule POC — preserved)

This diagram is the prior store's picture of `server/poc/schedule/`. This run did not open that tree.

```mermaid
sequenceDiagram
  participant Demo as "demo run_demo"
  participant Loader as cif_loader
  participant Id as identity
  participant Repo as ScheduleRepository
  participant DB as SQLite
  Demo->>Loader: load_lm_schedules
  Loader->>Loader: parse TI BS BX LO LI LT ZZ
  Loader->>Id: serviceGUID
  Loader->>Repo: upsert journeys and calling_points
  Repo->>DB: write
```

**Text fallback.** On the Schedule POC, which this run did not open, the demo calls `load_lm_schedules`. The loader parses TI, BS, BX, LO, LI, LT, and ZZ, asks `identity` for `serviceGUID`, and upserts journeys and calling points through the repository into SQLite.

## Cross-references

- Inventory → `component-inventory.md`
- CLI, HTTP contracts, the seven-table lookup keys, and the `stations.xml` schema → `api-documentation.md`
- Stack and package edges → `technology-stack.md`, `dependencies.md`
- Parser drift, UID scan, board and station debt, station data defects, and test gaps → `code-quality-assessment.md`
