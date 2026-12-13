## Developer Code Scan Results

Repo: `uk-rail-tracker` (project-root, unrecorded, no `--repo`). Revision 2 of the developer scan (human feedback: "Widen the scan, including stations.xml"). Scan date 2026-12-12. Git commit `f129fc77288e7f1335de54497d7af4eb936f28a8` (`git rev-parse HEAD`). Working tree: `apps/local-timetable` has no tracked modifications. The only untracked item under it is `apps/local-timetable/scripts/__pycache__/` (not git-ignored). Other dirty paths are `aidlc/` and `.cursor/`.

This file replaces the attempt-1 handoff and stands alone. Corrections to attempt 1:
- `stations.xml` is now inspected (attempt 1 could not).
- The commit hash is now captured.
- The catalogue size is 2,612 stations, not "~3 k".
- Android test claims are re-verified by listing the test directories.
- The Kafka overlay, `serviceDays`, `dayMcaLocator`, `mcaStream`, `headerGate`, the schematic bridge, the FE station/board wiring and the Android search/nearby/settings/navigation slices have moved from skimmed to analysed.

Environment note: during this revision the shell guard rejected several commands. Rejected: `python3`, `sqlite3`, `git log`, `rg -o ... -r` listings of `stations.xml`, PCRE/multiline `rg`, `for` loops and some multi-clause `rg` patterns. Counts via `rg -c` and the Read/Grep tools worked. Consequences are flagged where they limit a finding (SQLite CRS coverage not inspected; CRS uniqueness in `stations.xml` not proven).

### Scan Coverage
Snapshot paths: `server/poc/live-sched`, `apps/local-timetable`, `stations.xml`. Deep entries are files or directories whose source was actually read. "(attempt 1)" marks files read in the earlier pass and carried forward without a full re-read.

