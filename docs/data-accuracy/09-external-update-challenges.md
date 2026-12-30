# 09 — External Update Challenges (Community & Spec Notes)

**Purpose:** Capture known real-world update challenges reported by UK rail developers (Open Rail Data Talk, Rail Data Marketplace, Network Rail, and RSP documentation) across **Darwin Push Port**, **CIF / MCA / CFA**, and **OpenLDBWS**, mapped directly to mitigations in `uk-rail-tracker`.

---

## 1. Darwin Push Port (especially via RDM Kafka)

| Challenge | What happens in the wild | Mitigation for `uk-rail-tracker` |
|-----------|--------------------------|----------------------------------|
| **Multi-partition out-of-order delivery** | On RDM Kafka topics, updates for the same `rid` are not guaranteed to land on a single partition. Because Kafka only preserves ordering *within* a partition, an older `TS` update (forecast or platform) can arrive *after* a newer cancellation or `deactivated` message. | Guard every live write with **`Pport/@ts`** (see [`05-transform-and-dispositions.md`](05-transform-and-dispositions.md)): reject/ignore stale updates whose `Pport/@ts` is older than `last_applied_ts` on the target `(service_guid, run_date, stop)`. Never rely on blind "last write wins". |
| **Updates arriving before creation (`atRemoved`, cancel, `deactivated`)** | Due to ordering skew, a retraction (`atRemoved="true"`), cancellation, or `deactivated` message can arrive before the `schedule` or `TS` that creates the `rid` mapping. | Never crash on an unknown `rid`; buffer briefly or ignore cleanly and record in `UPS-05` ([`08-daily-store-audit.md`](08-daily-store-audit.md) §2.6). |
| **Volatile mid-journey rewrites** | Darwin focuses on *what is about to happen*. Trains routinely skip stops, terminate short, divert, or split/join dynamically. | Apply full Darwin `schedule` updates (`OR`/`OPOR`/`IP`/`OPIP`/`PP`/`DT`/`OPDT`, `@can`, `divertedVia`, `deleted`) as run-date-scoped overrides (`D-02`). |
| **`rdelay` / non-monotonic re-routes** | After a re-route rejoins the booked path, scheduled times can step backwards; `rdelay` is added to the previous location's forecast lateness (P75301004 Issue 27). | Do not assume strict chronological monotonicity on re-routed stops; preserve `rdelay` and handle it explicitly in `TMP-03` / `UPS-07`. |
| **Do not synchronously couple Darwin with TRUST** | Community guidance stresses keeping Darwin's volatile predictive stream separate from historical/actual TRUST movement feeds. | Treat Push Port as its own live projection layer; use `@src` / `@atClass` for telemetry only (`UPS-02`). |
| **Idempotency across snapshots & replays** | Periodic snapshots (`sR`) and consumer restarts replay previously seen updates. | Ensure `applyDarwin` is idempotent on duplicate `(rid, Pport/@ts)` and never double-applies side effects. |

---

## 2. CIF / MCA / CFA & STP Overlays

| Challenge | What happens in the wild | Mitigation for `uk-rail-tracker` |
|-----------|--------------------------|----------------------------------|
| **Multi-layer STP precedence & phantom trains** | Overlapping `P`, `O`, `C`, and `N` schedules create duplicate or ghost trains if identity keys (`UID + date_runs_from + STP`) or transaction codes (`N`/`R`/`D`) are handled loosely. | Enforce CIF identity + strict `C > O > P` (and standalone `N`) resolution with conflict auditing (`CIF-01`). |
| **Cancellation leakage across dates** | A date-specific cancellation applied too broadly wipes out valid running dates of the same `UID`; missing late-night updates leaves ghost trains on boards. | Scope cancellations strictly to `(train_uid, calendar_date)` in `service_day` and `runOverrides[guid\|runDate]` — never mutate shared `journeys.status`. |
| **Midnight crossover drift** | When an STP overlay shifts a train across midnight relative to the base `MCA` schedule, mismatched day offsets clip, truncate, or drop the service. | Resolve every stop's physical time via `withPhysicalTimes()` and keep `run_date` keyed on the train's start date (KDD-008). |
| **Association breakage (`JJ`/`VV`)** | Updating a parent train via STP without updating its linked `AA` record orphans or misaligns the joining/dividing portion. | Parse and version `AA` records by their own CIF identity + STP precedence (`02-spec-cif-mca-cfa.md` §3.5), not blindly copied onto parent rows. |
| **Orphaned STP / VSTP overlays** | An STP or VSTP modification arrives for a `UID` absent from the loaded `MCA` window. | Handle standalone `STP=N` / VSTP inserts in `runOverrides` rather than dropping them silently (`D-02`). |
| **WTT vs public time drift** | Overlays often adjust working timings (`WTT`) without changing public advertised times (`PTA`/`PTD`). | Keep `wtt_*` and `public_*` in separate columns; never overwrite `public_*` with `WTT` unless public time is blank per spec. |
| **Fixed-width off-by-one bugs** | Legacy 80-byte fixed-width CIF slices silently corrupt fields if a single column boundary shifts (e.g. `AA` routed as `TI` in our current `mcaLoadSteps.ts`, `D-06`). | Verify every record layout sums to 80 bytes (`02-spec-cif-mca-cfa.md`) and lock column parsers with fixture tests. |
| **Best-effort delivery windows & empty feeds** | RSPS5046 §7.3.1 explicitly does not guarantee the 22:30–01:00 delivery window; after 16:00 an Empty feed (last good full + empty CFA) is sent. | Track empirical arrival times and empty feeds (`UPS-09`) and enforce `feed_receipt` chain checks (`CIF-08`). |

