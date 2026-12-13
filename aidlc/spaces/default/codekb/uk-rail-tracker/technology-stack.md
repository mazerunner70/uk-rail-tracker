# Technology Stack — uk-rail-tracker

Versions from the prior store, the live-sched rows checked against the 2026-10-25 scan, and the local timetable rows from the 2026-12-12 scan (including its same-day widening). Cross-ref dependency graph → `dependencies.md`.

## Languages and runtimes

| Tech | Version / constraint | Where |
|------|----------------------|-------|
| Kotlin | 2.2.10 | `android/` (prior scan) and `apps/local-timetable/android` (2026-12-12) |
| TypeScript | `^5.8.3`, `strict: true` | `apps/local-timetable/server` (NodeNext ESM) and `fe` (bundler resolution) |
| Node | `>=22` (`engines`; Dockerfile `node:22-bookworm-slim`) | local timetable server and fe tooling |
| Python | ≥3.12 (3.12 in kafka POC, prior scan) | `server/poc/schedule`, `server/poc/kafka`, `server/poc/live-sched`; layout engine and Lambda under `apps/local-timetable/server` (versions not read; the server image carries a Python venv for MILP) |
| JSON (`stations.xml`) | the file extension is `.xml`; the content is JSON | repo-root station catalogue, 54.7 MB (see `api-documentation.md`) |
| Markdown / CIF | — | docs, PLAN, timetable samples |

The workflow language list has recorded TypeScript; the 2026-10-25 deep scan covered Python (`requires-python = ">=3.12"`), and the 2026-12-12 deep scan covers the TypeScript server and web screen. The on-disk live-sched `.venv` sits on a `python3.14` path; that tree was not inspected beyond the path name.

## Local timetable server and web screen (deep, 2026-12-12)

| Tech | Version | Purpose |
|------|---------|---------|
| pnpm | 10.12.1 (declared) | Package manager; the server Dockerfile runs `npm install && tsc` instead, and `server/package-lock.json` coexists with `pnpm-lock.yaml` |
| better-sqlite3 | `^11.10.0` (types `^7.6.13`) | SQLite access (`pnpm.onlyBuiltDependencies`) |
| kafkajs | `^2.2.4` | Darwin overlay consumer in a worker thread (SASL/plain; one consumer per group id) |
| tsx | `^4.19.3` | Test runner loader |
| node:test | Node 22 built-in | Server and fe tests |
| esbuild | `^0.25.2` | fe bundler |
| @happy-dom/global-registrator | `^21.0.3` | fe DOM tests |
| nginx | `1.27-alpine` | fe static hosting and `/api/` proxy |
| Docker Compose | `compose.yaml` | fe 8081, server 8080, alpine `db` sleeper |
| Terraform (AWS provider) | `5.100.0` (lockfile) | EC2, API Gateway JWT, CloudFront, Cognito, S3, Lambda, budget; a local untracked `.terraform` directory holds state and plugin |
| Python + PuLP + HiGHS (MILP) | versions not read (`requirements.txt` not opened) | Metro layout (`METRO_LAYOUT_ENGINE` = `milp` \| `geo` \| `external`, spawned by `metroLayoutBridge.ts`; default MILP timeout 1,200 s) |
| boto3 | not read | AWS Lambda schematic handler |

No web framework on the server (plain `node:http`) and no UI framework on the web screen (hand-rolled DOM helper in `dom.ts`).

## Android build and UI

Prior scan for `android/`; the same versions were confirmed in the local timetable Android `build.gradle.kts` files (2026-12-12).

