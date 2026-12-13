# Component Inventory — uk-rail-tracker

Product runtime and design components. AIDLC/Cursor harness and `.venv` trees excluded.

Two product lines share this repo. The original `android/` app and the `server/poc/` proofs of concept are the first. The local timetable app under `apps/local-timetable/` is the second; it was added after the 2026-10-25 scan, and the components named `Local Timetable …` below record it (focused scan 2026-12-12, widened the same day). It does not read the live-sched file; it loads and owns its own SQLite file. The repo-root station catalogue (`Station catalogue (stations.xml)`) serves the second line.

## Android Application

- **Path**: `android/` (`:app`)
- **Type**: Mobile application
- **Language**: Kotlin
- **Responsibility**: UK Rail Tracker consumer — boards, commute, journey session (M6), local persistence, location/geofence
- **Depends on**: Darwin LDB Clients; Room/DataStore; Play Services Location; stations asset from `stations.xml`
- **Health**: healthy
- **Notes**: Bulk UI/domain skimmed on a prior scan; instrumented tests disabled. Not opened since. Distinct from `Local Timetable Android App`.

## Darwin LDB Clients

- **Path**: `android/app/src/main/java/com/ukrailtracker/app/data/remote/darwin/`
- **Type**: Anti-corruption / remote adapter
- **Language**: Kotlin (OkHttp)
- **Responsibility**: OpenLDBWS arr/dep and service-details; map JSON to data layer
- **Depends on**: RDM OpenLDBWS; API keys via `local.properties`
- **Health**: healthy

## Live-sched POC

- **Path**: `server/poc/live-sched/` (`live-sched` / `live_sched`)
- **Type**: Library + CLI + tests + demo
- **Language**: Python ≥3.12
- **Responsibility**: LM CIF MCA full-refresh into SQLite; CFA zip intake with a 3-digit sequence gate and N/R/D apply; STP `service_day` rebuild; duration-bounded Kafka Push Port overlay with CSV archive and markdown change log; generated schedule-code docs
- **Depends on**: python-dotenv; confluent-kafka; stdlib sqlite3, zipfile, csv, json; pytest (dev); RDM Kafka environment settings; MCA file via `SCHEDULE_DIR`/`SCHEDULE_FILE`; CFA zips via `CFA_WATCH_DIR`
- **Health**: healthy (MCA, CFA, and JSON Kafka paths); at-risk (three CIF parsers, UID-wide journey scan, no CI or coverage gate)
- **Notes**: Deep-scanned 2026-10-25. No HTTP server and no UI. `load` deletes an existing SQLite file and does not persist feed sequence. `cfa-update` keeps the file and reads HD Current File Reference columns 33–39. Constraint: this package, and any successor, must not import `schedule_poc`. XML and Avro topic flags have no parser. `server/poc/timetable/` and `server/poc/kafka/` were not opened; live-sched only names them as path or credential-name strings. The local timetable server is not a reader of this package's file.

## Local Timetable Server

- **Path**: `apps/local-timetable/server/` (`local-timetable-server`; read deeply: `server/src/` except the modules listed in Notes, `server/package.json`, `tsconfig.json`, `Dockerfile`, `README.md`, `pnpm-workspace.yaml`)
- **Type**: HTTP service + MCA loader + Kafka overlay worker thread
- **Language**: TypeScript (Node ≥22, ESM, `strict`)
- **Responsibility**: Load an MCA (TOC `LM` only) into SQLite; serve board, service, network, network-map, station-pair, and load-progress routes over a read-only reader; 503 `{reason}` failure contract; apply Darwin Push Port updates through a worker-thread overlay (`kafka*`, `overlayPlan`, `overlayWriter`, `pushPort`); resolve service days and locate the day's MCA (`serviceDays`, `dayMcaLocator`, `mcaStream`, `headerGate`, `londonClock`); write the network schematic file (`networkSchematicFile`, `metroLayoutBridge`)
- **Depends on**: better-sqlite3; kafkajs (overlay); plain `node:http`; `server/data/station-geo.json`; Python layout engine and Lambda (schematic)
- **Health**: healthy (routes, load path, and Kafka overlay read; server board tests exist); at-risk (whole-day `/board` with N+1 queries and no CRS validation, LM-only scope, unauthenticated `POST /load`, unbounded `applied_updates`, overlay rethrow on apply failure, no CI for server tests)
- **Notes**: Does not import `schedule_poc` or `live-sched`. Only writers: `sqliteReplacer.ts` and `overlayWriter.ts`. Skimmed within `server/src/`: `networkSchematic.ts` (1,160 lines), `eventTags.ts` (first 60 lines and exports), `loadProgress.ts`, `loadProgressStore.ts`, `loadSentences.ts`, `paths.ts`. The 24 test files under `server/test/` were not read beyond names (board assertions by grep).