---

## 3. Darwin Push Port vs OpenLDBWS Discrepancies

| Challenge | Why the two feeds differ | Mitigation for accuracy detector (`06`) |
|-----------|--------------------------|-----------------------------------------|
| **Platform suppression & flicker** | OpenLDBWS hides unconfirmed/suppressed platforms tailored for station boards, while Push Port streams raw `plat` attributes (`platsup`, `cisPlatsup`, `conf`). | Respect `platsup` / `cisPlatsup` before comparing platforms and apply a **30 s skew retry** before counting a mismatch. |
| **`"Delayed"` / `"On time"` vs raw times** | OpenLDBWS translates raw prediction states into display strings (`"On time"`, `"Delayed"`, `"Cancelled"`, `"No report"`). Push Port carries `et`, `wet`, `etUnknown`, and `delayed` separately. | Normalize `"On time"` → scheduled time, `"Delayed"` → `delayed`/`etUnknown`, and **never** leak `wet` into public `et` (`D-05`). |
| **Station-window context** | OpenLDBWS filters services to a station's viewing window (e.g. 120 min ahead) and attaches only relevant `nrccMessages` / `adhocAlerts`. Push Port emits the entire lifecycle network-wide. | Mirror the exact `timeOffset`/`timeWindow` and `operatorCode` filter when comparing `/board` against `GetArrDepBoardWithDetails`. |

---

## 4. Source links

### Authoritative local specs
- [`RSPS5046 P-04-02 Timetable Information Data Feed Interface Specification.pdf`](../../server/poc/timetable/RSPS5046%20P-04-02%20Timetable%20Information%20Data%20Feed%20Interface%20Specification.pdf) — §7.3 delivery window disclaimer & empty feeds; §5.3–§5.5 CIF layouts & STP.
- [`P75301004 Push Port Data Interface Specification Issue 27.pdf`](../../apps/local-timetable/docs/darwin-push-port/P75301004%20Push%20Port%20Data%20Interface%20Specification%20Issue%2027.pdf) — `schedule` ordering disclaimer, `rdelay`, `atRemoved`, heartbeats.
- [`RSPS5053 P-01-01 Darwin PubSub via RDM.pdf`](../../apps/local-timetable/docs/darwin-push-port/RSPS5053%20P-01-01%20Darwin%20PubSub%20via%20RDM.pdf) — RDM Kafka transport.

### External & community sources
- [Open Rail Data Talk (Google Group)](https://groups.google.com/g/openraildata-talk) — community discussions on Darwin Push Port partitioning, out-of-order messages, `atRemoved`, `RID`/`UID` mapping, and Darwin vs TRUST separation.
- [Rail Data Marketplace — Darwin Push Port](https://raildata.org.uk/) — official RDM PubSub / Kafka and OpenLDBWS product documentation.
- [National Rail Open Data / Developer Portal](https://www.nationalrail.co.uk/developers/) — Darwin data feeds & OpenLDBWS overview.
- [Network Rail Open Data — VSTP / Schedule feeds](https://www.networkrail.co.uk/who-we-are/transparency-and-ethics/transparency/open-data-feeds/) — official CIF, STP, and VSTP feed descriptions.
- [Rail Delivery Group / RSP Accreditation — RSPS5046 & Push Port specs](https://www.rspaccreditation.org/) — interface specifications index.
- [OpenLDBWS / Darwin API notes (PyNRE / nre-darwin-py docs)](https://readthedocs.org/) — OpenLDBWS `"On time"` / `"Delayed"` board formatting behavior.