| Tech | Version | Purpose |
|------|---------|---------|
| Android Gradle Plugin | 9.3.3 | Build. `compileSdk`/`targetSdk` 35, `minSdk` 26, Java and Kotlin target 17 |
| Gradle Wrapper | 9.5.0 | Build |
| KSP | 2.3.6 | Room compiler. The number does not follow Kotlin 2.2.10; verify it resolves |
| Jetpack Compose BOM | 2024.10.01 | UI |
| Navigation Compose | 2.8.4 | Navigation |
| Lifecycle / ViewModel Compose | 2.8.7 | Presentation |
| Room | 2.8.4 | Local SQLite (local timetable: `exportSchema = false`, `AppDatabase` `version = 2`, built with `fallbackToDestructiveMigration()` in `AppContainer.kt`; holds `stations` and `journey_log`) |
| DataStore Preferences | 1.1.1 | Favourites / commute prefs; `stations_db_version`; recent searches (`MAX_RECENT = 8`) |
| WorkManager | 2.9.1 | Background refresh / geofence |
| OkHttp | 4.12.0 | Darwin HTTP (`android/`); local timetable API client |
| kotlinx-serialization-json | 1.7.3 | Local timetable DTOs |
| Play Services Location | 21.3.0 | GPS / geofences |
| kotlinx-coroutines | 1.9.0 | Async |

The `stations.json` import uses a streaming `JsonReader` over a `ByteArrayInputStream` (`StationsJsonParser`), after the whole asset is read into one byte array.

## Android test

| Tech | Version |
|------|---------|
| JUnit | 4.13.2 |
| Robolectric | 4.14.1 (`android/`, prior scan; not seen in the local timetable scan) |
| kotlinx-coroutines-test | 1.9.0 |
| OkHttp MockWebServer, `org.json` | local timetable `LocalTimetableApiClientTest` |

Local timetable Android has no instrumented tests (`enableAndroidTest = false`).

## Python POC — live-sched (deep, 2026-10-25)

| Tech | Version | Purpose |
|------|---------|---------|
| setuptools | ≥68 (`setuptools.build_meta`) | Packaging and the `live-sched` console script |
| python-dotenv | ≥1.0,<2 | Workspace-root `.env` (`override=False`) |
| confluent-kafka | ≥2.3,<3 | Darwin PubSub consumer, imported inside `iter_kafka_messages` |
| pytest | ≥8.0,<9 (optional `dev`) | Tests. `testpaths = ["tests"]`, `pythonpath = ["."]` |
| sqlite3, zipfile, csv, json, argparse, dataclasses, logging | stdlib | Persistence, CFA zip extract, Kafka CSV, CLI |

An unused `.venv` listing shows `pytest-8.4.2`. That install was not executed. The declared range remains `>=8.0,<9`.

No web framework, ORM, AWS SDK, Glue client, Athena client, or S3 client in live-sched. No watchdog: `cfa-update` lists the watch folder once per invocation. No HTTP server and no UI toolkit in that tree.

## Python POC — schedule / kafka (prior)

Not reopened.

| Tech | Version | Purpose |
|------|---------|---------|
| stdlib sqlite3 | stdlib | Schedule persistence |
| pytest | ≥8,<9 | Schedule tests |
| confluent-kafka | ≥2.6.0 | Kafka client (kafka POC) |
| python-dotenv | ≥1.0.0 | `.env` loading |
| fastavro | ≥1.9.0 | Avro decode attempts in the kafka POC. Not a live-sched dependency. |

## Not present

- Retrofit (product docs may still mention it; Android transport is OkHttp)
- JaCoCo, Kover, coverage.py, pytest-cov, c8/nyc in any package
- ESLint, Prettier, Biome, detekt, ktlint, or `.editorconfig` under `apps/local-timetable`
- CI workflow, Dockerfile, Makefile, lockfile, or `requirements.txt` under `server/poc/live-sched`
- AWS SDK, Glue, Athena, or an S3 client in the live-sched package
- A filesystem watcher library
- A station search backend (no search index, FTS table, or station table anywhere server-side; Android search is plain SQL `LIKE`)
- A generator or contract test for the station data copies (no script in `scripts/` or `server/` regenerates `stationNames.ts` or `station-geo.json`)