## Local Timetable Web Screen

- **Path**: `apps/local-timetable/fe/` (`local-timetable-fe`; read in part: `fe/src/`, plus `package.json`, `tsconfig.json`, `Dockerfile`, `nginx.conf`)
- **Type**: Static single-page web app served by nginx with an `/api/` proxy
- **Language**: TypeScript, framework-free DOM (esbuild bundle)
- **Responsibility**: Live-schedule screen, route and station LED board, network map; projects the whole-day `/board` answer client-side (`stationBoard.ts`); filters loaded trains for "search" (CRS codes and service guids only); has no station picker or name search
- **Depends on**: Local Timetable Server (`/api/*`); Cognito (AWS); `stationNames.ts` for CRS names (21 call sites in `dom.ts`)
- **Health**: healthy (board projection tested, `stationBoard.test.ts`); at-risk (no lint, type-check script not wired, 1.8 k-line `dom.ts`)
- **Notes**: `main.ts` read in full; `controller.ts` and `dom.ts` read in the station, board, and search regions (see `code-structure.md`). Skimmed: `networkMap`, `routeStrip`, `routeLiveModel`, `journeySpine`, `corridorHeat`, `mapCamera`, `cognitoAuth`, `stopTime`, `serviceLabel`, `types`, and the 12 files in `fe/test/`.

## Local Timetable Android App

- **Path**: `apps/local-timetable/android/app/` (`:app`, package `com.ukrailtracker.localtimetable`; read deeply: `data/`, `ui/search/`, `ui/station/`, `ui/navigation/`, plus the station use cases and the Nearby and Settings ViewModels)
- **Type**: Mobile application
- **Language**: Kotlin (Compose, Room, OkHttp)
- **Responsibility**: Commute app (home, nearby, search, station detail, journeys, explore, geofencing) over the local timetable API; station search over a Room copy of the bundled catalogue; search doubles as the station picker for five flows
- **Depends on**: Local Timetable Server (`API_BASE_URL`); Local Timetable Android Domain; Room; Cognito; `Station catalogue (stations.xml)` (build-time asset copy)
- **Health**: at-risk (Station Detail board is departures-only and not "upcoming" filtered; search is plain `LIKE`; 54.7 MB asset read fully into memory on first launch; `fallbackToDestructiveMigration()` on a DB that also holds `journey_log`; no tests for repositories, the station ViewModels, the parser, or `StationDao.search`; release `isMinifyEnabled = false`)
- **Notes**: Skimmed: `domain/{session,commute,location,model}`, `location`, `worker`, `service`, `auth`, `ui/{explore,home,journey,components,auth,error,theme}`, `NearbyScreen`, `SettingsScreen`, `JourneyRepositoryImpl`, `NetworkExploreRepository`, `JourneyLogRepository`, `data/remote/{dto,mapper}`, the other datastore stores, `AppContainer` (grep), `res`, `AndroidManifest.xml`; `StationDetailScreen.kt` was read to line 140 only. `StationGeofenceController` and `SelectGeofenceStations` were not read.

## Local Timetable Android Domain

- **Path**: `apps/local-timetable/android/domain/` (`:domain`; read deeply: `domain/board/` and `domain/model/{Station,BoardModels}.kt`)
- **Type**: Pure Kotlin/JVM library
- **Language**: Kotlin
- **Responsibility**: Models and projections (board, route, service detail, network merge, spine, schematic markers); mirrors the web screen's logic by hand
- **Depends on**: none outside Kotlin/JVM; consumed by the Local Timetable Android App
- **Health**: healthy (`StationVBoardTest` covers FE parity); at-risk (hand-ported logic with no shared fixtures; `StationBoardProjector` untested and hard-codes `OPERATOR_LM = "West Midlands Trains"`)
- **Notes**: Six test files in `src/test`. `map`, `network`, `route`, `service`, `spine`, `geo`, `time`, and the other `model` files were skimmed; `StationVBoard.kt` was read to line 80.

