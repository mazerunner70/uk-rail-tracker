# Reverse Engineering Timestamp — uk-rail-tracker

## Run record

- **Performed**: 2026-12-12
- **Intent**: `261212-release-0-5-stations-boa`
- **Depth**: Standard
- **Project type**: Brownfield
- **Revision**: 1 (attempt 2). The human chose "Request Changes" on the first attempt's published store with the feedback "Widen the scan, including stations.xml". Attempt 1 published a partial store earlier the same day. This revision is a focused merge into that CURRENT store (verdict CURRENT, `kind: partial`). All nine prior artifacts and the prior Scope of Analysis block were read. Prose outside the widened area is preserved. Statements now shown wrong or resolved were corrected: `stations.xml` "not inspected / schema inferred" (now inspected), "CRS uniqueness unproven" and "sets likely identical" (now proven), the "about 8 % / 213 CRS" proxy for LM coverage (now a measured 179 of 2,612 catalogue stations, about 7 %), "Kafka overlay, schematic, date and header modules skimmed" (now read, apart from `networkSchematic.ts`), and the catalogue size (2,612 stations, not "about 3 k").
- **Store history**: built 2026-10-25 by intent `local-timetable-viewer` (`server/poc/live-sched` analyzed); merged by this intent as attempt 1 (local timetable server, fe, Android station slices); merged again here as attempt 2. `analyzed.paths` and `analyzed.components` are the union of the store and this run.
- **Prior analyzed paths kept**: `server/poc/live-sched` and the six attempt-1 slices (`server/src`, `fe/src`, Android `data`, `ui/search`, `ui/station`, `:domain` `board`), now written without trailing slashes. Prior shallow paths are kept except where now analyzed (`stations.xml`, `server/data`, `ui/navigation`) or narrowed (`ui/nearby` and `ui/settings` directories became file entries for the screens that were not read).
- **This run's newly analyzed paths**: `stations.xml` (read through a JSON parser by the conductor and by `rg` counts, head and tail, and sampled records by the developer; never read whole); `server/data/station-geo.json` (structure, row count, CRS format; rows not read); the server, fe, and Android build and config files (`package.json`, `tsconfig.json`, `Dockerfile`, `nginx.conf`, `pnpm-workspace.yaml`, the four Gradle files); `ui/navigation` (`AppNavHost.kt` in full); the Nearby and Settings ViewModels; the station repository interface and two station use cases; `:domain` `model/Station.kt` and `model/BoardModels.kt`; the Lambda `handler.py` and `pipeline.py`; `server/layout/README.md`; `apigateway.tf` and three AWS shell scripts; `compose.yaml`, the script-host `package.json`, and `scripts/README.md`. Inside the already-analyzed `server/src` the Kafka overlay modules, `serviceDays`, `dayMcaLocator`, `mcaStream`, `headerGate`, `londonClock`, `networkSchematicFile`, `metroLayoutBridge`, `stationGeo`, and `index` were read in this revision. The conductor also ran a read-only check of `apps/local-timetable/db/timetable.sqlite` (14,523 journeys; 213 distinct `calling_points` CRS) and compared the three station sources; those results are recorded in `architecture.md`.
- **Skimmed inside analyzed directories (not claimed as deeply analyzed)**: in `server/src`, `networkSchematic.ts`, `eventTags.ts` (first 60 lines and exports only), `loadProgress.ts`, `loadProgressStore.ts`, `loadSentences.ts`, `paths.ts`; in `fe/src`, `networkMap.ts`, `routeStrip.ts`, `routeLiveModel.ts`, `journeySpine.ts`, `corridorHeat.ts`, `mapCamera.ts`, `cognitoAuth.ts`, `stopTime.ts`, `serviceLabel.ts`, `types.ts`, and the unread regions of `controller.ts` and `dom.ts` (only lines 148-215 and 1575-1735 of the 1,820-line `dom.ts` were read; the rest was inventoried by declaration); in Android `data/`, `JourneyRepositoryImpl.kt`, `NetworkExploreRepository.kt`, `JourneyLogRepository.kt`, `remote/dto`, `remote/mapper`, and the datastore stores other than `StationMetaStore` and `RecentSearchStore`; in `ui/station`, `StationDetailScreen.kt` beyond line 140; in `:domain` `board/`, `StationVBoard.kt` beyond line 80. These are named in `component-inventory.md` and `code-structure.md`.
- **This run's shallow paths**: everything else under `apps/local-timetable/` (server layout engine and Lambda support modules, server and fe tests, remaining Android packages and `:domain` slices, the other Terraform files and deploy scripts, `scripts/`, `docs/`, `db/`, `mca/`) and the original `android/` and `server/poc` trees outside `live-sched`.
- **Pre-scan store_generation**: `sha256:84784cef057fd1f3c3ae9aa3446cbedb631fb7a4fa11d3effd7fd2394b063348`
- **Pre-scan source_fingerprint**: `git:a0355bbaf5b602e03b97695cea1f2542dc8a778f`
- **Pre-scan snapshot paths**: `server/poc/live-sched`, `apps/local-timetable`, `stations.xml`
- **Commit**: `f129fc77288e7f1335de54497d7af4eb936f28a8` (the value of `refs/heads/main` read from `.git`, which equals the developer handoff's `git rev-parse HEAD`; the architect shell could not run `git`). Working tree is dirty only in `aidlc/`, `.cursor/`, and untracked `apps/local-timetable/scripts/__pycache__/`.
- **Developer scan handoff**: `aidlc/spaces/default/intents/261212-release-0-5-stations-boa/inception/reverse-engineering/developer-scan.md`
- **Synthesizing agent**: aidlc-architect-agent
- **Conversation language**: English
- **Constraint**: do not import `schedule_poc` from `live-sched`, from `apps/local-timetable`, or from a successor package. The local timetable server code has no such import (`sqliteSchema.ts` header states it owns its SQL and imports neither package). `server/poc/schedule` was not opened.
- **Resolved**: the first attempt's "Not inspected: repo-root `stations.xml`" item. It is now analyzed; its schema, quality, and consumers are in `api-documentation.md`, `code-quality-assessment.md`, and `architecture.md`.
- **Still not verified**: slug uniqueness in `stations.xml`; a full per-name diff between `stationNames.ts` and `stations.xml` (CRS sets and coordinates are proven, names were sampled); any station positional errors other than `BUU`; contents of every test file; `networkSchematic.ts` and `metro_layout.py`.
- **Mint command**: `aidlc engine workspace codekb-scope-diff --mint --paths server/poc/live-sched,stations.xml,apps/local-timetable/package.json,apps/local-timetable/compose.yaml,apps/local-timetable/scripts/README.md,apps/local-timetable/server/src/,apps/local-timetable/server/package.json,apps/local-timetable/server/tsconfig.json,apps/local-timetable/server/Dockerfile,apps/local-timetable/server/README.md,apps/local-timetable/server/pnpm-workspace.yaml,apps/local-timetable/server/data/station-geo.json,apps/local-timetable/server/layout/README.md,apps/local-timetable/server/lambda/schematic_process/handler.py,apps/local-timetable/server/lambda/schematic_process/pipeline.py,apps/local-timetable/fe/src/,apps/local-timetable/fe/package.json,apps/local-timetable/fe/tsconfig.json,apps/local-timetable/fe/Dockerfile,apps/local-timetable/fe/nginx.conf,apps/local-timetable/android/build.gradle.kts,apps/local-timetable/android/settings.gradle.kts,apps/local-timetable/android/app/build.gradle.kts,apps/local-timetable/android/domain/build.gradle.kts,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/search/,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/navigation,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyViewModel.kt,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/settings/SettingsViewModel.kt,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/repository/StationRepository.kt,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/usecase/GetNearbyStationsUseCase.kt,apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/usecase/GetContextualStationsUseCase.kt,apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/,apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/Station.kt,apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/BoardModels.kt,apps/local-timetable/deploy/aws/terraform/apigateway.tf,apps/local-timetable/deploy/aws/apply-mca-artifacts.sh,apps/local-timetable/deploy/aws/run-server.sh,apps/local-timetable/deploy/aws/ingest-mca-from-s3.sh`
- **Mint result**: `b9f65543b1ec8c9c85b3061622086392ead15c57`

## Scope of Analysis

```yaml
scope_version: 1
kind: partial
intent: 261212-release-0-5-stations-boa
fingerprint: b9f65543b1ec8c9c85b3061622086392ead15c57
analyzed:
  paths:
    - server/poc/live-sched
    - stations.xml
    - apps/local-timetable/package.json
    - apps/local-timetable/compose.yaml
    - apps/local-timetable/scripts/README.md
    - apps/local-timetable/server/src/
    - apps/local-timetable/server/package.json
    - apps/local-timetable/server/tsconfig.json
    - apps/local-timetable/server/Dockerfile
    - apps/local-timetable/server/README.md
    - apps/local-timetable/server/pnpm-workspace.yaml
    - apps/local-timetable/server/data/station-geo.json
    - apps/local-timetable/server/layout/README.md
    - apps/local-timetable/server/lambda/schematic_process/handler.py
    - apps/local-timetable/server/lambda/schematic_process/pipeline.py
    - apps/local-timetable/fe/src/
    - apps/local-timetable/fe/package.json
    - apps/local-timetable/fe/tsconfig.json
    - apps/local-timetable/fe/Dockerfile
    - apps/local-timetable/fe/nginx.conf
    - apps/local-timetable/android/build.gradle.kts
    - apps/local-timetable/android/settings.gradle.kts
    - apps/local-timetable/android/app/build.gradle.kts
    - apps/local-timetable/android/domain/build.gradle.kts
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/data/
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/search/
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/station/
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/navigation
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyViewModel.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/settings/SettingsViewModel.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/repository/StationRepository.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/usecase/GetNearbyStationsUseCase.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain/usecase/GetContextualStationsUseCase.kt
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/board/
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/Station.kt
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model/BoardModels.kt
    - apps/local-timetable/deploy/aws/terraform/apigateway.tf
    - apps/local-timetable/deploy/aws/apply-mca-artifacts.sh
    - apps/local-timetable/deploy/aws/run-server.sh
    - apps/local-timetable/deploy/aws/ingest-mca-from-s3.sh
  components:
    - Live-sched POC
    - Local Timetable Server
    - Local Timetable Web Screen
    - Local Timetable Android App
    - Local Timetable Android Domain
    - Station catalogue (stations.xml)
shallow:
  paths:
    - ./
    - docs
    - android/docs
    - android/app/src/main/java/com/ukrailtracker/app/ui
    - android/app/src/main/java/com/ukrailtracker/app/domain
    - android/app/src/test
    - server
    - aidlc
    - .cursor
    - server/poc/kafka/.venv
    - server/poc/kafka/.offsets
    - server/poc/timetable
    - server/poc/schedule
    - android
    - server/poc/live-sched/.venv
    - server/poc/live-sched/live_sched.egg-info
    - server/poc/live-sched/.pytest_cache
    - server/poc/timetable/DATA-MODEL.md
    - server/poc/kafka
    - server/poc/live-sched/fixtures
    - server/poc/live-sched/data
    - server/poc/live-sched/output
    - server/poc/live-sched/docs
    - apps/local-timetable/server/layout
    - apps/local-timetable/server/lambda
    - apps/local-timetable/server/test
    - apps/local-timetable/fe/test
    - apps/local-timetable/android/app/src/test
    - apps/local-timetable/android/app/src/main/res
    - apps/local-timetable/android/app/src/main/AndroidManifest.xml
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/AppContainer.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/auth
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/domain
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/location
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/service
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/worker
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/auth
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/components
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/error
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/explore
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/home
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/journey
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/nearby/NearbyScreen.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/settings/SettingsScreen.kt
    - apps/local-timetable/android/app/src/main/java/com/ukrailtracker/localtimetable/ui/theme
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/map
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/model
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/network
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/route
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/service
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/spine
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/geo
    - apps/local-timetable/android/domain/src/main/kotlin/com/ukrailtracker/localtimetable/domain/time
    - apps/local-timetable/android/domain/src/test
    - apps/local-timetable/deploy
    - apps/local-timetable/scripts
    - apps/local-timetable/docs
    - apps/local-timetable/db
    - apps/local-timetable/mca
```
