# 07 — Design: Side-by-Side Journey Investigation Tooling

**Purpose:** Give engineers one command to pull down **MCA**, **CFA**, **Darwin Kafka (`applied_updates`)**, **local SQLite / `/service`**, and **live OpenLDBWS** data for a single journey — normalized into the same calling-point shape as `GetArrDepBoardWithDetails` / `GetServiceDetails` for instant side-by-side comparison.

Builds directly on existing scripts:
- [`apps/local-timetable/server/scripts/export-kafka-updates-csv.ts`](../../apps/local-timetable/server/scripts/export-kafka-updates-csv.ts)
- [`apps/local-timetable/server/scripts/download-train-kafka-csv.sh`](../../apps/local-timetable/server/scripts/download-train-kafka-csv.sh)

---

## 1. CLI interface

```bash
investigate-journey \
  --uid G43966 \
  --date 261230 \
  [--crs MKC] \
  [--sqlite apps/local-timetable/db/timetable.sqlite] \
  [--mca apps/local-timetable/mca/RJTTF*.txt] \
  [--cfa-dir path/to/cfas] \
  [--fetch-live] \
  [--export-fixture docs-or-contract-path] \
  [--format md|json|csv]
```

Alternate lookup when you only know the board row: `--from MKC --to EUS --dep 1509 --date 261230` (resolves matching `train_uid` and `service_guid` from SQLite, matching the workflow of `download-train-kafka-csv.sh`).

---

## 2. Data collectors

| # | Collector | Source | What it extracts |
|---|-----------|--------|------------------|
| 1 | **MCA collector** | Streaming scan of full `.MCA` | Every `BS`, `BX`, `LO`, `CR`, `LI`, `LT` for `--uid` (all STPs!) + any `AA` referencing `--uid` |
| 2 | **CFA collector** | Ordered replay of `.CFA` files | All `N`/`R`/`D` transactions touching `--uid` or its `AA` associations, tagged with sequence `nnn` and `last_file_ref` |
| 3 | **Darwin Kafka collector** | SQLite `applied_updates` (or optional remote EC2 SSH like `download-train-kafka-csv.sh`) | Chronological `schedule`, `TS`, `deactivated`, and (once logged) `association` payloads for `service_guid` + `update_run_date` |
| 4 | **Local DB & API collector** | SQLite read-only + local `GET /service` & `/board` | `journeys`, `calling_points`, `service_day`, `service_aliases`, and exact wire JSON |
| 5 | **Live OpenLDBWS collector** *(optional `--fetch-live`)* | `GetArrDepBoardWithDetails` + `GetServiceDetails` | Authoritative live board row & full calling points |

---

## 3. Canonical normalized output shape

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

## 4. Side-by-side table rendering (`--format md`)

The CLI aligns all sources by `(seq, tiploc, crs)` and marks differing cells with `⚠`:

```markdown
| seq | tiploc | crs | MCA pub/work | CFA delta | Darwin TS/sched | SQLite stored | Local /service | LDBWS live | Diff |
|----:|--------|-----|--------------|-----------|-----------------|---------------|----------------|------------|------|
| 0 | MKNM | MKC | - / 1509 (P4) | — | ptd 1509 et 1512 P4 | 1509 / 1512 P4 | 1509 / 1512 P4 | 1509 / 1512 P4 | OK |
| 4 | EUSTON | EUS | 1545 / 1545 | — | pta 1545 et 1549 | 1545 / 1545 ⚠ | 1545 / 1545 ⚠ | 1545 / 1549 | TIME_DRIFT_FORECAST |
```

Followed by a compact **chronological event timeline** merging CFA transactions and Darwin Kafka messages (`timestamp | source | offset/seq | summary of field delta`).

---

## 5. One-flag regression fixture export

Passing `--export-fixture` writes a scrubbed, minimal JSON case directly usable in:
- `apps/local-timetable/contract/board/cases/` (for `/board` & `/service` contract tests), or
- parser/kernel unit tests (once the Phase 2 `apply(store, update)` kernel lands).

No secrets (`x-apikey`, Kafka keys, SSH hostnames) are ever written into exported bundles or fixtures.
