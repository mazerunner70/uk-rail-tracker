# Dependencies — uk-rail-tracker

Library versions: see `technology-stack.md`.

## External systems

| Dependency | Consumer | Protocol |
|------------|----------|----------|
| RDM OpenLDBWS | Darwin LDB Clients | HTTPS + `x-apikey` |
| RDM Darwin PubSub | Kafka PubSub POC; Live-sched consume; Local Timetable Server overlay worker (`kafkajs`); Schedule harvest optional | Kafka SASL_SSL / PLAIN. RDM allows one consumer per group id |
| National Rail CIF MCA | Schedule POC; Live-sched `load`; Local Timetable Server `POST /load`; Timetable samples | File stream (`RJTTF*.txt` / `.mca`). Live-sched default path `server/poc/timetable/RJTTF944MCA.txt`. Local timetable reads `apps/local-timetable/mca/` (read-only mount); exactly one file whose name has today's London `YYYYMMDD` |
| National Rail Knowledgebase stations content | `stations.xml` (bundled once, 2026-08-02) | Static file in git; no refresh path |
| AWS Cognito | Local Timetable Web Screen; Local Timetable Android App | Hosted UI OAuth bearer tokens |
| AWS API Gateway (JWT), CloudFront, EC2:8080, S3, SSM, ECR/Lambda | Local Timetable AWS Deploy; server schematic artifacts and MCA intake | HTTPS; CORS is configured at API Gateway, not in the Node server |
| Daily CFA update zip | Live-sched `cfa-update` | Local `*.zip` in `CFA_WATCH_DIR`, stdlib `zipfile`, one CFA member. Not an object-store notification |

## Internal cross-package

```text
android/:app
  └── copies stations.xml → assets (preBuild)
  └── Darwin LDB Clients (in-module)

apps/local-timetable
  ├── fe (web screen) ──/api/*──► nginx ──► server:8080 (compose) or CloudFront → API Gateway → EC2:8080
  │     └── stationNames.ts (static CRS→name; same CRS set as stations.xml, no generator)
  ├── android/:app ──API_BASE_URL (default http://10.0.2.2:8080)──► server
  │     ├── :domain (module dependency; hand-ported mirror of fe logic)
  │     └── copyStationsAsset: repo-root stations.xml → src/main/assets/stations.json (before preBuild; silent no-op if the source is missing;
  │           copy is git-ignored; outside the CI path filter android/**)
  ├── server
  │     ├── better-sqlite3 → db/timetable.sqlite (reader read-only; sqliteReplacer and overlayWriter write)
  │     ├── kafkajs worker thread → Darwin PubSub (pause/resume around /load)
  │     ├── data/station-geo.json (schematic layout only; same CRS set as stations.xml, no generator)
  │     ├── server/layout + lambda/schematic_process via metroLayoutBridge / S3 artifacts (METRO_LAYOUT_ENGINE)
  │     └── does NOT import schedule_poc or live-sched (sqliteSchema.ts header)
  ├── deploy/aws: S3 → Lambda (handler.py) → SSM → apply-mca-artifacts.sh → POST /load on the host
  ├── compose.yaml: screen depends_on server; db sleeper holds ./db; server mounts ./mca:ro and ./db; optional ../../.env for KAFKA_*
  └── fe image copies a host-built dist/ (host build step in scripts/rebuild-and-deploy*.sh); server image builds in Docker

stations.xml
  └── read at build time only by android copyStationsAsset; not read by server, fe, :domain, or tests

server/poc/live-sched (live_sched)
  └── sqlite3 schema via db/repository (seven tables, one file)
  └── dotenv → workspace-root .env
  └── confluent-kafka → Darwin PubSub (consume only; lazy import)
  └── stdlib zipfile → CFA inbox (cfa-update)
  └── demo and tests via the package install
  └── scripts/compare_mca_to_db.py duplicates loader flush rules and is excluded from the distribution
  └── does NOT import schedule_poc
  └── no in-repo Python outside this tree imports live_sched (2026-10-20; the live-sched side confirmed 2026-10-25)

server/poc/schedule (schedule_poc)
  └── sqlite3 schema via db/repository
  └── optional Kafka overlay (classify/harvest/replay)
  └── demo/tests import package via pythonpath
  └── not opened since the prior scan
  └── live-sched, the local timetable, and any successor must not import this package

server/poc/kafka
  └── sibling modules: config, consumer_utils, offset_store
  └── no packaging; not imported as a published lib by schedule or live-sched
  └── not opened since the prior scan; live_sched/config.py names it as the credential-name source

server/poc/timetable
  └── design/sample only — no code dependency edge into schedule/live-sched
  └── not opened since the prior scan. A prior scan skimmed the opening of DATA-MODEL.md

server/PLAN.md
  └── design reference only — no runtime import
```