## Station catalogue (stations.xml)

- **Path**: `stations.xml` (repo root)
- **Type**: Static data asset (JSON despite the `.xml` extension)
- **Language**: JSON
- **Responsibility**: National Rail station list: 2,612 stations, each with a unique CRS, name, slug, coordinates, station operator, address, and 20 further groups (accessibility, facilities, platforms, alerts, transport links, car parks); bundled once (dated 2026-08-02)
- **Depends on**: none. Consumed at build time by `copyStationsAsset` in `apps/local-timetable/android/app/build.gradle.kts` and at first launch by `AssetStationsDataSource`, `StationsJsonParser`, and Room. Two other files (`fe/src/stationNames.ts`, `server/data/station-geo.json`) carry the same CRS set but are not generated from it
- **Health**: at-risk (6 trailing-space names; one coordinate about 100 km out; no generator or contract test for the two derived copies; no CI path filter for the file; 20 of 27 keys unused; many time-bound alerts carry `validTo` dates that have passed)
- **Notes**: Verified 2026-12-12: 2,612 unique CRS, all with coordinates; CRS-identical to the other two copies. Schema and counts are in `api-documentation.md`; the relationship and LM coverage in `architecture.md`; defects in `code-quality-assessment.md`.

## Local Timetable Schematic Tooling

- **Path**: `apps/local-timetable/server/layout/` and `apps/local-timetable/server/lambda/schematic_process/`
- **Type**: Python layout engine and AWS Lambda container
- **Language**: Python
- **Responsibility**: Off-box MCA parse and metro layout (MILP, HiGHS); the Lambda dedupes by ETag, stamps and lays out the zip, and uploads `artifacts/{day}/{mca,network-schematic.json,manifest.json}` to S3 for the host to install; also usable in-process through `metroLayoutBridge.ts` for `GET /network-map`
- **Depends on**: `metroLayoutBridge.ts` (`METRO_LAYOUT_ENGINE` = `milp` | `geo` | `external`); `station-geo.json` (`pipeline.py` `DEFAULT_GEO`); boto3 (Lambda)
- **Health**: unrated (only `handler.py`, `pipeline.py`, and `layout/README.md` were read; `metro_layout.py`, `mca_extract.py`, `mca_journeys.py`, `layout_input.py`, `schematic_post.py` were not)
- **Notes**: Committed `__pycache__/*.pyc` files under the Lambda directory. One Python test (`test_layout_input.py`, not read). Requirement versions were not read.

## Local Timetable AWS Deploy

- **Path**: `apps/local-timetable/deploy/aws/` (+ `scripts/`, `compose.yaml`)
- **Type**: Infrastructure as code and deploy scripts
- **Language**: Terraform, bash
- **Responsibility**: EC2, API Gateway (JWT), CloudFront, Cognito, S3, Lambda, budget; manual deploy via `scripts/rebuild-and-deploy*.sh`; host-side MCA intake (`apply-mca-artifacts.sh`, `ingest-mca-from-s3.sh`) and server start (`run-server.sh`, default `METRO_LAYOUT_ENGINE=external`, binds all interfaces)
- **Depends on**: Local Timetable Server; Local Timetable Web Screen
- **Health**: unrated (read: `apigateway.tf` and three shell scripts; the other Terraform files were inventoried by grep only)
- **Notes**: No CI validates Terraform. `docs/aws-deployment-plan.md` §3 and the server code disagree on JWT verification at the origin. Not to be confused with the PLAN.md harvest topology, which remains design-only.

## Schedule POC

- **Path**: `server/poc/schedule/` (`schedule-poc` 0.1.0)
- **Type**: Library + demo + tests
- **Language**: Python ≥3.12
- **Responsibility**: Offline LM CIF MCA → SQLite; `serviceGUID` identity; Kafka classify/harvest/replay overlay
- **Depends on**: stdlib sqlite3; pytest; optional dotenv/Kafka patterns from Kafka PubSub POC
- **Health**: healthy
- **Notes**: Precursor / sibling stack to Live-sched POC; harvest defaults 20 events / 2h. Not opened since the prior scan. Live-sched and the local timetable must not import it.

