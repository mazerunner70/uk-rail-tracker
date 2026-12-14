# Monitoring design: U2 `u2-server-board`

The project has no metrics, alerting or tracing stack, and this Unit adds none (NFR8). Monitoring here means the existing `console` logs on the server host, the HTTP status codes, and an evidence record produced by the benchmark. This document says what is watched, by whom and how, so that a later stack can be pointed at it.

## Glossary

| Term | Meaning |
|---|---|
| 503 reason | The `reason` in the shared 503 body: `missing`, `deleted`, `locked` or `older-schema`. |
| `ceilingCut` | A board answer field that is true when the 200-row ceiling cut the list. |
| Benchmark table | The Markdown table printed by the benchmark helper (NFR8.5). |

## Metrics & KPIs

| Metric | Source | Threshold | Why it matters |
|---|---|---|---|
| Board request time, busiest station (613 calls), median and 95th percentile | Benchmark helper, run in Build and Test and before release | 60 ms and 150 ms (NFR1.1) | The one performance promise of this Unit. |
| Board request time, typical station, 95th percentile | Benchmark helper | 30 ms (NFR1.2) | Most requests are small. |
| Statements per request | Benchmark helper (counts calls) | at most 4 (NFR1.3) | Guards the query shape. |
| Count of 503 by reason | Not measured today: the handlers log nothing and the server has no access log. A client or gateway log, or a manual request, can read the body. Indicator for later. | none set | Shows a missing, locked or old file. |
| Count of answers with `ceilingCut` true | Not measured today (response body only). Indicator for later. | none set | Shows whether 200 rows is too low in practice. |
| Count of 400 by `error` code | Not measured today (response body only). Indicator for later. | none set | Shows client mistakes (a bad `crs`, `after` or `before`). |

## Alerts

| Alert | Condition | Severity | Routes to |
|---|---|---|---|
| None configured | The project has no alerting; the owner checks the board in the app or runs `scripts/show-server-logs.sh`. | n/a | the owner |
| Start-up warning | Log line `BOARD_CUTOVER is invalid (<value>); using 0400` | advisory | whoever deploys, by reading the log |

## SLIs / SLOs

| SLI | SLO target | Measurement window |
|---|---|---|
| Board answer time, busiest station | median 60 ms, 95th percentile 150 ms | one benchmark run on the reference timetable, before release |
| Board answer time, typical station | 95th percentile 30 ms | the same run |
| A board request that reaches the reader returns 200, 400 or 503 and never an unhandled 500 | 0 unhandled 500 in the fixture and hostile-input tests | every CI run |

These are release checks, not live objectives: nothing measures them in production.

## Logs & Tracing

| Item | Design |
|---|---|
| Log aggregation | None. Container stdout stays as today (`docker logs`, `scripts/show-server-logs.sh`). |
| New log lines | Exactly one: the invalid `BOARD_CUTOVER` warning. The board and `/service` handlers log nothing, including on error (NFR8.2). |
| Tracing | None. One process, no outbound call (observability design). |
| Dashboards | None. The benchmark table in the Build and Test report is the record. |