- **Analyzed deeply**:
  - `stations.xml` (JSON; schema, counts and quality via `rg -c`, the Read/Grep tools, head/tail and sampled records; never read whole)
  - `apps/local-timetable/server/src/httpServer.ts` (routes re-read, lines 100-215)
  - `apps/local-timetable/server/src/trainViews.ts` (board / network / pair / service queries; `buildBoardAnswer` lines 625-760 re-read; the rest is attempt 1)
  - `apps/local-timetable/server/src/stopTime.ts` (attempt 1)
  - `apps/local-timetable/server/src/sqliteSchema.ts` (attempt 1)
  - `apps/local-timetable/server/src/sqliteReader.ts` (attempt 1)
  - `apps/local-timetable/server/src/sqliteReplacer.ts` (attempt 1)
  - `apps/local-timetable/server/src/cif.ts` (attempt 1)
  - `apps/local-timetable/server/src/mcaLoadSteps.ts` (attempt 1)
  - `apps/local-timetable/server/src/start.ts` (attempt 1)
  - `apps/local-timetable/server/src/main.ts` (attempt 1)
  - `apps/local-timetable/server/src/index.ts`
  - `apps/local-timetable/server/src/stationGeo.ts`
  - `apps/local-timetable/server/src/kafkaConsumer.ts`
  - `apps/local-timetable/server/src/kafkaOverlay.ts`
  - `apps/local-timetable/server/src/kafkaWorker.ts`
  - `apps/local-timetable/server/src/kafkaSettings.ts`
  - `apps/local-timetable/server/src/overlayPlan.ts`
  - `apps/local-timetable/server/src/overlayWriter.ts`
  - `apps/local-timetable/server/src/pushPort.ts`
  - `apps/local-timetable/server/src/serviceDays.ts`
  - `apps/local-timetable/server/src/dayMcaLocator.ts`
  - `apps/local-timetable/server/src/mcaStream.ts`
  - `apps/local-timetable/server/src/headerGate.ts`
  - `apps/local-timetable/server/src/londonClock.ts`
  - `apps/local-timetable/server/src/networkSchematicFile.ts`
  - `apps/local-timetable/server/src/metroLayoutBridge.ts`
  - `apps/local-timetable/server/lambda/schematic_process/handler.py`
  - `apps/local-timetable/server/lambda/schematic_process/pipeline.py`
  - `apps/local-timetable/server/layout/README.md`
  - `apps/local-timetable/server/package.json`, `server/tsconfig.json`, `server/Dockerfile`, `server/README.md`, `server/pnpm-workspace.yaml` (attempt 1)
  - `apps/local-timetable/fe/src/stationBoard.ts`
  - `apps/local-timetable/fe/src/main.ts` (full read)
  - `apps/local-timetable/fe/src/apiClient.ts` (attempt 1)
  - `apps/local-timetable/fe/src/controller.ts` (exports inventoried for the whole 1,236-line file; read in full: 390-470, 593-818, 902-916; lines 74-170, 400-410, 985-1040 from attempt 1)
  - `apps/local-timetable/fe/src/dom.ts` (declaration inventory for all 1,820 lines; read in full: 148-215 and 1575-1735, which cover the station fields, station card, stations pane and LED board pane)
  - `apps/local-timetable/fe/package.json`, `fe/tsconfig.json`, `fe/Dockerfile`, `fe/nginx.conf` (attempt 1)
  - `apps/local-timetable/server/data/station-geo.json` (structure, row count and CRS format by `rg`; cross-checked against `stations.xml`; rows not read)
  - `apps/local-timetable/fe/src/stationNames.ts` (head, tail and counts only; see the stations.xml section)
  - `apps/local-timetable/android/app/build.gradle.kts` (`copyStationsAsset` region and dependencies)
  - `apps/local-timetable/android/build.gradle.kts`, `android/domain/build.gradle.kts`, `android/settings.gradle.kts` (attempt 1)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/db/StationEntity.kt` (entity, `StationDao`, `JourneyLogEntity`, `AppDatabase`)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/parse/StationsJsonParser.kt` (full)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/source/AssetStationsDataSource.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/store/StationStore.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/datastore/StationMetaStore.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/local/datastore/RecentSearchStore.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/repository/StationRepositoryImpl.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/repository/DepartureRepositoryImpl.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/mapper/StationMappers.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/mapper/McaBoardMappers.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/remote/LocalTimetableApiClient.kt` (attempt 1)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/repository/StationRepository.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/usecase/GetNearbyStationsUseCase.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/usecase/GetContextualStationsUseCase.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/search` (both files)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station` (`StationDetailViewModel.kt` in full, `StationDetailScreen.kt` lines 1-140)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/navigation/AppNavHost.kt` (full)
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyViewModel.kt`
  - `apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/settings/SettingsViewModel.kt`
  - `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/StationBoardProjector.kt`
  - `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/Station.kt`
  - `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/StationVBoard.kt` (first 80 lines, attempt 1)
  - `apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/BoardModels.kt` (attempt 1)
  - `apps/local-timetable/deploy/aws/terraform/apigateway.tf`
  - `apps/local-timetable/deploy/aws/apply-mca-artifacts.sh`
  - `apps/local-timetable/deploy/aws/run-server.sh`
  - `apps/local-timetable/deploy/aws/ingest-mca-from-s3.sh`
  - `apps/local-timetable/compose.yaml`, `apps/local-timetable/package.json`, `apps/local-timetable/scripts/README.md` (attempt 1)
  - `docs/data-sources.md` lines 360-415 (repo-root doc, outside the snapshot; context only)
- **Skimmed only** (names, declaration inventories or greps; not analysed):
  - `apps/local-timetable/server/src/networkSchematic.ts` (1,160 lines; declaration inventory only)
  - `apps/local-timetable/server/src/eventTags.ts` (type and exports plus first 60 lines)
  - `apps/local-timetable/server/src/loadProgress.ts`
  - `apps/local-timetable/server/src/loadProgressStore.ts`
  - `apps/local-timetable/server/src/loadSentences.ts`
  - `apps/local-timetable/server/src/paths.ts`
  - `apps/local-timetable/server/layout` (`metro_layout.py` not read)
  - `apps/local-timetable/server/lambda` (`mca_extract.py`, `mca_journeys.py`, `layout_input.py`, `schematic_post.py`, `Dockerfile`, `requirements.txt`, `test_layout_input.py` not read)
  - `apps/local-timetable/server/test` (24 files by name; board assertions by grep in attempt 1; fixtures not read)
  - `apps/local-timetable/fe/src/networkMap.ts`, `routeStrip.ts`, `routeLiveModel.ts`, `journeySpine.ts`, `corridorHeat.ts`, `mapCamera.ts`, `cognitoAuth.ts`, `stopTime.ts`, `serviceLabel.ts`, `types.ts`
  - `apps/local-timetable/fe/test` (12 test files by name and line count)
  - `apps/local-timetable/android/app/src/main/java` (everything not listed as deep):
    - `ui/home`, `ui/explore`, `ui/journey` (declaration inventory only)
    - `ui/nearby/NearbyScreen.kt`, `ui/settings/SettingsScreen.kt`, `ui/theme`, `ui/components`, `ui/auth`, `ui/error`
    - `domain/session`, `domain/commute`, `domain/location`, `domain/usecase` (other than the two read)
    - `domain/model`
    - `location`, `service`, `worker`, `auth`
    - `data/repository/JourneyRepositoryImpl.kt`, `NetworkExploreRepository.kt`, `JourneyLogRepository.kt`
    - `data/remote/dto`, `data/remote/mapper`
    - the other `data/local/datastore` stores
    - `AppContainer.kt` (wiring and Room builder lines by grep)
  - `apps/local-timetable/android/app/src/main/res` and `AndroidManifest.xml`
  - `apps/local-timetable/android/domain/src/main` (except `board/StationBoardProjector.kt`, `board/StationVBoard.kt` first 80 lines, `model/Station.kt`, `model/BoardModels.kt`)
  - Tests (inventory by listing, not read):
    - `apps/local-timetable/android/app/src/test` (1 file)
    - `apps/local-timetable/android/domain/src/test` (6 files)
  - `apps/local-timetable/deploy/aws` (everything not listed as deep):
    - `setup-host.sh`, `bootstrap-tf-backend.sh`
    - Terraform: `ec2.tf`, `s3.tf`, `cloudfront.tf`, `cognito.tf`, `iam.tf`, `network.tf`, `lambda_schematic.tf`, `budget.tf` and the rest (resource inventory by grep)
  - `apps/local-timetable/scripts` (names only, plus the README from attempt 1)
  - `apps/local-timetable/docs` (section headings plus `aws-deployment-plan.md` section 3)
  - `server/poc/live-sched` (directory listing only; already covered by the store)
  - Not read by design:
    - `node_modules`, `server/dist`, `android/.gradle`, `android/app/build`
    - `apps/local-timetable/db/timetable.sqlite` and its WAL/SHM files (the SQLite check was attempted and rejected by the shell guard)
    - `apps/local-timetable/mca`, `server/test/fixtures/*.mca`
    - `apps/local-timetable/db/network-schematic.json` (only a count of `"crs":` entries)
- **Not accessible**: SQLite contents (`calling_points` CRS coverage). Direct duplicate-CRS detection in `stations.xml` (needs sort/uniq or a JSON parser; blocked). See the stations.xml section for the indirect evidence used.

### Packages Found
- `local-timetable` (`apps/local-timetable/package.json`) — script host — shell + npm scripts — wraps docker compose, AWS and MCA scripts.
- `local-timetable-server` (`server/`) — Node ESM service — TypeScript — MCA (CIF) loader into SQLite, read-only timetable HTTP API, Darwin Kafka overlay worker thread, network schematic builder.
- `local-timetable-fe` (`fe/`) — static single-page app — TypeScript, DOM-only — live schedule, network map, route strip, station LED board; nginx `/api/` proxy.
- `:app` (`android/app`, `com.ukrailtracker.localtimetable`) — Android app — Kotlin/Compose — home, nearby, search, station detail, journeys, explore, geofencing.
- `:domain` (`android/domain`) — JVM library — Kotlin — models and pure projections (board, route, spine, network merge, schematic markers), mirrors FE logic.
- `server/lambda/schematic_process` — AWS Lambda container — Python — off-box MCA parse and metro layout; reads `server/data/station-geo.json` (`pipeline.py` `DEFAULT_GEO`).
- `server/layout` (`metro_layout.py`) — Python MILP layout engine, spawned by `metroLayoutBridge.ts` (`METRO_LAYOUT_ENGINE` = `milp` | `geo` | `external`).
- `deploy/aws` — Terraform + bash — EC2, EIP, HTTP API Gateway (Cognito JWT authorizer), CloudFront + S3 (fe), S3 (mca, deploy), Lambda + ECR, Cognito, budget.
- `db/` and `mca/` — bind-mounted data dirs (git-ignored contents). `db/` holds `timetable.sqlite` (~95 MB), WAL/SHM and `network-schematic.json`.
- `docs/` — Markdown/PDF/XSD reference — Darwin Push Port, Kafka parsing notes, MCA field analysis, AWS plan.
- Repo-root `stations.xml` — static data asset (JSON), tracked in git. Consumed only by the Android Gradle build (see the stations.xml section). It is not part of any Node package.

### Build System
- **Type**: pnpm 10.12.1 (declared) + `tsc` (server) + `esbuild` (fe) + Gradle wrapper 9.5.0 (android) + Docker Compose + Terraform + bash.
- **Config Files**: `package.json`, `pnpm-lock.yaml`, `compose.yaml`; `server/{package.json,tsconfig.json,Dockerfile,pnpm-workspace.yaml,package-lock.json,pnpm-lock.yaml}`; `fe/{package.json,esbuild.config.mjs,tsconfig.json,Dockerfile,nginx.conf,pnpm-lock.yaml}`; `android/{build.gradle.kts,settings.gradle.kts,gradle.properties,local.properties.example}`, `android/app/build.gradle.kts`, `android/domain/build.gradle.kts`; `deploy/aws/terraform/*.tf`; `scripts/*.sh`.
- **Build Dependencies**:
  - `:app` depends on `:domain`.
  - `android/app/build.gradle.kts` task `copyStationsAsset` (type `Copy`) copies `rootProject.file("../../../stations.xml")` (the repo-root file) into `app/src/main/assets/stations.json`. `preBuild` depends on it. The copy is git-ignored (`android/.gitignore`). A 54,741,884-byte copy exists locally and matches the source size.
  - A `Copy` task with a missing source is a silent no-op, so a build without `stations.xml` would succeed and the app would fail at runtime in `AssetStationsDataSource` (`assets.open`).
  - `stations.xml` is outside the `apps/local-timetable/android/**` path filter of `.github/workflows/local-timetable-android.yml` (attempt 1). Changes to the data file do not trigger CI.
  - `server` image: node:22-bookworm-slim + python venv for MILP; `npm install && tsc` although pnpm is declared. `fe` image: nginx copying a host-built `dist/`.
  - Runtime wiring: fe `/api/*` goes to nginx and then `server:8080` locally, or CloudFront / API Gateway (JWT) to EC2:8080 on AWS.
  - `station-geo.json` ships inside the server image and the Lambda image. `stations.xml` is not deployed anywhere server-side.

### APIs Discovered
- **HTTP/JSON server API** (`server/src/httpServer.ts`): 6 routes, plain `node:http`, no auth, no CORS (the API Gateway adds CORS `*`).
  - `GET /board?crs=XXX[&toCrs=YYY]` → `BoardAnswer { calendarDate, crs, toCrs?, trains[] }`.
    - 400 only when `crs` is missing.
    - `crs` / `toCrs` are not upper-cased and not validated against any station list server-side. Clients upper-case.
    - An unknown, lower-case or non-LM CRS returns 200 with `trains: []`. There is no 404 for an unknown station.
    - 503 `{reason}` on reader failure.
  - `GET /service?guid=`, `GET /network[?since=&generation=]`, `GET /network-map`, `POST /pair {earlierCrs, laterCrs}`, `GET|POST /load`.
  - Failure contract: 503 `{reason: "missing"|"deleted"|"locked"|"older-schema"}`, mirrored in fe and `LocalTimetableApiClient.kt`.
- **`buildBoardAnswer`** (`trainViews.ts` 640-760):
  - Selects `calling_points JOIN journeys JOIN service_day` for today's `calendar_date` where `cancelled = 0`, `toc = 'LM'`, `cp.crs = ?`.
  - Per service it runs a `loadCallingPoints` query (N+1), plus a whole-table `loadEventTagsByGuid(db)`.
  - Cancelled services are appended as rows with `serviceGuid: null` and `cancellationLabel: "cancelled"`, filtered by `toCrs`.
  - The sort key is minutes-of-day, with no overnight handling.
  - There is no mode, window or limit parameter.
- **No server endpoint serves station metadata or search.** Station identity is client-side in three divergent copies (see the stations.xml section):
  - Android: Room `stations` table imported from the bundled `stations.json`.
  - FE: static `stationNames.ts` map, lookup only.
  - Server: `station-geo.json`, used only by schematic layout.
- **SQLite schema** (`sqliteSchema.ts`, 7 tables): `journeys`, `calling_points` (`idx_calling_crs`), `service_day`, `service_aliases`, `feed_meta`, `kafka_offsets`, `applied_updates`. There is no stations table. The reader opens read-only; only the loader (`sqliteReplacer.ts`) and the Kafka overlay (`overlayWriter.ts`) write.
- **Kafka/Darwin overlay** (`kafkaWorker.ts`, `kafkaConsumer.ts`, `overlayWriter.ts`, `pushPort.ts`; all read):
  - A worker thread, controlled by `kafkaOverlay.ts` pause/resume messages around `/load`, consumes one JSON topic with kafkajs (SASL/plain, `autoCommit: false`, group id from `KAFKA_GROUP_ID`).
  - Offsets are persisted per partition in `kafka_offsets`, in the same transaction as each message. Unsaved partitions start at the high watermark (live end).
  - `decodePushPort` unwraps `{bytes: "<json>"}` envelopes. `updateItems` accepts `uR`/`sR` wrappers carrying `TS`, `schedule` and `deactivated`.
  - Binding: `service_aliases` by RID, else `service_day` by `(train_uid, calendar_date)`. Unmatched items are dropped ("miss").
  - Writes: `calling_points.forecast_arr`/`forecast_dep`/`platform`/`platform_suppressed`/`train_length` per TIPLOC; `service_day.cancelled`; `journeys.status = 'deactivated'`. Every applied item also appends the full payload to `applied_updates`, with event tags.
  - The overlay never touches station identity.
- **Date/day model** (`serviceDays.ts`, `dayMcaLocator.ts`, `londonClock.ts`):
  - `resolveServiceDays` expands each train UID by CIF `daysRun` over `[dateRunsFrom, dateRunsTo]` and picks a winner per day by STP precedence (C cancels, then O, P, N).
  - `locateDayMca` finds exactly one file in `/mca` whose name contains today's London `YYYYMMDD`.
  - `londonYyyymmdd` is defined twice (`londonClock.ts` and `dayMcaLocator.ts`).
- **MCA intake** (`headerGate.ts`, `mcaStream.ts`): HD record must be `F` or `U` (col 47); the sequence token comes from the `RJTT[FC]nnn` filename; the file is streamed in 1 MiB chunks with progress.
- **Schematic** (`networkSchematicFile.ts`, `metroLayoutBridge.ts`):
  - `/load` triggers `writeNetworkDiagram`: MILP via spawned `metro_layout.py` (HiGHS, default 1,200 s), falling back to the in-process geo layout on failure; `external` skips (the AWS Lambda writes the file).
  - It reads LM journeys' CRS sequences from SQLite and `station-geo.json`, and writes `db/network-schematic.json` atomically.
  - `readNetworkDiagram` serves `/network-map` from that file only.
- **AWS**:
  - `apigateway.tf`: a single `ANY /api/{proxy+}` JWT-authorised route to `http://<eip>:8080/{proxy}` (path rewrite).
  - `docs/aws-deployment-plan.md` §3 says the Node server also verifies Cognito JWTs. No such code exists in the server source read, so the plan and the code differ.
  - Intake: S3 event → Lambda (`handler.py`: ETag dedupe through `artifacts/latest/manifest.json`; the zip is stamped, laid out with MILP, and uploaded as `artifacts/{day}/{mca,network-schematic.json,manifest.json}`) → SSM → `apply-mca-artifacts.sh` (pull MCA to `/mca`, `POST /load`, poll, then install the schematic).
  - `ingest-mca-from-s3.sh` is the manual EBS path. `run-server.sh` defaults `METRO_LAYOUT_ENGINE=external`.
- **Android internal contracts**:
  - `StationRepository` (`ensureImported`, `count`, `getByCrs`, `search`, `getAll`, `getNearby`).
  - `DepartureRepository.getBoard(crs, forceRefresh, filterCrs, filterType, numRows)`.
  - Nav routes (`AppNavHost.kt`): `home`, `nearby`, `journeys`, `settings`, `search`, `station/{crs}`, `explore/network`, `explore/route/station/{crs}`, `explore/route/train/{guid}`, `explore/pair/{a}/{b}`, `journey_plan`, `journey_options/{o}/{d}`, `journey_detail/{o}/{d}/{id}`.
  - Five `pick_*` routes reuse `SearchRoute` as a station picker (favourite, commute window, walk-up override, journey origin and destination). They pass the result back through `savedStateHandle`.
- **Third-party**: Darwin Push Port via Kafka, AWS Cognito (Hosted UI), API Gateway, S3, SSM, ECR/Lambda.

### Frameworks & Libraries
- Node `>=22`; TypeScript `^5.8.3` (strict); better-sqlite3 `^11.10.0`; kafkajs `^2.2.4`; tsx `^4.19.3`; node:test; esbuild `^0.25.2`; @happy-dom/global-registrator `^21.0.3`. No web framework (plain `node:http`; hand-rolled DOM `el()` in fe).
- Python (Lambda and layout): PuLP + HiGHS (`requirements.txt` not read for versions); boto3 in the Lambda.
- nginx `1.27-alpine`.
- Android Gradle Plugin `9.3.3`; `compileSdk`/`targetSdk` 35, `minSdk` 26; Java/Kotlin target 17.
- Kotlin `2.2.10`, KSP `2.3.6` (the KSP version does not follow the Kotlin numbering; verify it resolves).
- Compose BOM `2024.10.01`, Material3, navigation-compose `2.8.4`, lifecycle `2.8.7`.
- Room `2.8.4` (`exportSchema = false`, DB `version = 2`, built with `fallbackToDestructiveMigration()` in `AppContainer.kt:53`).
- DataStore `1.1.1`, WorkManager `2.9.1`, OkHttp `4.12.0`, kotlinx-serialization-json `1.7.3`, kotlinx-coroutines `1.9.0`, play-services-location `21.3.0`.
- Terraform AWS provider `5.100.0` (lockfile; a local untracked `.terraform` dir holds the state and plugin).

### Test Coverage
- **Test Directories** (re-verified by listing):
  - `server/test/{mca-load (9), timetable-query (7), kafka-overlay (8)}` = 24 files including 2 `helpers.ts`; 3 `.mca` fixtures.
  - `fe/test` = 12 test files + `register-hooks.ts`.
  - `android/domain/src/test` = 6 files: `JourneySpineTest`, `CorridorHeatTest`, `SchematicMarkersTest`, `MergeNetworkAnswerTest`, `RouteTest`, `StationVBoardTest`.
  - `android/app/src/test` = 1 file: `data/remote/LocalTimetableApiClientTest.kt`.
  - `server/lambda/schematic_process/test_layout_input.py` = 1 Python test.
- **Test Frameworks**: `node:test` + `assert` (server, fe), happy-dom (fe DOM); JUnit 4.13.2, coroutines-test, MockWebServer, `org.json` (android). `enableAndroidTest = false`, so there are no instrumented tests.
- **Coverage Config**: absent everywhere (no c8/nyc/JaCoCo).
- **Board / station coverage** (the area this intent builds on):
  - Server: `trainViews.test.ts` (LM trains at a CRS, `toCrs` and reversal, cancellation row) and `httpServer.test.ts` (`/board` 400, 503, 200 for `CRE`/`BHM`) — by grep in attempt 1.
  - FE: `stationBoard.test.ts` (182 lines) covers projection and the upcoming filter. `controller.test.ts` (1,076 lines) and `dom.test.ts` (942) exist and were not read.
  - Android, now confirmed by listing: the only board/station test is `StationVBoardTest.kt` (208 lines). There are no tests for `StationBoardProjector`, `McaBoardMappers`, `DepartureRepositoryImpl`, `StationRepositoryImpl`, `StationDao.search`, `StationsJsonParser`, `SearchViewModel`, `StationDetailViewModel`, `RecentSearchStore` or `NearbyViewModel`.
  - No test anywhere reads `stations.xml` or `stations.json`. The only tests touching FE `stationNames` or `station-geo` are `dom.test.ts` and `networkSchematic.test.ts` (matched by file-name grep; contents not read).

### Code Quality Indicators
- **Linting**: none (no ESLint, Prettier, Biome, detekt, ktlint or `.editorconfig`). Quality gates are TypeScript `strict` and Kotlin compile. `.cursor/rules/senior-typescript.mdc` governs TS style and the server code follows it (small pure functions, I/O at the edges; the Kafka overlay is a good example: pure `planOverlayWrite` and a separate transactional writer).
- **CI/CD**: one workflow, `.github/workflows/local-timetable-android.yml` (runs `:domain:test :app:testDebugUnitTest` on `android/**` changes). Nothing runs server/fe tests, `tsc`, Terraform validate, or checks `stations.xml`. Deploy is manual via `scripts/*.sh`.
- **Documentation**: strong operational docs (`server/README.md`, `server/layout/README.md`, `scripts/README.md`, Kafka docs, `aws-deployment-plan.md`). There is no HTTP API reference; the contract lives in TS types and Kotlin DTOs kept in sync by hand. Repo-root `docs/data-sources.md` documents `stations.xml`, but its "key fields" table covers only 9 of the 27 top-level keys and gives no counts.
- **Comment hygiene**: 0 `TODO`/`FIXME`/`HACK` in the four source trees. About 27 suppressions, nearly all `@Suppress("UNCHECKED_CAST")` in Android `ViewModelProvider.Factory` blocks.

### Technical Debt Signals
- **Board is departures-only and un-windowed on the Android Station Detail path** (carried forward, re-verified): `McaBoardMappers.toDepartureBoard` sets `isArrival = false`; `StationBoardProjector.project` takes the first N rows (`limit`) from the all-day list with no "upcoming from now" filter (`DepartureRepositoryImpl` passes `numRows` 10 by default). `StationVBoard.projectStationVBoard` (explore route board) and FE `projectStationBoard` do filter with `isUpcomingHhmm`. Station Detail therefore likely shows early-morning services all day. Confirm on a device before building on it.
- **Server `/board` is whole-day and unbounded** (`buildBoardAnswer`): N+1 `loadCallingPoints`, whole-`applied_updates` scan in `loadEventTagsByGuid`, minutes-of-day sort with no overnight handling, no CRS normalisation, and no distinction between "unknown station", "station without LM service" and "no trains left today" (all are 200 with an empty list). `/pair` scans every LM journey.
- **Board query does not filter `calling_points.activity`** (attempt 1): operational stops or passes may appear (cif.ts assigns `pass` only when both public and working times are absent).
- **LM-only scope**: the loader keeps TOC `LM` only (`toc = 'LM'` in every query). Evidence of how small the served set is: the local `db/network-schematic.json` (built from LM calling points; dated 2026-11-15) has 213 `"crs":` entries, about 8 % of the 2,612-station catalogue. This is an indicative proxy only, because SQLite was not inspected and the schematic drops some intermediate stops. `stations.xml` has no operator-code `LM` (0 matches). Its `stationOperator.operatorCode` values are station-management brands (e.g. `WM` 119, `LN` 37), so the catalogue cannot tell which stations LM serves.
- **Three divergent station sources with no shared contract** (details below). `StationBoardProjector.OPERATOR_LM = "West Midlands Trains"` is hard-coded in `:domain`.
- **Android search is weak** (`StationDao.search`):
  - `LIKE '%q%'` on `name` and `crs_code` only (SQLite ASCII case-insensitive).
  - `%` and `_` in user input are not escaped, so `_` matches everything.
  - No tokenisation, accent folding, slug or 16-character-name matching, and no popularity ranking.
  - Limit 50; 200 ms debounce in `SearchViewModel`.
  - `StationRepositoryImpl.search` does not call `ensureImported()`; `SearchViewModel` imports first, but any other caller can see an empty table.
- **Android import cost** (`AssetStationsDataSource` / `StationsJsonParser`): the whole 54.7 MB asset is read with `readBytes()` into one `ByteArray` and then streamed through `JsonReader`; the APK carries 54.7 MB of mostly unused data (see the stations.xml section).
- **`fallbackToDestructiveMigration()` on a DB that also holds `journey_log`** (`AppContainer.kt:53`): any Room schema bump for stations (for example added columns or FTS) wipes the user's journey history, because `StationEntity` and `JourneyLogEntity` share `AppDatabase` (`version = 2`, `exportSchema = false`, no migrations).
- **`STATIONS_ASSET_VERSION = 2` is a manual re-import switch**: if `stations.xml` changes without a bump, installed apps keep the old rows. `replaceAll` is `deleteAll()` plus chunked `insertAll`.
- **FE has no station picker or name search**: the only CRS inputs are the two 3-character pair fields (`dom.ts` `stationFields`, `maxlength: "3"`). The "search" box filters trains by `serviceGuid`, `originCrs`, `destCrs`, `reachedCrs` and `nextCrs` substrings (`controller.ts` `matchesSearch`), so it matches CRS codes only, never names. The LED board is reachable only through a route track (tap a station on the map or "focus route" → `openRouteFromStationOn`), and `resolveBoardCrs` also derives it from a tracked train's next or reached station. The mode toggle `toggleBoardMode` switches arrivals and departures client-side.
- **Kafka overlay**: `applied_updates` stores each full payload as JSON and grows without a prune path (none seen). The `LiveConsumer` rethrows on apply failure inside `eachMessage`, which lets kafkajs retry or crash the group member. Only one consumer per group id is allowed by RDM (attempt 1).
- **Tracked build artefacts and hygiene**:
  - Python `__pycache__/*.pyc` under `server/lambda/schematic_process/` (git status shows `apps/local-timetable/scripts/__pycache__/` as untracked).
  - `server/package-lock.json` coexists with `pnpm-lock.yaml`, while the Dockerfile runs `npm install`. `server/pnpm-workspace.yaml` has unresolved `allowBuilds` placeholders. `apps/local-timetable/pnpm-lock.yaml` is 114 bytes.
  - `.terraform` is not tracked.
  - `londonYyyymmdd` is defined twice.
- **Large files**: `fe/src/dom.ts` (1,820 lines; about 100 top-level functions), `fe/src/controller.ts` (1,236), `server/src/networkSchematic.ts` (1,160), `server/src/trainViews.ts` (883), `fe/src/stationNames.ts` (2,618, data).
- **Duplicated logic across fe, server and `:domain`** (stopTime, journeySpine, routeStrip, corridorHeat, stationBoard) is ported by hand with no shared fixtures.
- **Security posture**: the Node server has no auth or CORS (the plan says it verifies JWTs; the code does not). `POST /load` is unauthenticated at the origin and replaces the whole DB. On AWS the EC2 security group and API Gateway JWT are the only locks (`run-server.sh` binds all interfaces). The Cognito JWT is the only auth on `/api/*`.
- **Hard-coded values**: `BOARD_ROW_LIMIT = 4` in fe, `VBOARD_ROW_LIMIT = 4` in android, default `10.0.2.2:8080`, release `isMinifyEnabled = false`, `MAX_RECENT = 8` recent searches.

### stations.xml data (repo-root `stations.xml`)
**What it is**
- JSON despite the extension. It is pretty-printed with 2-space indent: 54,741,884 bytes, 1,459,683 lines, mtime 2026-08-02. The root has exactly one key, `stations`, an array of 2,612 objects (2,612 `crsCode` lines and 2,612 `changeHistory` lines). It is tracked in git as a normal file.
- docs say it is "National Rail Knowledgebase Stations" content bundled once (`docs/data-sources.md` decision log 2026-08-02).
- All 2,612 objects have the same 27 top-level keys (70,524 = 27 × 2,612 top-level key lines).
- About 21 KB per record on average: HTML-formatted notes and accessibility text make up most of the file.

**Schema (top-level keys of each station)**

| Key | Shape | Populated (of 2,612) |
|---|---|---|
| `changeHistory` | `{changedBy, lastChangedDate}` | always |
| `name` | string | always (never null) |
| `slug` | string `[a-z0-9-]+` | always |
| `sixteenCharacterName` | string | always |
| `crsCode` | string, 3 upper-case letters | always |
| `nationalLocationCode` | string | always; 2,520 six-digit, 92 four-digit (e.g. `"0990"`, `"3602"`, so leading zeros matter) |
| `minimumConnectionTime` | integer | always (0 is used, e.g. Burnham-on-Crouch) |
| `address` | `{addressLine1..5, postcode}` (lines 4/5 often null) | always |
| `location` | `{latitude, longitude}` numbers | always, never null |
| `stationAlerts` | array of `{name, title, validFrom, validTo, alertText(HTML)}` or null | 413 stations non-null (2,199 null); 427 alert items; 352 items have `validTo: null` |
| `stationOperator` | `{name, slug, operatorCode}` | always; operator code non-null for all 2,612 |
| `staffingLevel` | "Full Time" / "Part Time" / "Unstaffed" / null | Full 464, Part 921, Unstaffed 1,226, null 1 (Balgray, a not-yet-open station) |
| `stationMap` | `{name, url}` or null | 2,573 (39 null) |
| `informationServices` | object or null | 1,998 (614 null) |
| `toiletsAndChanging` | object | always |
| `stationAccessibility` | object (`stepFreeCategory`, `ticketBarriers`, `trainRamp`, `tactilePaving`, `inductionLoop`, `wheelchairsAvailable`, `passengerAssistance`...) | always |
| `staffAssistance` | object | always |
| `transportLinks` | `{replacementBus, bus, underground, airport, port, carHire, taxi}` or null | 2,604 (8 null) |
| `lifts` | object or null | 2,579 (33 null) |
| `ticketBuying` | object or null | 2,611 (1 null) |
| `loungesAndWaiting` | object | always |
| `stationFacilities` | object (wifi, refreshments, shops, `requestStop`, `limitedService`, ...) | always |
| `helpAndSupport` | object or null | 2,579 (33 null) |
| `platformFacilities` | `{numberOfPlatforms, platforms[{name,...}], ...}` or null | 2,575 (37 null); `numberOfPlatforms` is numeric in all 2,575 |
| `cycling` | object | always |
| `dropOffPickUp` | object or null | 1,494 (1,118 null) |
| `carParks` | object or null | 2,595 (17 null) |

There are 4,100 `null` top-level values in total, which matches the per-key null counts above. No other top-level key is ever null, so every station has name, CRS, coordinates and an operator.

**CRS and name quality**
- CRS coverage is 2,612 / 2,612 non-null and format `[A-Z]{3}`. There are no stations without a CRS, so the catalogue is already limited to CRS-bearing stations.
- Uniqueness is NOT directly proven. Duplicate detection needs a sort/uniq or JSON parser, and those commands were rejected. Indirect evidence supports uniqueness:
  - `fe/src/stationNames.ts` is a `Record<string,string>` with 2,612 entry lines, sorted by CRS.
  - `server/data/station-geo.json` has 2,612 rows (`"crs":"[A-Z]{3}"` ×2,612), sorted by CRS in the same order at the head.
  - Both are evidently derived from `stations.xml`. The sampled records, including Abbey Wood `ABW` and Burnham-on-Crouch `BUU`, are identical, and all 6 trailing-space names and 171 of the 172 parenthesised-name lines match (the 172nd is a code line in `stationNames.ts`).
  - Next step if needed: run a proper `jq`/script check (`group_by(.crsCode)`) outside this guard.
- Names are all pure ASCII (HTML entities appear only in the notes and alert HTML).
  - 6 names carry a trailing space, including `ECR` "East Croydon ", `HHY` "Highbury & Islington ", `MTH` "Motherwell ", `SCU` "Scunthorpe ", `YAT` "Yatton ", and "St Neots " (CRS not looked up). The same names are copied verbatim into `stationNames.ts`, so a search that does not trim will mis-sort or mis-match them. `StationsJsonParser` does not trim.
  - 171 names contain a parenthetical disambiguator (e.g. "Armadale (West Lothian)", "Bond Street (Elizabeth line)"); 25 names end in "Elizabeth line)".
  - Slugs are present for all 2,612 and well-formed. Their uniqueness was not verified.
- `sixteenCharacterName` is inconsistent: sometimes the CRS ("AGV"), sometimes upper-case ("ABBEY WOOD." with a trailing full stop), sometimes mixed case with typos ("Aylebury V Pkwy", "cononbr"). It is a poor search key.
- Pseudo-station CRS: 1 `X*` (`XRD` Ryde Hoverport, a non-rail hover terminal) and 3 `Z*` (`ZCW` Canada Water, `ZFD` Farringdon, `ZLW` Whitechapel; Elizabeth line / TfL codes). Nothing in the schema flags mode.
- Rail vs other: there is no mode field. The catalogue is the National Rail station list, so effectively all 2,612 are rail stations (≥ 99.9 %). Only `XRD` was observed as clearly non-rail, and `transportLinks` describes interchange facilities, not the station type.
- Location: all 2,612 have numeric latitude and longitude, and all latitudes lie in 49-62. One longitude is out of range: `BUU` Burnham-on-Crouch has `longitude: 2.3081857979999976`, while the real position is about 0.81 E. It is roughly 100 km out, in the North Sea. The error is copied unchanged into `station-geo.json` (`"crs":"BUU","lat":51.83777485955504,"lon":2.3081857979999976`). It therefore affects the Android nearby sort, geofences and the schematic layout. Other positional errors were not hunted.

**Content relevant to boards and search**
- `stationOperator` is the station management brand, not the train operator. Counts seen: NT 474, SR 362, GW 201, SW 179, SE 165, WM 119, LN 37, no `LM`.
- `stationAlerts` text includes closed or not-yet-open states: "NOT YET OPEN" matches 2 lines, closed-phrase matches 14 lines (not hand-classified), plus alerts of the form "ticket office closed on <date>" and "lifts out of order".
  - Alerts are time-bound (`validFrom`/`validTo`, ISO without zone), and the snapshot is from early August 2026. Many `validTo` dates have since passed, so any alert surfaced to users needs a date filter (and a refresh path, because the file is static).
  - Alerts are not consumed by any code today.
- `stationFacilities.limitedService` / `requestStop`: 110 stations carry a non-null object in one of the two. Examples: seasonal, "services withdrawn" and "only two trains a day". These are useful for explaining an empty board.
- `platformFacilities.numberOfPlatforms` and `platforms[].name` (2,575 stations) could be used to validate or format live platform values.
- `minimumConnectionTime`, `ticketBuying`, `transportLinks`, `lifts`, `carParks` and the accessibility detail are rich but unused by the app.
- The server cannot tell which CRS it has data for: nothing in `stations.xml` says LM serves a station.

**How it is consumed (repo-wide)**
- Repo-wide references to `stations.xml` or `stations.json` in code or config are exactly three: `android/app/build.gradle.kts` (`copyStationsAsset`), `android/.gitignore` (the generated asset) and `AssetStationsDataSource.kt` (`"stations.json"`). Docs referencing it: `docs/README.md`, `docs/data-sources.md`, `docs/data-model.md`, `docs/architecture.md`, `docs/impl/local-timetable-android.md`, `docs/m0-m1-nearby-plan.md`, `docs/milestone-roadmap.md`, `docs/product-vision.md`, `server/PLAN.md` (plans a future `station` table and `GET /v1/stations`; nothing built), and the root `README.md`. A repo-wide `Grep` of the repo root was itself rejected, so the search covered `apps`, `server`, `docs` and the root `README.md` / `.gitignore` instead. The `android/` and `aidlc/` trees were not searched.
- Pipeline: Gradle `Copy` → asset `stations.json` (54.7 MB inside the APK) → on first use `StationRepositoryImpl.ensureImported()`:
  - `AssetStationsDataSource.fetchBytes()`
  - `StationsJsonParser.parse` (streaming `JsonReader` over a `ByteArrayInputStream`)
  - `StationStore.replaceAll` (`deleteAll` and `insertAll` in chunks of 500)
  - `StationMetaStore.setImportedVersion` (DataStore key `stations_db_version`)
  - Gate: `importedVersion == STATIONS_ASSET_VERSION (2) && count > 0`.
- `StationsJsonParser` keeps only: `crsCode`, `name`, `location.latitude/longitude`, `stationOperator.name/operatorCode`, `address` (flat map re-serialised as a JSON string), a 4-field accessibility summary (`stepFreeCategory.category`, `trainRamp.available`, `tactilePaving`, `wheelchairsAvailable`, plus `toiletsAndChanging.toilets.accessibleToiletsAvailable` merged in), and `stationMap.url`.
  - It drops a station if CRS or name is blank or either coordinate is missing (0 such rows in the data).
  - `nextString()` is called on `crsCode`, `name` and the operator fields, so a null would throw (none exist today).
  - It ignores 20 of the 27 top-level keys, including `slug`, `sixteenCharacterName`, `nationalLocationCode`, `minimumConnectionTime`, `stationAlerts`, `staffingLevel`, `platformFacilities` and `stationFacilities`.
- `StationEntity` (`stations` table): PK `crs_code`; index on `(latitude, longitude)`; `insertAll` uses `OnConflictStrategy.REPLACE`, so duplicate CRS would silently collapse (last wins). Domain mapping is `StationMappers.toDomain` (address and accessibility JSON are re-parsed on every mapping).
- Consumers of the stations table: `SearchViewModel` (also the picker for five flows), `StationDetailViewModel`, `NearbyViewModel` through `GetNearbyStationsUseCase` (bounding box ±50 km then ±200 km, else the whole table, then haversine), `HomeViewModel`/`SettingsViewModel` (name lookup), `DepartureRepositoryImpl` (destination name lookup, one Room query per row), and geofencing (`SelectGeofenceStations`/`StationGeofenceController` not read).
- Not consumed by: server (any path), FE, `:domain`, tests.

**Relationship to the other two station sources**

| Source | Count | Keys / fields | Notes |
|---|---|---|---|
| `stations.xml` | 2,612 | CRS + 26 other keys | Source of truth for names, coordinates and operators |
| `apps/local-timetable/fe/src/stationNames.ts` | 2,612 | CRS → name | Sorted by CRS; names equal `stations.xml` `name`, trailing spaces included. Lookup only (`stationName(crs)` falls back to the CRS). Used in `dom.ts` (21 call sites). |
| `apps/local-timetable/server/data/station-geo.json` | 2,612 | CRS, lat, lon | Coordinates equal `stations.xml` for sampled records (`ABW`, `BUU`, `AAP`...). Used by schematic layout (server and Lambda). |
| SQLite `calling_points.crs` | not inspected | n/a | `sqlite3` was rejected by the guard. The proxy from `db/network-schematic.json` is 213 CRS. |

- CRS overlap: 2,612 stations, 2,612 name entries, 2,612 geo rows. Every record sampled (head, tail, `ABW`, `ABE`, `ACY`, `BUU`, `ECR`, `HHY`, `MTH`, `SCU`, `YAT`) agrees, and no conflicts were observed. A complete set-equality or per-CRS diff was not run because it needs a join tool. Treat "identical sets" as likely but unproven. The `stationNames.ts` and `station-geo.json` files carry no generator, no source-file reference and no version, and there is no script in the tree that regenerates them (none found by file name in `scripts/` or `server/`), so drift will be silent.
- Divergence risk: any refresh of `stations.xml` (the asset is dated 2026-08-02; alerts are time-bound) leaves the other two stale, and the Android asset version needs a manual bump.

**Recommendations / risks for the release 0.5 station search and board work**
1. Decide the single source of station identity. The options are:
   - (a) a slim derived asset, `{crs, name, lat, lon, operatorCode, ...}`, generated from `stations.xml` (about 0.4 MB instead of 54.7 MB) and shared by FE, Android and the server;
   - (b) a server `GET /stations` endpoint (the root `server/PLAN.md` sketches one) with a station table loaded into SQLite.
   Either way, add a generator script and a contract test that checks the three artefacts against each other (CRS set, names, coordinates).
2. Fix the data first. Trim the 6 trailing-space names, correct `BUU` (longitude 2.308), and verify CRS uniqueness with a real JSON check. Decide how to treat `XRD` and the `Z*` codes.
3. Search design. The Room `LIKE '%q%'` over name and CRS is the only search today, and the FE has none. Define the semantics up front: case and punctuation folding, token prefix matching, escaping `%` and `_`, CRS-exact-first ranking (already present), and whether `slug`, bracketed disambiguators or `sixteenCharacterName` are searchable. 2,612 rows is small enough to search in memory on every client.
4. Board entry points. The server board needs a CRS, and an unknown CRS silently returns an empty 200. Add CRS validation and normalisation (upper-case, trim) server-side or in a shared station index. Distinguish "unknown station", "no LM service at this station" and "no trains left today", and use `limitedService`/alerts to explain the empty cases. Decide if search results should be marked by whether they have timetable data (the LM-served set is much smaller than 2,612).
5. Converge the two Android board projections (`StationBoardProjector` vs `StationVBoard`) before adding arrivals or a time window. The Station Detail board has no upcoming filter and is departures-only. If a window or mode parameter is added server-side, `types.ts`, `ApiDtos.kt` and the `:domain` models must change together.
6. Android data path. Replace the 55 MB asset with a slim one (memory, APK size, first-launch time). If Room's schema changes, replace `fallbackToDestructiveMigration()` with a real migration, or split journey history into its own database, so users do not lose `journey_log`. Bump `STATIONS_ASSET_VERSION` whenever the asset changes, and make the Gradle task fail loudly when the source is missing.
7. Alerts and facility data. If any of it is surfaced, filter `validFrom`/`validTo` against today, and treat the HTML in `alertText` and `notes` as untrusted markup (strip or render safely).
8. Tests. There is nothing covering `StationDao.search`, `StationsJsonParser` or the asset pipeline. A JVM test over a small fixture asset is cheap (`org.json` is already a test dependency). A server test that every CRS in a sample `/board` response resolves in the station index would close the drift gap.

## Handoff Summary
- **Intent-relevant finding**: Release 0.5's station search and boards sit on a station catalogue that exists only as client-side copies. `stations.xml` is a 52 MB pretty-printed JSON file with 2,612 stations. Every record has a non-null 3-letter `crsCode`, `name`, `slug`, coordinates, `stationOperator` and the other 22 keys (about 1,200 fields are null in some stations). The Android Gradle task `copyStationsAsset` copies the whole file into the APK as `stations.json`. `StationsJsonParser` loads it into Room and keeps 9 fields. Search is `StationDao.search` (`LIKE '%q%'` over name and CRS, `StationEntity.kt`), and the FE has no name search at all (`controller.ts` `matchesSearch` matches CRS codes and service guids only). The server has no station endpoint. `GET /board?crs=` (`httpServer.ts:163`, `trainViews.ts:640`) returns today's whole LM day for a CRS with no mode, window or CRS validation. `stationNames.ts` and `station-geo.json` are verbatim derivatives of `stations.xml` (2,612 entries each, same names including 6 trailing-space names, same coordinates). Data issues found: 6 trailing-space names, `BUU` Burnham-on-Crouch with longitude 2.308 (about 100 km out, copied into `station-geo.json`), 92 four-digit `nationalLocationCode`s, and 413 stations with time-bound alerts (some "closed" or "not yet open"; none used).
- **Risks / follow-up**:
  - Preserve the read-only SQLite reader contract (`readonly: true`) and the 503 `{reason}` failure bodies. Any new endpoint or field must update `trainViews.ts`, `fe/src/types.ts` and the Kotlin DTOs/`:domain` models together.
  - CRS uniqueness in `stations.xml` and SQLite `calling_points` coverage were not verified (shell guard). Re-check with a JSON/SQL tool before treating the catalogue as a unique key or computing "stations with timetable data". The only proxy is 213 CRS in the local `db/network-schematic.json`, which is about 8 % of the catalogue.
  - Everything is LM-only; `stations.xml` carries no signal for which stations LM serves (`stationOperator` is the station brand, with no `LM` code), so empty boards for the other ~92 % of stations are expected. Search needs an explicit policy for stations with no timetable data.
  - Room is built with `fallbackToDestructiveMigration()` and shares a DB with `journey_log`; any station-table schema change on Android wipes journey history unless a migration is written. `STATIONS_ASSET_VERSION` must be bumped by hand when the data changes.
  - The 54.7 MB asset is read fully into memory at first launch. A missing `stations.xml` makes the Gradle copy a silent no-op and fails only at runtime.
  - Three station datasets (`stations.xml`/Room, `stationNames.ts`, `station-geo.json`) have no generator, version or contract test, so drift will be silent.
  - The Android Station Detail board is departures-only and has no "upcoming" filter, while `StationVBoard` and FE do filter; converge before building on it. `/board` cost grows with the services at a station (N+1 queries, whole-day payload, full `applied_updates` scan).
  - The docs plan says the Node server verifies Cognito JWTs; the code does not (only API Gateway does). `POST /load` is unauthenticated at the origin.
  - CI covers only Android unit tests, and `stations.xml` changes do not trigger it. There is no lint, coverage or server/fe test gate.
  - Not analysed deeply (record as shallow in the CodeKB scope block): `networkSchematic.ts`, `metro_layout.py`, the Lambda support modules, the Android `ui/home`, `ui/explore`, `ui/journey`, `domain/session`, `domain/commute`, `location`, `worker`, `service` and `auth` packages, the fe map/route modules, `deploy/aws` beyond the files listed, `docs`, `scripts` and `server/poc/live-sched`. Recommended CodeKB `kind: partial`, with `analyzed.paths` limited to the deep entries in Scan Coverage, which now include `stations.xml`.
