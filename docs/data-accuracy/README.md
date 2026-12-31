# Data Accuracy — Release 0.7.8 Specification Pack

This directory is the peer to [`../kdd/`](../kdd/) holding the **closed data-accuracy specifications**, gap analysis, and verification-tooling designs for making `uk-rail-tracker`'s timetable and live-running data model **> 99.9% accurate** against authoritative National Rail feeds.

It implements the planning and human-spec step of Confluence [Release 0.7.8 - Data accuracy](https://mazer92.atlassian.net/wiki/spaces/URT/pages/7176193/Release+0.7.8+-+Data+accuracy):

1. **Human spec** (this folder) — closed alphabets, field-by-field catalogues, start-state classes, next states, frames, and tool designs.
2. **Recast ingest in Rust** — pure `apply(store, update)` kernel (`enum`/`match` + newtypes) sized for all-TOC scale on `t4g.micro` (1 GB RAM, 30 GB gp3).
3. **Contracts & property tests** — encode next-state and frame invariants from [`05-transform-and-dispositions.md`](05-transform-and-dispositions.md) as Rust type invariants + `proptest` (optional `kani`).
4. **Persist check** — SQLite projection equals the kernel's next store after every micro-batched write.
5. **Continuous verification** — daily store audit, live accuracy detector vs OpenLDBWS, and `investigate-journey` CLI.

---

## Document index

| File | Purpose |
|------|---------|
| [01-accuracy-analysis.md](01-accuracy-analysis.md) | Error budget for >99.9% accuracy, concrete defect inventory in current code, Pareto ranking, and phased roadmap |
| [02-spec-cif-mca-cfa.md](02-spec-cif-mca-cfa.md) | Exhaustive field-by-field spec for RSPS5046 (`.DAT`, `.MCA`, `.CFA`, `.MSN`, `.FLF`/`.ALF`/`.TSI`, `.ZTR`, `.REJ`, `.SET`; records `HD`, `TI`, `TA`, `TD`, `AA`, `BS`, `BX`, `LO`, `CR`, `LI`, `LT`, `ZZ`, `TN`, `LN`) |
| [03-spec-darwin-push-port.md](03-spec-darwin-push-port.md) | Exhaustive field-by-field spec for Push Port Issue 27 / Schema `v19` (all `DataResponse` children, control elements, attributes, enums, and RDM Kafka JSON envelope) |
| [04-spec-ldbws-api.md](04-spec-ldbws-api.md) | Field-by-field spec for OpenLDBWS `GetArrDepBoardWithDetails` and `GetServiceDetails` (`20220120`), plus canonical mapping table across CIF, Push Port, SQLite, and `/board` / `/service` |
| [05-transform-and-dispositions.md](05-transform-and-dispositions.md) | Release 0.7.8 closed transform spec: abstract `Store`, decoded `Update` unions, disposition alphabet, start-state predicates, next-state and frame rules, and LemmaScript contract targets |
| [06-accuracy-detector.md](06-accuracy-detector.md) | Design for the live accuracy detector comparing `/board` and `/service` against OpenLDBWS `GetArrDepBoardWithDetails` / `GetServiceDetails` |
| [07-investigation-tooling.md](07-investigation-tooling.md) | Design for the side-by-side journey forensics CLI pulling MCA, CFA, Darwin Kafka, SQLite, and live LDBWS into one normalized view |
| [08-daily-store-audit.md](08-daily-store-audit.md) | Design for the daily train-by-train data-store invariant audit across all tables and layers |
| [09-external-update-challenges.md](09-external-update-challenges.md) | Known external/community update challenges (RDM Kafka ordering, CIF/STP quirks, Push Port vs LDBWS) with source links |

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
| **Kernel** | Pure TypeScript `apply` function that is the spec in code (checked by LemmaScript in Phase 2). |
| **Adapter** | Feed decoder (CIF line / Push Port JSON), `rid` bind lookup, and SQLite persist wrapper outside the proof. |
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
| Pure `apply(store, update)` spec + frames + LemmaScript target | [05-transform-and-dispositions.md](05-transform-and-dispositions.md) |
| Live accuracy detector vs LDBWS ArrDep / ServiceDetails | [06-accuracy-detector.md](06-accuracy-detector.md) |
| Side-by-side journey investigation CLI (MCA/CFA/Darwin/LDBWS) | [07-investigation-tooling.md](07-investigation-tooling.md) |
| Daily train-by-train data-store audit | [08-daily-store-audit.md](08-daily-store-audit.md) |