## Kafka PubSub POC

- **Path**: `server/poc/kafka/`
- **Type**: Exploratory scripts
- **Language**: Python 3.12
- **Responsibility**: Consume Darwin PubSub; decode/classify Push Port updates; offset store
- **Depends on**: confluent-kafka, python-dotenv, fastavro; RDM Kafka environment settings
- **Health**: at-risk
- **Notes**: No automated tests; not a deployable service. Not opened since the prior scan. Live-sched names it as the credential-name source and does not import it.

## Timetable CIF Notes

- **Path**: `server/poc/timetable/`
- **Type**: Design notes + sample data
- **Language**: Markdown / CIF
- **Responsibility**: CIF full-refresh design notes; hold MCA sample; domain notes for update-zip layout
- **Depends on**: National Rail CIF dumps (`RJTTF*.txt`, gitignored)
- **Health**: degraded
- **Notes**: Parser implementation lives in Schedule / Live-sched POCs and the Local Timetable Server, not here. A prior scan skimmed the opening of `DATA-MODEL.md` (plan versus live layers, CIF identity, STP winner, and the G43975 example the loader implements). Not opened since.

## Server Harvest Plan

- **Path**: `server/PLAN.md` (+ PDF specs under `server/`)
- **Type**: Architecture / API design
- **Language**: Markdown
- **Responsibility**: `serviceGUID`, alias model, AWS harvest topology, planned `/v1/*` (including a station table and `GET /v1/stations` that nothing implements)
- **Depends on**: Learnings from Kafka / timetable / schedule / live-sched POCs
- **Health**: design-only
- **Notes**: `server/{api,ingest,infra}` absent. Not opened since the prior scan.

## Product Documentation

- **Path**: `docs/` (+ root `README.md`, `android/docs/`)
- **Type**: Product documentation
- **Language**: Markdown
- **Responsibility**: Vision, milestones, architecture narrative, data sources, Android docs
- **Depends on**: None
- **Health**: healthy
- **Notes**: Minor drift (Retrofit vs OkHttp). Not opened since the prior scan, except `docs/data-sources.md` lines 360–415, which document `stations.xml` (9 of its 27 keys, no counts). `docs/future-intents/local-timetable.md` describes the local timetable intent; the app now exists under `apps/local-timetable/` (its own `docs/` holds the AWS plan, Kafka notes, and MCA field analysis).

## Component dependency sketch

```text
Product Documentation ──describes──► Android Application / Server Harvest Plan
Android Application ──uses──► Darwin LDB Clients ──HTTPS──► OpenLDBWS
Live-sched POC ──Kafka JSON──► Darwin PubSub
Live-sched POC ──CIF MCA file──► SQLite (own data/)
Live-sched POC ──CFA zip in watch folder──► SQLite incremental N/R/D
Local Timetable Web Screen ──HTTP /api──► Local Timetable Server ──read only──► timetable.sqlite
Local Timetable Android App ──HTTP──► Local Timetable Server
Local Timetable Android App ──uses──► Local Timetable Android Domain
Local Timetable Android App ──build-time asset copy──► Station catalogue (stations.xml)
Local Timetable Web Screen ──names only (stationNames.ts, same CRS, no generator)──► Station catalogue (stations.xml)
Local Timetable Server ──layout coordinates (station-geo.json, same CRS, no generator)──► Station catalogue (stations.xml)
Local Timetable Server ──MCA load replaces──► timetable.sqlite
Local Timetable Server ──Kafka overlay worker──► Darwin PubSub
Local Timetable Server ──layout artifacts──► Local Timetable Schematic Tooling
Local Timetable AWS Deploy ──hosts──► Local Timetable Server / Web Screen
Schedule POC ──may use transport patterns──► Kafka PubSub POC ──Kafka──► Darwin PubSub
Schedule POC / Live-sched ──CIF concepts──► (design in) Timetable CIF Notes
Server Harvest Plan ──planned API──► Android Application (future)
```

The two lines marked "same CRS, no generator" are a data relationship (identical CRS sets, copied values), not a code dependency. No component may import `schedule_poc`. The Local Timetable Server reads and writes its own file; it does not read `live_sched.sqlite`.