The seven-table schema and the CIF parsing rules exist in three independent implementations (Schedule POC, Live-sched, Local Timetable Server). There is no shared module or contract test between them, between the web, server, and Android `:domain` projections, or between the three station-identity copies (`stations.xml`, `stationNames.ts`, `station-geo.json`; same 2,612 CRS today, no generator).

## Build config files

- Android (`android/`): `android/{settings,build,app/build}.gradle.kts`, `gradle.properties`, wrapper props (prior scan)
- Local timetable: `apps/local-timetable/{package.json,compose.yaml,pnpm-lock.yaml}` (the root lockfile is 114 bytes); `server/{package.json,tsconfig.json,Dockerfile,pnpm-workspace.yaml,package-lock.json,pnpm-lock.yaml}`; `fe/{package.json,esbuild.config.mjs,tsconfig.json,Dockerfile,nginx.conf,pnpm-lock.yaml}`; `android/{build,settings,app/build,domain/build}.gradle.kts`, `gradle.properties`, `local.properties.example`; `deploy/aws/terraform/*.tf` (`apigateway.tf` read, the rest by grep); `scripts/*.sh`
- Live-sched: `server/poc/live-sched/pyproject.toml` (setuptools; no Makefile, Dockerfile, tox, ruff, or mypy in-tree)
- Schedule: `server/poc/schedule/{pyproject.toml,requirements.txt}` (prior scan)
- Kafka: `server/poc/kafka/requirements.txt` (prior scan)
- Typecheck: `server/pyrightconfig.json` (**kafka only** — live-sched excluded; prior scan). The fe has a `noEmit` type-check configuration but no script wired to it
- CI: `.github/workflows/local-timetable-android.yml` (see `code-quality-assessment.md`)
- Ignore: root `.gitignore` (CIF dumps, AI-DLC machine-local, `.env` patterns). Live-sched `.gitignore` excludes `data/*.sqlite`, `output/*.csv`, `output/db-changes.md`, `.venv/`, and `.pytest_cache/`. `apps/local-timetable/{db,mca}` contents are git-ignored. `apps/local-timetable/android/.gitignore` excludes the generated `stations.json` asset

## Secrets hygiene

Kafka, schedule, live-sched, and local timetable `KAFKA_*` settings come from gitignored `.env` files and must not be committed. Android API keys sit in `local.properties` (prior scan). Live-sched README: project-local `.venv` under `server/poc/live-sched`; do not install into the system Python. Required consume secrets are `KAFKA_CONSUMER_KEY` and `KAFKA_CONSUMER_SECRET` (SASL PLAIN over SSL). They are not written to the Kafka CSV. This store does not record secret values. Architecture text does not list the setting names; the consume contract in `api-documentation.md` does.

## Planned (absent)

`server/{api,ingest,infra}` from PLAN Appendix B — no package edges yet. No S3 bucket, Glue job, or Athena workgroup is declared in the live-sched tree. The local timetable's Terraform provisions its own AWS stack; it is not the PLAN.md topology. A server station table and `GET /v1/stations` (PLAN.md) have no code.
