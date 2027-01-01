# 07 — Design: Side-by-Side Journey Investigation Web Interface

**Purpose:** Give engineers a local web interface to inspect **MCA**, **CFA**, **Darwin Kafka (`applied_updates`)**, **local SQLite / `/service`**, and **live OpenLDBWS** data for a single journey — normalized into the same calling-point shape as `GetArrDepBoardWithDetails` / `GetServiceDetails` — and run **defined comparisons against the same trains** (reusable comparison definitions, source selections, field masks, and baseline snapshots).

Builds directly on existing scripts:
- [`apps/local-timetable/server/scripts/export-kafka-updates-csv.ts`](../../apps/local-timetable/server/scripts/export-kafka-updates-csv.ts)
- [`apps/local-timetable/server/scripts/download-train-kafka-csv.sh`](../../apps/local-timetable/server/scripts/download-train-kafka-csv.sh)

---

## 1. Web interface & API overview

A lightweight local web UI (served alongside or from the local dev server) backed by a small read-only investigation API.

### Lookup & navigation
- **Direct journey lookup:** `train_uid` + `date` (e.g. `G43966`, `261230`), with optional `crs` focus.
- **Board-row lookup:** `from` / `to` / departure time / `date` (e.g. `MKC` → `EUS`, `1509`, `261230`), resolving matching `train_uid` and `service_guid` from SQLite.
- **URL-addressable state:** Every lookup, selected source set, and active comparison definition is encoded in query parameters so investigations are shareable and reloadable.

### Core UI views
1. **Journey Header & Identity Bar** — Shows `uid`, `runDate`, `rid`, `serviceGuid`, `stp`, `rsid`, overall status (`cancelled`, `deactivated`, reasons), and data-source freshness timestamps.
2. **Side-by-Side Calling-Point Matrix** — Aligns all selected sources by `(seq, tiploc, crs)`, highlights differing cells with `⚠`, and shows a per-row diff classification (e.g. `OK`, `TIME_DRIFT_FORECAST`, `PLATFORM_MISMATCH`, `STOP_MISSING`).
3. **Chronological Event Timeline** — Merges CFA transactions and Darwin Kafka messages into one filterable timeline (`timestamp | source | offset/seq | field delta`).
4. **Raw Source Inspector** — Expandable drawer per source showing the underlying MCA record, CFA delta, Kafka JSON payload, SQLite row, or wire `/service` JSON.
5. **Defined Comparisons & Train Sets** — Configure, save, and re-run named comparison definitions against the exact same trains.

### Backing HTTP endpoints (local only)
- `GET /api/investigate/resolve?from=MKC&to=EUS&dep=1509&date=261230` — Resolves candidate `train_uid` / `service_guid` pairs.
- `POST /api/investigate/query` — Runs selected collectors for one or more journeys and returns normalized payloads + diffs.
- `GET /api/investigate/comparisons` & `POST /api/investigate/comparisons` — Lists and saves defined comparison presets (train list, sources, compared fields, tolerances, optional pinned baseline).
- `POST /api/investigate/export-fixture` — Downloads a scrubbed, minimal JSON regression fixture.

---

## 2. Defined comparisons against the same trains

To make accuracy checks repeatable as parsers, transforms, or feeds change, the UI supports **comparison definitions** (stored as JSON in a local directory or exported/committed alongside test cases):

```json
{
  "id": "mkc-eus-peak-drift",
  "name": "MKC -> EUS peak forecast drift",
  "trains": [
    { "uid": "G43966", "date": "261230", "crs": "MKC" }
  ],
  "sources": ["mca", "cfa", "darwin_kafka", "sqlite", "local_api", "ldbws"],
  "baseline": "ldbws",
  "fields": ["sta", "std", "eta", "etd", "platform", "isCancelled", "activity"],
  "tolerances": {
    "timeMinutes": 0
  }
}
```

