# API Documentation — uk-rail-tracker

## First-party HTTP API

Two first-party surfaces exist:

- **Local timetable server** (`apps/local-timetable/server`, port 8080): 6 routes, documented below. No versioning.
- **Original app / POCs**: none. No `server/api` process and no OpenAPI surface. Live-sched exposes a CLI and a SQLite file (3 commands: `load`, `cfa-update`, `consume`).

## Local timetable HTTP API (`apps/local-timetable/server/src/httpServer.ts`)

Deep, 2026-12-12 (routes re-read at lines 100–215). Plain `node:http`. No CORS handling in the Node server (CORS `*` is configured in API Gateway). No auth in the Node server; the AWS edge enforces a JWT. Gzip for bodies of 1 KB or more. No separate API reference exists: the contract is the TypeScript types (`trainViews.ts`, `fe/src/types.ts`) and the Kotlin DTOs (`ApiDtos.kt`), kept in sync by hand.

| Route | Answer | Notes |
|-------|--------|-------|
| `GET /board?crs=XXX[&toCrs=YYY]` | `BoardAnswer { calendarDate, crs, toCrs?, trains: BoardTrain[] }` | 400 only when `crs` is missing. The only station-board endpoint. `crs` and `toCrs` are not upper-cased or validated server-side (clients upper-case); an unknown, lower-case, or non-LM CRS answers 200 with `trains: []`. No 404 for an unknown station |
| `GET /service?guid=` | `ServiceDetailAnswer` (all stops: public and forecast times, platform, train length, update log, event tags) | 404 when the guid is unknown |
| `GET /network[?since=&generation=]` | full or delta `NetworkAnswer` (today's LM trains, with `removed[]`) | |
| `GET /network-map` | pre-computed `NetworkDiagram` read from `db/network-schematic.json` (`readNetworkDiagram`) | Never computes a layout on request |
| `POST /pair` `{earlierCrs, laterCrs}` | `StationPairAnswer` (trains calling at A then B today, plus cancellation rows) | Scans every LM journey and loads its calling points |
| `GET /load`, `POST /load` | `LoadProgress {state, howFar, sentence}` | POST answers 202 and starts an MCA load; unauthenticated at the Node server |

**Failure contract.** Reader failure answers 503 with `{reason: "missing" | "deleted" | "locked" | "older-schema"}`. Mirrored by `FailureBody` in `fe/src/types.ts` and `FAILURE_REASONS` in `LocalTimetableApiClient.kt`. New endpoints must follow it (rationale in `architecture.md`).

**No station search or station metadata endpoint exists.** Station name and search data are client-side or file data only; the three sources, their verified relationship, and the schema of the catalogue are below and in `architecture.md`.

**Board response shape** (`trainViews.ts`). A `BoardTrain` is `{serviceGuid|null, trainUid?, originCrs, destCrs, statusLabel, problem, delayMinutes, reachedCrs, nextCrs, boardTime, board:{publicArr, publicDep, forecastArr, forecastDep, arr, dep, platform, platformSuppressed, trainLength}, eventTags, cancellationLabel?}`. There is no mode, time window, or limit parameter. The response is every non-cancelled LM service calling at the CRS today (`calling_points JOIN journeys JOIN service_day`, `cancelled = 0`, `toc = 'LM'`, `cp.crs = ?`; `buildBoardAnswer`, `trainViews.ts` lines 625–760), sorted by `boardTime`, plus cancellation rows with `serviceGuid = null` and `cancellationLabel: "cancelled"` (filtered by `toCrs`). `statusLabel` values are `"on time"`, `"delayed"`, `"cancelled"`, `"deactivated"`; `problem` is derived from forecast mismatch only. Clients do the arrivals or departures projection, the "upcoming" filter, and the row cap of 4: `projectStationBoard` (`fe/src/stationBoard.ts`), `projectStationVBoard` (Android `:domain`), and `StationBoardProjector` (Android Station Detail, diverges; see `code-quality-assessment.md`). Cost and sorting caveats are recorded once in `architecture.md`.

**Internal Android contracts.**

- `StationRepository` (`ensureImported`, `count`, `getByCrs`, `search`, `getAll`, `getNearby`).
- `DepartureRepository.getBoard(crs, forceRefresh, filterCrs, filterType, numRows)`; `forceRefresh`, `filterType`, and the cache paths are legacy OpenLDBWS parameters that are ignored or unused (`numRows` defaults to 10).
- Nav routes (`AppNavHost.kt`, read in full): `home`, `nearby`, `journeys`, `settings`, `search`, `station/{crs}`, `explore/network`, `explore/route/station/{crs}`, `explore/route/train/{guid}`, `explore/pair/{a}/{b}`, `journey_plan`, `journey_options/{o}/{d}`, `journey_detail/{o}/{d}/{id}`.
- Five `pick_*` routes reuse `SearchRoute` as a station picker (favourite, commute window, walk-up override, journey origin and destination) and return the result through `savedStateHandle`.
- `API_BASE_URL` defaults to `http://10.0.2.2:8080`.

**External dependencies of this API.** Darwin Push Port via Kafka (`kafkajs`; the feed allows one consumer per group id); AWS Cognito (Hosted UI OAuth bearer tokens in both clients); API Gateway, S3, SSM, ECR/Lambda.

### AWS edge contract

`deploy/aws/terraform/apigateway.tf` defines a single `ANY /api/{proxy+}` route, JWT-authorised by Cognito, forwarding to `http://<eip>:8080/{proxy}` with a path rewrite. The fe reaches it through CloudFront. Locally the fe nginx proxies `/api/` to `server:8080`. `docs/aws-deployment-plan.md` §3 says the Node server also verifies Cognito JWTs; the server code read does not.

### Local timetable SQLite schema (`server/src/sqliteSchema.ts`)

Seven tables: `journeys`, `calling_points` (index `idx_calling_crs`), `service_day`, `service_aliases`, `feed_meta`, `kafka_offsets`, `applied_updates`. No `stations` table. The reader opens `{readonly: true, fileMustExist: true}` with `busy_timeout=5000` and never writes. Writers: the loader (`sqliteReplacer.ts`: delete and recreate on each load, one transaction, WAL) and the Kafka overlay (`overlayWriter.ts`). The board query does not filter on `calling_points.activity`.

### Local timetable Kafka overlay contract

Worker-thread consumer (`kafkaWorker.ts`, `kafkaConsumer.ts`, `kafkaSettings.ts`, `kafkaOverlay.ts`); decision and failure behaviour are in `architecture.md`.

- One JSON topic via kafkajs, SASL/plain, `autoCommit: false`, group id from `KAFKA_GROUP_ID`. Settings are read from the environment (the optional `../../.env` in `compose.yaml`); names of credentials are not repeated here (the live-sched table below lists the shared `KAFKA_*` names).
- Envelope: `decodePushPort` unwraps `{bytes: "<json>"}`. `updateItems` accepts wrapper keys `uR` and `sR` carrying `TS`, `schedule`, and `deactivated`.
- Binding: `service_aliases` by RID, else `service_day` by `(train_uid, calendar_date)`. Unmatched items are dropped.
- Writes: `calling_points.forecast_arr` / `forecast_dep` / `platform` / `platform_suppressed` / `train_length` per TIPLOC; `service_day.cancelled`; `journeys.status = 'deactivated'`; the full payload and event tags appended to `applied_updates`.
- Offsets: per partition in `kafka_offsets`, stored in the same transaction as each message; a partition with no row starts at the high watermark.
- Control: pause and resume messages around `POST /load`.

### Local timetable day and MCA intake contract

- `serviceDays.resolveServiceDays`: expands a train UID by CIF `daysRun` over `[dateRunsFrom, dateRunsTo]` and picks one winner per `(train_uid, calendar_date)` by STP precedence (C cancels, then O, P, N).
- `dayMcaLocator.locateDayMca`: exactly one file in `/mca` whose name contains today's London `YYYYMMDD`. `londonYyyymmdd` is defined twice (`londonClock.ts` and `dayMcaLocator.ts`).
- `headerGate`: HD record must be `F` or `U` (column 47); the sequence token comes from the `RJTT[FC]nnn` filename. `mcaStream` reads in 1 MiB chunks with progress.
- Schematic: `writeNetworkDiagram` runs after a load (`METRO_LAYOUT_ENGINE` = `milp` | `geo` | `external`) and writes `db/network-schematic.json` atomically.
- AWS intake: S3 event → Lambda `handler.py` (ETag dedupe via `artifacts/latest/manifest.json`; uploads `artifacts/{day}/{mca,network-schematic.json,manifest.json}`) → SSM → `apply-mca-artifacts.sh` (pull MCA to `/mca`, `POST /load`, poll, install the schematic). Manual variant: `ingest-mca-from-s3.sh`.

## Station catalogue data contract (`stations.xml`)

The catalogue is data, not an API, so its contract is recorded here once. Facts below are verified with a JSON parser unless marked otherwise.

**What it is.** A JSON file despite the `.xml` extension (`{"stations": [...]}`), pretty-printed with a 2-space indent: 54,741,884 bytes (about 54.7 MB, 52 MiB), 1,459,683 lines, dated 2026-08-02, tracked in git. Source per `docs/data-sources.md` (decision log 2026-08-02): National Rail Knowledgebase stations content, bundled once. About 21 KB per record on average; HTML-formatted notes and accessibility text dominate. The root has one key, and every one of the 2,612 station objects has the same 27 top-level keys. `docs/data-sources.md` documents only 9 of those 27 and gives no counts.

**Identity and quality.**

- 2,612 stations, every one with a non-null `crsCode` of the form `[A-Z]{3}`; all 2,612 CRS are unique. Every station has a numeric `location` latitude and longitude (latitudes lie in 49–62). Names are pure ASCII (HTML entities occur only in notes and alert HTML). Defects (six trailing-space names, one wrong longitude, pseudo-station CRS, an unreliable `sixteenCharacterName`) are recorded once in `code-quality-assessment.md`.
- `nationalLocationCode` is always present as a string: 2,520 are six digits and 92 are four digits with a leading zero that matters (for example `"0990"`).
- `minimumConnectionTime` is an integer on every station (0 occurs).
- There is no mode field. The catalogue is the National Rail station list, so effectively all entries are rail stations. `stationOperator.operatorCode` is non-null for all 2,612 and is a station-management brand code, never `LM` (code samples: `WM` 119, `LN` 37); by name the largest operators are Northern 474, ScotRail 362, Transport for Wales 248, Great Western Railway 201, South Western Railway 179, Southeastern 165, Southern 154, Greater Anglia 136.

**Schema and population (of 2,612).**

| Key | Shape | Populated |
|-----|-------|-----------|
| `changeHistory` | `{changedBy, lastChangedDate}` | all |
| `name` | string | all |
| `slug` | string `[a-z0-9-]+` (uniqueness not verified) | all |
| `sixteenCharacterName` | string | all |
| `crsCode` | 3 upper-case letters | all (unique) |
| `nationalLocationCode` | string, six or four digits | all |
| `minimumConnectionTime` | integer | all |
| `address` | `{addressLine1..5, postcode}` (lines 4 and 5 often null) | all |
| `location` | `{latitude, longitude}` numbers | all |
| `stationOperator` | `{name, slug, operatorCode}` | all |
| `toiletsAndChanging` | object | all |
| `stationAccessibility` | object (`stepFreeCategory`, `ticketBarriers`, `trainRamp`, `tactilePaving`, `inductionLoop`, `wheelchairsAvailable`, `passengerAssistance`, ...) | all |
| `staffAssistance` | object | all |
| `loungesAndWaiting` | object | all |
| `stationFacilities` | object (wifi, refreshments, shops, `requestStop`, `limitedService`, ...) | all |
| `cycling` | object | all |
| `staffingLevel` | "Full Time" / "Part Time" / "Unstaffed" / null (Full 464, Part 921, Unstaffed 1,226; the one null is Balgray, not yet open) | 2,611 |
| `ticketBuying` | object or null | 2,611 |
| `carParks` | object or null | 2,595 |
| `transportLinks` | `{replacementBus, bus, underground, airport, port, carHire, taxi}` or null | 2,604 |
| `lifts` | object or null | 2,579 |
| `helpAndSupport` | object or null | 2,579 |
| `platformFacilities` | `{numberOfPlatforms, platforms[{name,...}], ...}` or null; `numberOfPlatforms` numeric wherever present | 2,575 |
| `stationMap` | `{name, url}` or null | 2,573 |
| `informationServices` | object or null | 1,998 |
| `dropOffPickUp` | object or null | 1,494 |
| `stationAlerts` | array of `{name, title, validFrom, validTo, alertText (HTML)}` or null | 413 non-null (2,199 null); 427 alert items, 352 with `validTo: null` |

There are 4,100 null top-level values in total, matching the per-key counts. A station therefore always has a name, CRS, coordinates, operator, and the sixteen "all" keys above. Alerts are time-bound (`validFrom` and `validTo` are ISO strings without a zone) and include closed or not-yet-open states; the snapshot is from early August 2026, so many `validTo` dates have passed. 110 stations carry a non-null `stationFacilities.limitedService` or `requestStop` (seasonal, withdrawn, "only two trains a day"). No code reads alerts, facilities, platforms, `minimumConnectionTime`, `ticketBuying`, `transportLinks`, `lifts`, or `carParks`.

**Consumption (the only repo-wide references in code or config are three).**

1. `android/app/build.gradle.kts` task `copyStationsAsset` (type `Copy`) copies `rootProject.file("../../../stations.xml")` to `app/src/main/assets/stations.json`; `preBuild` depends on it; the copy is git-ignored (`android/.gitignore`). A missing source is a silent no-op, so the build succeeds and the app fails at runtime.
2. `AssetStationsDataSource.kt` opens `"stations.json"` and reads the whole asset with `readBytes()`.
3. `StationsJsonParser.parse` (streaming `JsonReader`) keeps: `crsCode`, `name`, `location.latitude/longitude`, `stationOperator.name/operatorCode`, `address` (flat map re-serialised as a JSON string), a four-field accessibility summary (`stepFreeCategory.category`, `trainRamp.available`, `tactilePaving`, `wheelchairsAvailable`, plus `toiletsAndChanging.toilets.accessibleToiletsAvailable` merged in), and `stationMap.url`. It ignores 20 of the 27 keys (including `slug`, `sixteenCharacterName`, `nationalLocationCode`, `minimumConnectionTime`, `stationAlerts`, `staffingLevel`, `platformFacilities`, `stationFacilities`). It drops a station if CRS or name is blank or a coordinate is missing (zero such rows today), and it does not trim names. It calls `nextString()` on `crsCode`, `name`, and the operator fields, so a null would throw (none exist today).
4. `StationStore.replaceAll` (`deleteAll`, then `insertAll` in chunks of 500) into Room table `stations` (PK `crs_code`, index on `(latitude, longitude)`, `OnConflictStrategy.REPLACE`, so a duplicate CRS would silently collapse). The gate is `StationMetaStore` key `stations_db_version == STATIONS_ASSET_VERSION (2) && count > 0`. `StationMappers.toDomain` re-parses the address and accessibility JSON on every mapping.
5. Readers of the table: `SearchViewModel` (also the picker for five flows), `StationDetailViewModel`, `NearbyViewModel` through `GetNearbyStationsUseCase` (bounding box ±50 km, then ±200 km, else the whole table, then haversine), `HomeViewModel` and `SettingsViewModel` (name lookup), `DepartureRepositoryImpl` (destination name, one Room query per row), and geofencing (`SelectGeofenceStations` and `StationGeofenceController` not read).

Docs that mention the file: `docs/README.md`, `docs/data-sources.md`, `docs/data-model.md`, `docs/architecture.md`, `docs/impl/local-timetable-android.md`, `docs/m0-m1-nearby-plan.md`, `docs/milestone-roadmap.md`, `docs/product-vision.md`, `server/PLAN.md` (plans a future `station` table and `GET /v1/stations`; nothing built), and the root `README.md`. The server, the web screen, `:domain`, and every test do not read it.

**Search contract today (Android `StationDao.search`).** `LIKE '%q%'` over `name` and `crs_code` (SQLite ASCII case-insensitive), CRS matches first, limit 50, 200 ms debounce in `SearchViewModel`. `%` and `_` in user input are not escaped. No tokenisation, accent folding, slug or 16-character-name matching, or popularity ranking. The web screen has no name search: `matchesSearch` in `controller.ts` matches `serviceGuid`, `originCrs`, `destCrs`, `reachedCrs`, and `nextCrs` substrings only, and the two pair fields are `maxlength: "3"` CRS inputs.

The other two copies of the identity data (`stationNames.ts`, `station-geo.json`) and their verified relationship to this file are in `architecture.md`.

## External REST — RDM OpenLDBWS (Android)

Preserved from the prior store. The Android clients were not reopened. This is the original `android/` app; the local timetable Android app does not call OpenLDBWS (its `getBoard` parameters are legacy leftovers).

| Client | Method / path | Auth | Notes |
|--------|---------------|------|-------|
| `OpenLdbWsApi.kt` | `GET …/GetArrDepBoardWithDetails/{crs}` | header `x-apikey` | Query: `numRows`, `filterCrs`, `filterType`, `timeOffset`, `timeWindow` |
| `OpenLdbServiceDetailsApi.kt` | `GET …/GetServiceDetails/{serviceId}` | header `x-apikey` | Service detail product |

Transport: OkHttp 4.12.0 (no Retrofit dependency in Gradle).

## External Kafka — RDM Darwin PubSub

Scripts under `server/poc/kafka/` (`consume`, `timestamp-consumer`, metadata helpers) are prior-scan coverage: SASL_SSL/PLAIN; JSON/XML/Avro topics. Credentials via `.env` (gitignored); see `.env.example`. That tree was not reopened.

Live-sched `live-sched consume` uses the same PubSub family via `confluent-kafka`. The local timetable server uses `kafkajs` (contract above) and reads `KAFKA_*` from the optional `../../.env` in `compose.yaml`.

| Setting | Contract |
|---------|----------|
| Required env | `KAFKA_BOOTSTRAP_SERVERS`, `KAFKA_CONSUMER_KEY`, `KAFKA_CONSUMER_SECRET`, `KAFKA_GROUP_ID` |
| Optional env | `KAFKA_SSL_CA_LOCATION`, `KAFKA_TOPIC_JSON`, `KAFKA_TOPIC_XML`, `KAFKA_TOPIC_AVRO` |
| Protocol | `SASL_SSL`, mechanism `PLAIN`, `enable.auto.commit=false`, `auto.offset.reset=latest` |
| `--format` | `json` (default), `xml`, or `avro`. Selects which topic env var is required. `kafka_classify.py` parses JSON only. XML and Avro have no parser in this package. |
| Read position | The consumer lists the topic and assigns every partition. It does not subscribe. A partition with a `kafka_offsets` row seeks to `next_offset`. A partition with no row seeks to the live end. |
| Resume write | After the CSV append and apply-or-ignore, stored offset is `message.offset + 1`. Ctrl+C keeps offsets for messages already handled. |
| `load` interaction | Deleting the SQLite file drops `kafka_offsets`, so the next `consume` starts at the live end again. |

Per message, in order: append the CSV row (`received_at`, `offset`, `partition`, `topic`, `payload`), including undecodable text; decode a raw dict, a JSON object, or an envelope whose `bytes` field is a JSON string; classify keys under wrapper `uR` or `sR`. Known types include `schedule`, `deactivated`, `association`, `scheduleFormations`, `TS`, `formationLoading`, `serviceLoading`, `trainOrder`, `OW`, `trainAlert`, `trackingID`, `alarm`, `stationInformation`. The apply set is only `TS`, `schedule`, and `deactivated`.

Journey resolution: `rid` alias in `service_aliases`, else `(uid, ssd)` through `service_day`, else the first `journeys` row with that `train_uid` from a full `list_journeys()` scan. `ssd` of `YYYY-MM-DD` is normalised to `YYMMDD`. There is no separate TOC check on this path; the journey must already be in the store. The full-table fallback is called out in `code-quality-assessment.md`.

`TS` writes `calling_points.forecast_arr` / `forecast_dep` from `at`, then `et`, then `wet` (first four digits) for a matching TIPLOC. Booked `public_arr` / `public_dep` stay. `schedule` does not change timetable rows; the child is stored on `applied_updates`. `deactivated` sets `journeys.status` from its previous value (default `published`) to `deactivated`. `overlay_calling_point_times` looks up `service_guid` and `tiploc` with `fetchone`, so a repeated TIPLOC updates one row. The method arguments are named `public_arr` and `public_dep`; the columns written are `forecast_arr` and `forecast_dep`.

## Library / CLI surface — Live-sched POC (non-HTTP)

Deep (2026-10-25). Package version `0.1.0`. Command count: 3.

| Command | Behaviour | Exit |
|---------|-----------|------|
| `load` | Resolve the MCA from `--mca` or `SCHEDULE_DIR`/`SCHEDULE_FILE`. Default file is `server/poc/timetable/RJTTF944MCA.txt`. A relative `SCHEDULE_DIR` resolves from the workspace root. Delete the existing SQLite file when the path is an existing file. Stream-parse and persist LM rows. Rewrite `docs/schedule-code-summary.md` and `docs/schedule-code-algorithms.md`. | 0 on success. 1 when the file is missing. |
| `cfa-update` | One-shot scan of `--watch` or `CFA_WATCH_DIR` (default `server/poc/live-sched/data/cfa-inbox`). Does not delete the database. Does not register a filesystem watcher. Prints labeled lines per zip (`zip`, `status`, `sequence`, `expected`, `reason`, and on accept `total`/`new`/`override`/`duplicate`/`deletes`). | 0 when every zip is accepted or the folder is empty (`status: nothing`). 1 when any zip is refused or failed, or the watch folder is missing. |
| `consume` | Load Kafka settings or exit 1. Run for `--duration` seconds (default 3600). Archive every message, apply matching LM updates, append `output/db-changes.md`. | 0 after the duration, an exhausted source, or Ctrl+C. |

Flags confirmed: `load` takes `--mca`, `--env`, `--db`, `--docs`. `cfa-update` takes `--db`, `--env`, `--watch`, `--seed`. `consume` takes `--db`, `--env`, `--duration`, `--csv`, `--change-log`, `--format` (`json`, `xml`, `avro`; default `json`). Default database path is `server/poc/live-sched/data/live_sched.sqlite`.

`load` and `cfa-update` are separate paths. A full replace drops `kafka_offsets` and `feed_meta` with the file. A CFA run keeps existing rows and rebuilds `service_day` only for UIDs it touched.

### CFA intake and sequence

Eligible files are `*.zip` in lexicographic order. Non-zips are ignored. Zips stay in the folder after accept, refuse, and failure. Exactly one CFA member is required. Accepted names are `*.CFA`, `*.cfa`, and `*CFA.txt` (for example `RJTTC991CFA.txt`). Companion members such as `*DAT.txt` and `RJTTF991FLF.txt` (also `MSN`, `REJ`, `SET`, `TSI`, `ZTR` in the zip test) are ignored. Zero or more than one CFA member fails that zip. Bytes are decoded as UTF-8 with replacement characters. An HD record is required.

Sequence gate in `feed_sequence.py` and `cfa_apply.py` `apply_cfa_bytes`, before `begin_batch`:

- Stored previous code: `feed_meta.key = 'feed_sequence'`. Empty store seeds `990` (`FEED_SEQUENCE_SEED` or `--seed`, default `990`). `get_feed_sequence` commits that seed when the key is absent.
- Expected code: previous + 1, modulo 1000, zero-padded to three digits (`999` → `000`).
- Actual code: HD Current File Reference, CIF columns 33–39 (0-based slice `[32:39]`). The field must contain a three-digit run. A header shaped like the full MCA `DFTTISD` reference raises. Only then, if a member name was supplied, the code is taken from that member (`RJTTC991CFA.txt` and `RJTTC991.CFA` both yield `991`). The zip basename is ignored. Confirmed in `tests/test_cfa_apply.py` (`test_member_name_sequence_when_hd_has_no_digits`, zip name `timetable_update_991.zip`).
- Mismatch raises `ValueError` (`sequence refuse: expected …, got …`) and does not change schedule rows or the stored sequence.
- `process_watch_folder` still attempts later zips after a refuse. A later zip that matches the still-current expected code can be accepted in the same run. Status strings are `accepted`, `refused`, `failed`, `nothing`. `refused` is chosen when the error text contains `sequence refuse` or `HD`.

Per-schedule rules after the gate, inside one deferred batch. A later error rolls the batch back, including the sequence update written in that batch.

- `BS` transaction at `[2:3]`: `N`, `R`, or `D` (default `N`). Other BS fields match the loader: UID `[3:9]`, date from `[9:15]`, date to `[15:21]`, days `[21:28]`, STP `[79:80]` default `P`.
- `BX` TOC at `[11:13]`. Non-delete drafts whose TOC is not `LM` are skipped.
- `D` has no TOC check. A delete counts only when `(train_uid, date_from, stp)` is already in `journeys`.
- `N` when that identity exists increments `duplicate` and does not write. `N` when it is absent inserts and counts as `new`.
- `R` upserts the journey and replaces calling points. If the existing identity's `service_guid` differs, the old guid is deleted first. Counts as `override`. `upsert_journey` overwrites `status`. `_build_journey` leaves `status` at the default `published`. `replace_calling_points` deletes every stop for the guid and inserts the new points with null forecasts. An `R` therefore clears a `deactivated` status and any TS overlay on that journey.
- A draft that cannot form a guid is logged and not counted.
- Origin and destination CRS on a daily file are filled from `calling_points` already stored by the MCA load, then from any TI records if the file contains them. LO/LI/LT lines look up TIPLOC `[2:9]`.

Full-load `HANDLED_CODES` are `HD`, `TI`, `BS`, `BX`, `LO`, `LI`, `LT`, `ZZ`. The full-load path does not read the BS transaction byte and does not persist `feed_sequence`.

### Live-sched SQLite query contract

`live_sched/db.py` defines 7 tables (the same table names the TypeScript server's schema uses). `init_schema` is `CREATE TABLE IF NOT EXISTS` plus four indexes: `idx_journeys_uid_date` on `(train_uid, run_date)`, `idx_service_day_guid`, `idx_aliases_guid`, and `idx_calling_guid`. There is no index on `service_day.calendar_date` or `calling_points.crs` in this package. There is no migration history. Foreign keys are on. `calling_points`, `service_day`, and `service_aliases` cascade on journey delete. `applied_updates.service_guid` references `journeys` without `ON DELETE CASCADE`. `delete_journey` deletes the journey row only, so a journey that already has `applied_updates` rows cannot be deleted while foreign keys are on. Dates are `YYMMDD` text. Times are `HHMM` text. `connect` sets `row_factory` to `sqlite3.Row` and `PRAGMA foreign_keys = ON`. `connect` creates a missing database file.

| Lookup | Table | Key |
|--------|-------|-----|
| Journey by stable id | `journeys` | `service_guid` primary key. Form `SVC-{originCrs}{destCrs}{runDateYYMMDD}{originStdHHMM}` from `identity.py`. Example `SVC-CREBHM2605170925` in `tests/test_db.py`. `run_date` is CIF `date_runs_from`, not each operating day. |
| CIF identity | `journeys` | Unique `(train_uid, run_date, stp_indicator)`. Index `(train_uid, run_date)`. |
| What runs on a calendar day | `service_day` | Primary key `(train_uid, calendar_date)` → `service_guid`, or `cancelled=1`. |
| Stops in order | `calling_points` | `(service_guid, seq)`. Booked public times plus nullable forecast columns. `crs` is NULL when the TIPLOC map has no code. `seq` is 0-based LO/LI/LT order. `activity` is `origin`, `call`, `pass`, or `destination`. |
| Darwin running id | `service_aliases` | Primary key `(alias_type, alias_value)`; type `rid`. |
| LM UID set | `journeys` | `SELECT DISTINCT train_uid` where `toc = 'LM'`. |
| Last feed code | `feed_meta` | `key = 'feed_sequence'`. |
| Kafka resume | `kafka_offsets` | Primary key `(topic, partition)` → `next_offset`. |
| Applied live payload | `applied_updates` | Append-only; `payload_json` is the raw child object. |

Read methods on `ScheduleRepository`: `get_journey`, `get_service_day`, `get_journey_by_uid_date`, `get_journey_by_cif_identity`, `list_journeys`, `list_calling_points`, `resolve_alias`, `known_lm_uids`. `list_journeys` orders by `service_guid` and has no date predicate.

`service_day` expands each schedule window (`date_runs_from`..`date_runs_to` where the Monday–Sunday `days_run` bit is set; weekday index 0 is Monday) and picks one winner per `(train_uid, calendar_date)`: `C` cancels the day and stores `service_guid` NULL with `cancelled` 1; else `O`, else `P`, else `N`. Ties on the same STP letter pick the lowest `service_guid`. An unknown STP letter falls through to the lowest guid among remaining candidates. The G43975 case is the prior store's reading of `tests/test_service_day.py`: on `261213` the overlay wins; on the next Sunday `261220` the permanent schedule wins. Both schedule rows stay in `journeys`. That test body was not opened.

Library entry points used by the CLI and tests: `load_lm_schedules`, `apply_cfa_bytes`, `process_watch_folder`, `ScheduleRepository`, `apply_payload`, `process_message_stream`, `run_live_consumer`, `resolve_schedule_path`, `load_kafka_settings`.

### Gaps in the live-sched package (the local timetable server fills them itself)

These are contract holes in the Python package, not HTTP routes. The TypeScript server answers the same questions in `trainViews.ts` (calendar-day services, ordered CRS pairs, a read-only open).

- No method lists every service for one calendar date. "Today" is `service_day.calendar_date`, not `journeys.run_date`.
- No method finds a journey by an ordered pair of CRS codes. `origin_crs` and `dest_crs` are the whole-journey ends.
- No index supports "all rows for this calendar date" or "stops with this CRS".
- `connect` creates a missing file. `init_schema` is additive only. `get_feed_sequence` commits seed `990` when `feed_meta` is empty. A reader that calls those helpers writes.
- Two different flags mean "not running as planned": `service_day.cancelled` (STP cancellation, often with a null guid) and `journeys.status = 'deactivated'` (live overlay).
- CFA `R` resets `status` to `published` and drops forecast times. `load` deletes the file.
- A later CFA `D` or guid-changing `R` can fail while foreign keys are on if `applied_updates` still points at the journey.
- The UID-wide `list_journeys()` fallback can attach a live message to another schedule with the same UID.
- `feed_meta.feed_sequence` is the last accepted code. That code can come from the inner member name when the HD field has no digits.

## Library surface — Schedule POC (non-HTTP)

Preserved from the prior store. The package was not reopened. Live-sched must not import it.

| Entry | Role |
|-------|------|
| `load_lm_schedules` | Stream-parse LM CIF MCA → SQLite |
| `harvest_lm_events` / `replay_records` | Kafka overlay apply |
| `ScheduleRepository` + sqlite schema | `journeys`, `calling_points`, `applied_updates`, `service_aliases` |
| `identity` | `serviceGUID` form `SVC-{origin}{dest}{YYMMDD}{HHMM}` |

## Planned REST (not implemented)

From `server/PLAN.md` §8: `/v1/stations`, `/boards/{crs}`, `/services/{serviceGUID}`, `/services/{serviceGUID}/live`, `/routes/...`, `/services/resolve`, `/health`. Note that the shipped local timetable server already offers `/board` and `/service` on its own contract, with no `/v1` prefix and no stations route.

## Cross-references

- Components → `component-inventory.md`
- Transaction flows, the three station sources, and the decisions behind these contracts → `architecture.md`
- Scale of a full MCA pass → `architecture.md` (Data Flow)
- Board and station debt, station data defects → `code-quality-assessment.md`
