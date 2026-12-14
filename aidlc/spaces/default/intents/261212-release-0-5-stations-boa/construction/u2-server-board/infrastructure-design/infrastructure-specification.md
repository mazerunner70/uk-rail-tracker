# Infrastructure specification: U2 `u2-server-board`

This Unit adds no infrastructure. The board code goes into the existing `server` container (Node 22, one process, one SQLite file). The only deployment change is one optional environment variable, `BOARD_CUTOVER`, which reaches the container through the existing env file. This document records that choice, the unchanged baseline, and what to watch for.

## Glossary

| Term | Meaning |
|---|---|
| `BOARD_CUTOVER` | Optional setting: the clock time (HH:MM or HHMM, London) at which a service day starts. Default `0400`. Read once at start-up. |
| Service day | The day a board belongs to, from the cutover to the next cutover (KDD-008). |
| Generation | The identity of the loaded timetable, taken from `feed_meta` (`load_day`, `hd_sequence`, `loaded_at`). |
| The server container | The `server` service in `apps/local-timetable/compose.yaml`, built from `apps/local-timetable/server/Dockerfile`. |
| The timetable file | The SQLite database under `/db` shared by the reader, the writer worker and the loader. |

## Deployment

| Facet | Choice | Rationale |
|---|---|---|
| Compute model | No change. The existing `server` container runs the new code. | The board is a route in the same HTTP process (logical-components). |
| Networking | No change. Same port 8080; no new route prefix, listener or outbound call. | The new board and `/service` parameters ride the existing routes. |
| Storage | No change to volumes. The timetable file gains two nullable columns and one index, at the next daily load or when the writer opens the file. | Columns and index are in `SCHEMA_SQL`; `ensureRunDateColumns` adds them to an existing file when the writer opens it (reliability design). |
| Environments | Same as today: local compose, and the AWS EC2 host started by `deploy/aws/run-server.sh`. | No environment is added. |
| Configuration | One new optional variable, `BOARD_CUTOVER`. It is not added to the `environment:` block of `compose.yaml`: the root `.env` already reaches the container through `env_file`, and on AWS through the `--env-file` in `run-server.sh`, so a value set there arrives and an unset one is absent. | The default (`0400`) stays in one place, the code. An `environment:` line would repeat it and, because `environment:` overrides `env_file:`, would make a bare `docker compose up` ignore a value in the root `.env`. An empty value from compose would also warn at every start (NFR3.3). |
| IaC | None. The Terraform under `deploy/aws/terraform` is untouched. | No cloud resource changes. |
| Resource sizing | No change. The benchmark (NFR1) is measured on the existing container; the board adds at most four short statements per request. | NFR1.1, NFR1.3, NFR10.6. |
| Secrets | None added. `BOARD_CUTOVER` is not a secret. | NFR7 (no new credential or personal data). |

## Infrastructure Services

| Service | Role | Configuration | Notes |
|---|---|---|---|
| SQLite timetable file | database | Existing. New index `idx_applied_updates_guid_run` on `applied_updates(service_guid, update_run_date)`; new columns `calling_points.live_run_date` and `applied_updates.update_run_date`. | Created by the loader in `SCHEMA_SQL`. An older file is brought up by `ensureRunDateColumns` when the writer opens it; the reader never alters the file. |
| Process memo | cache | `KnownStationRegistry`: one set per generation, in memory. | Lost on restart; costs one query to rebuild (NFR1.4). |
| Geo file | static data | Existing. Read once at start-up. | Part of the known-station check. |
| API Gateway / Cognito / CloudFront | edge | Existing. No change. | The new parameters are query strings on routes already forwarded. |
| Kafka consumer | input | Existing. No change to topics or credentials. | The writer adds the run date to what it stores (BR5.1 to BR5.3). |

## Shared Infrastructure

| Shared Resource | Owner Unit | Consumer Units | Access Boundary |
|---|---|---|---|
| Timetable SQLite file | this Unit for the board and `/service` reads; the loader and writer keep their existing owners | `u4-android-board-foundation`, `u5-web-board-foundation` through the HTTP API only | Read-only open by the reader; one writer worker; no client opens the file. |
| `BOARD_CUTOVER` setting | this Unit | none | Server process only. The apps receive `cutover` in the board answer and never read the variable. |

## Change list handed to Code Generation

| File | Change |
|---|---|
| `apps/local-timetable/compose.yaml` | No change. |
| `.env.example` | Add a commented `BOARD_CUTOVER=0400` line with one sentence of explanation. |
| `apps/local-timetable/server/Dockerfile` | No change. The default lives in the code. |
| `apps/local-timetable/deploy/aws/run-server.sh` | No change. The variable arrives through `ENV_FILE` when set. |
| `apps/local-timetable/server/src/sqliteSchema.ts` | New columns and index (functional design, entities). |

## Risks

| Risk | Handling |
|---|---|
| A deploy with an invalid or empty `BOARD_CUTOVER`. | One start-up warning and the `0400` default (NFR3.3, NFR8.1); never a failure to start. Unset gives the default with no warning. |
| A file loaded before this release, with no run-date columns. | The reader shows scheduled values only (NFR3.5). The columns and index arrive when the writer opens the file (it needs the Kafka settings) or at the next load, whichever is first (NFR3.7); stored values from before then stay scheduled-only and newer ones are live. |
| The new index lengthens the daily load. | Measured in Build and Test; the table is small beside `calling_points`. |

## Upstream design used

| Source | What this document took from it |
|---|---|
| `performance-design.md` | The four-statement shape, the new index on recorded updates and the benchmark method (storage and sizing rows; the index in the SQLite file row). |
| `security-design.md` | No new credential or personal data; the variable is not a secret (secrets row). |
| `scalability-design.md` | One instance, no scaling step (compute and sizing rows). |
| `reliability-design.md` | `ensureRunDateColumns`, the read-only reader and the degradation for an old file (storage row and risks). |
| `observability-design.md` | The single start-up warning and the benchmark evidence record (risks row; see `monitoring-design.md`). |
| `logical-components.md` | The inventory and the handover that `BOARD_CUTOVER` is the only environment addition. |
| `components.md` | The component names and the shared-file boundary (shared infrastructure table). |
| `functional-spec.md` | Legacy mode and the run-date columns that make the deployment order safe (see `cicd-pipeline.md`). |