Key workflows:
- **Re-run against the same train set:** Pick a saved comparison definition and re-run it after a code or data change to verify whether the same trains still show the same diffs.
- **Before / after snapshot diff:** Pin a captured run as a baseline and compare a fresh run against it for the exact same `(uid, runDate)` list.
- **Source-vs-source focus:** Toggle which sources participate (e.g. `sqlite` vs `local_api`, or `darwin_kafka` vs `ldbws`) and which fields count as a mismatch.
- **Summary roll-up:** For multi-train comparison definitions, show a top-level table of trains with pass/fail/drift counts and click through into the side-by-side matrix for any train.

---

## 3. Data collectors

| # | Collector | Source | What it extracts |
|---|-----------|--------|------------------|
| 1 | **MCA collector** | Streaming scan of full `.MCA` | Every `BS`, `BX`, `LO`, `CR`, `LI`, `LT` for `uid` (all STPs!) + any `AA` referencing `uid` |
| 2 | **CFA collector** | Ordered replay of `.CFA` files | All `N`/`R`/`D` transactions touching `uid` or its `AA` associations, tagged with sequence `nnn` and `last_file_ref` |
| 3 | **Darwin Kafka collector** | SQLite `applied_updates` (7-day window where disk allows), falling back to the permanent S3 `feed-recorder` archive (90-day lifecycle) for older runs | Chronological `schedule`, `TS`, `deactivated`, and (once logged) `association` payloads for `service_guid` + `update_run_date` |
| 4 | **Local DB & API collector** | SQLite read-only + local `GET /service` & `/board` | `journeys`, `calling_points`, `service_day`, `service_aliases`, and exact wire JSON |
| 5 | **Live OpenLDBWS collector** *(optional toggle)* | `GetArrDepBoardWithDetails` + `GetServiceDetails` | Authoritative live board row & full calling points |

---

## 4. Canonical normalized output shape

Every collector emits the same normalized structure mirroring OpenLDBWS `ServiceDetails`:

```json
{
  "source": "mca | cfa | darwin_kafka | sqlite | local_api | ldbws",
  "capturedAt": "2026-12-30T17:30:00Z",
  "identity": { "uid": "G43966", "runDate": "261230", "rid": "20261230...", "serviceGuid": "G43966_261213_P", "stp": "P", "rsid": null },
  "status": { "cancelled": false, "deactivated": false, "cancelReason": null, "delayReason": null },
  "callingPoints": [
    {
      "seq": 0,
      "tiploc": "MKNM",
      "crs": "MKC",
      "sta": null,
      "std": "1509",
      "wta": null,
      "wtd": "1509",
      "eta": null,
      "etd": "1512",
      "ata": null,
      "atd": null,
      "platform": "4",
      "plannedPlatform": "4",
      "platformSuppressed": false,
      "activity": "TB",
      "isCancelled": false,
      "length": 8
    }
  ]
}
```

---

## 5. Side-by-side matrix rendering

The web table aligns all selected sources by `(seq, tiploc, crs)` and marks differing cells with `⚠`:

| seq | tiploc | crs | MCA pub/work | CFA delta | Darwin TS/sched | SQLite stored | Local /service | LDBWS live | Diff |
|----:|--------|-----|--------------|-----------|-----------------|---------------|----------------|------------|------|
| 0 | MKNM | MKC | - / 1509 (P4) | — | ptd 1509 et 1512 P4 | 1509 / 1512 P4 | 1509 / 1512 P4 | 1509 / 1512 P4 | OK |
| 4 | EUSTON | EUS | 1545 / 1545 | — | pta 1545 et 1549 | 1545 / 1545 ⚠ | 1545 / 1545 ⚠ | 1545 / 1549 | TIME_DRIFT_FORECAST |

Followed by the **chronological event timeline** merging CFA transactions and Darwin Kafka messages (`timestamp | source | offset/seq | summary of field delta`).

---

## 6. One-click regression fixture export

Clicking **Export fixture** in the web UI writes a scrubbed, minimal JSON case directly usable in:
- `apps/local-timetable/contract/board/cases/` (for `/board` & `/service` contract tests), or
- parser/kernel unit tests (once the Phase 2 `apply(store, update)` kernel lands).

No secrets (`x-apikey`, Kafka keys, SSH hostnames) are ever written into exported bundles or fixtures.
