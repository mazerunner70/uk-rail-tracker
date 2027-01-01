# Data Accuracy — Release 0.7.8 Specification Pack

This directory is the peer to [`../kdd/`](../kdd/) holding the **closed data-accuracy specifications**, gap analysis, and verification-tooling designs for making `uk-rail-tracker`'s timetable and live-running data model **> 99.9% accurate** against authoritative National Rail feeds.

It implements the planning and human-spec step of Confluence [Release 0.7.8 - Data accuracy](https://mazer92.atlassian.net/wiki/spaces/URT/pages/7176193/Release+0.7.8+-+Data+accuracy):

1. **Human spec** (this folder) — closed alphabets, field-by-field catalogues, start-state classes, next states, frames, and tool designs.
2. **Feed recorder ingress** — permanent standalone Rust `feed-recorder` binary owning the **single permitted RDM `KAFKA_GROUP_ID`** (see [`13-server-architecture.md`](13-server-architecture.md)), writing raw Darwin Kafka messages to a local rolling spool (for `server-rs`) and gzipped hourly to S3, plus copies of MCA/CFA files.
3. **Recast server & ingest in Rust** — `apps/local-timetable/server-rs` (Cargo workspace: `kernel`, `adapters`, `server`, `detector`, `investigate-ui`, `feed-recorder`), pure `no_std + alloc` `apply(store, update)` kernel (`enum`/`match` + newtypes) sized for all-TOC scale on `t4g.micro` (1 GB RAM, 30 GB gp3), deployed alongside TS with a GHA `backend: ts|rust` switch.
4. **Contracts & formal proofs** — encode every rule ID (`T-CIF-nn`, `T-DAR-nn`, `INV-nn`) from [`05-transform-and-dispositions.md`](05-transform-and-dispositions.md) with **mandatory `kani` harnesses** + `proptest`, emitting an auditable CI traceability matrix.
5. **Persist check** — always-on SQLite projection check for the affected keys written by each micro-batch (`O(batch size)`), plus full-table check in CI/replay and weekly audit.
6. **Continuous verification** — daily store audit, live accuracy detector vs OpenLDBWS, weekly MCA drift check against `raildata-ingest-0701`, and the side-by-side journey investigation web UI.

---

## Document index

| File | Purpose |
|------|---------|
| [01-accuracy-analysis.md](01-accuracy-analysis.md) | Error budget for >99.9% accuracy, concrete defect inventory in current code, Pareto ranking, and phased roadmap |
| [02-spec-cif-mca-cfa.md](02-spec-cif-mca-cfa.md) | Exhaustive field-by-field spec for RSPS5046 (`.DAT`, `.MCA`, `.CFA`, `.MSN`, `.FLF`/`.ALF`/`.TSI`, `.ZTR`, `.REJ`, `.SET`; records `HD`, `TI`, `TA`, `TD`, `AA`, `BS`, `BX`, `LO`, `CR`, `LI`, `LT`, `ZZ`, `TN`, `LN`) |
| [03-spec-darwin-push-port.md](03-spec-darwin-push-port.md) | Exhaustive field-by-field spec for Push Port Issue 27 / Schema `v19` (all `DataResponse` children, control elements, attributes, enums, and RDM Kafka JSON envelope) |
| [04-spec-ldbws-api.md](04-spec-ldbws-api.md) | Field-by-field spec for OpenLDBWS `GetArrDepBoardWithDetails` and `GetServiceDetails` (`20220120`), plus canonical mapping table across CIF, Push Port, SQLite, and `/board` / `/service` |
| [05-transform-and-dispositions.md](05-transform-and-dispositions.md) | Release 0.7.8 closed transform spec: abstract `Store`, decoded `Update` unions, disposition alphabet, start-state predicates, next-state and frame rules, stable rule IDs, and mandatory `kani` / `proptest` contract targets |
| [06-accuracy-detector.md](06-accuracy-detector.md) | Design for the live accuracy detector comparing `/board` and `/service` against OpenLDBWS `GetArrDepBoardWithDetails` / `GetServiceDetails` |
| [07-investigation-tooling.md](07-investigation-tooling.md) | Design for the side-by-side journey investigation web UI pulling MCA, CFA, Darwin Kafka, SQLite, and live LDBWS into one normalized view |
| [08-daily-store-audit.md](08-daily-store-audit.md) | Design for the daily train-by-train data-store invariant audit and weekly MCA drift admin page |
| [09-external-update-challenges.md](09-external-update-challenges.md) | Known external/community update challenges (RDM Kafka ordering, CIF/STP quirks, Push Port vs LDBWS) with source links |
| [10-impl-notes.md](10-impl-notes.md) | Resolved pre-rewrite gaps, ambiguities, and decision log |
| [11-target-schema.md](11-target-schema.md) | Fresh target SQLite DDL (`date_runs_from`, `live_stops`, `run_overrides`, `live_associations`, `dead_letter`, `feed_receipt`), `Store` record shapes, disk sizing, and persist-check projection |
| [12-epic-breakdown.md](12-epic-breakdown.md) | Confluence-ready epic and high-level story breakdown for delivering Release 0.7.8 |
| [13-server-architecture.md](13-server-architecture.md) | Draft KDD: server & single-consumer-group feed ingress architecture (`feed-recorder` local spool + S3 archive → `server-rs`) |

---

## Authoritative sources

| Source | Location | Role |
|--------|----------|------|
| RSPS5046 P-04-02 (*Timetable Information Data Feed Interface Spec*, 03-Jun-2025) | [`server/poc/timetable/RSPS5046 P-04-02 Timetable Information Data Feed Interface Specification.pdf`](../../server/poc/timetable/RSPS5046%20P-04-02%20Timetable%20Information%20Data%20Feed%20Interface%20Specification.pdf) | CIF/MCA/CFA fixed-width formats, STP precedence, sequence rules |
| P75301004 (*Push Port Data Interface Specification*, Issue 27) | [`apps/local-timetable/docs/darwin-push-port/P75301004 Push Port Data Interface Specification Issue 27.pdf`](../../apps/local-timetable/docs/darwin-push-port/P75301004%20Push%20Port%20Data%20Interface%20Specification%20Issue%2027.pdf) | Push Port §3.3 message semantics |
| RSPS5053 P-01-01 (*Darwin PubSub via RDM*) | [`apps/local-timetable/docs/darwin-push-port/RSPS5053 P-01-01 Darwin PubSub via RDM.pdf`](../../apps/local-timetable/docs/darwin-push-port/RSPS5053%20P-01-01%20Darwin%20PubSub%20via%20RDM.pdf) | Kafka transport, credentials, topics, SSL |
| Darwin Push Port XSDs (`v19`, `Forecasts v4`, `Schedules v5`/`v2`, `Formations v1–3`, `CommonTypes v1–5`, etc.) | [`apps/local-timetable/docs/darwin-push-port/`](../../apps/local-timetable/docs/darwin-push-port/) | Machine-readable element/attribute/enum ground truth |
| App data sources doc | [`docs/data-sources.md`](../data-sources.md) | OpenLDBWS endpoints, RDM keys, `stations.xml`, fallback feeds |
| Timetable plan / live data model | [`server/poc/timetable/DATA-MODEL.md`](../../server/poc/timetable/DATA-MODEL.md) | Plan vs Live layering |
| Board contract (KDD-008) | [`docs/kdd/008-board-contract.md`](../kdd/008-board-contract.md) | Wire contract for `GET /board` and `GET /service`, run-date rules |
| MCA field tally (RJTTF012) | [`apps/local-timetable/docs/mca-RJTTF012-field-analysis.md`](../../apps/local-timetable/docs/mca-RJTTF012-field-analysis.md) | Observed distinct values from a real full MCA extract |
| Confluence Release 0.7.8 | [Release 0.7.8 - Data accuracy](https://mazer92.atlassian.net/wiki/spaces/URT/pages/7176193/Release+0.7.8+-+Data+accuracy) | Product intent, scope, and LemmaScript contract workflow |

---

## Glossary

Shared terms from Release 0.7.8, KDD-002, and KDD-008:

| Term | Meaning |
|------|---------|
| **Store** | Abstract schedule state an update may change: CIF schedules and calling points, associations, resolved `service_day`, live values keyed by run date, cancel, deactivation, and feed cursor (CFA sequence or Kafka offset). |
| **Update** | One decoded CIF transaction (`MCA`/`CFA`) or Push Port item (`uR`/`sR` child), after parsing. |
| `apply(store, update)` | Pure transform from `(store, update)` to the next `store`, or a `refuse`. |
| **Frame** | The subset of `Store` fields an update **must** leave unchanged. |
| **Start-state class** | Predicate on `Store` (identity absent/present, STP `P`/`N`/`O`/`C`, bind hit/miss, same vs other run date) used to partition cases cleanly. |
| **Disposition** | `apply` (mutates specified fields), `ignore` (schedule fields unchanged, cursor advances), or `refuse` (entire store unchanged, cursor does not advance). |
| **Kernel** | Pure Rust (`no_std + alloc`) `apply` function generic over a `Store` trait; checked by mandatory `kani` harnesses and `proptest`. |
| **Adapter** | Feed decoder (CIF line / Push Port JSON), `rid` bind lookup, dead-letter writer, audit sink, and SQLite persist wrapper outside the proof. |
| **CIF identity** | `(train_uid, date_runs_from, stp_indicator)` per RSPS5046 §5.3.3.3. |
| **Run date** | The `YYMMDD` date a service run starts (KDD-008 Data rule 3). Live values belong to one run date. |
| **Service day** | Operational day window starting at `BOARD_CUTOVER` (default `04:00` London local time) and running 24 hours. |
| **SLI / Error budget** | Service-level indicator measuring agreement with OpenLDBWS; `>99.9%` accuracy allows at most **1 discrepant observation per 1,000**. |

---

## Confluence 0.7.8 traceability

| Requirement | Covered in |
|-------------|------------|
| Analysis of what >99.9% accuracy requires | [01-accuracy-analysis.md](01-accuracy-analysis.md) |
| Closed CIF (RSPS5046) field spec & dispositions | [02-spec-cif-mca-cfa.md](02-spec-cif-mca-cfa.md) |
| Closed Push Port Issue 27 §3.3 / v19 field spec & dispositions | [03-spec-darwin-push-port.md](03-spec-darwin-push-port.md) |
| OpenLDBWS field spec & cross-source mapping | [04-spec-ldbws-api.md](04-spec-ldbws-api.md) |
| Pure `apply(store, update)` spec + frames + `kani` / `proptest` targets | [05-transform-and-dispositions.md](05-transform-and-dispositions.md) |
| Live accuracy detector vs LDBWS ArrDep / ServiceDetails | [06-accuracy-detector.md](06-accuracy-detector.md) |
| Side-by-side journey investigation web UI (MCA/CFA/Darwin/LDBWS) | [07-investigation-tooling.md](07-investigation-tooling.md) |
| Daily train-by-train data-store audit & weekly drift admin page | [08-daily-store-audit.md](08-daily-store-audit.md) |
| Pre-rewrite gap review & decision log | [10-impl-notes.md](10-impl-notes.md) |
| Fresh target SQLite schema & `Store` projection | [11-target-schema.md](11-target-schema.md) |
| Release 0.7.8 epic & story breakdown | [12-epic-breakdown.md](12-epic-breakdown.md) |
| Server & single-`KAFKA_GROUP_ID` ingress architecture (draft KDD) | [13-server-architecture.md](13-server-architecture.md) |
