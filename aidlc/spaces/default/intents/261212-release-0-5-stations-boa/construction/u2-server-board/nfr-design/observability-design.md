# Observability design: U2 `u2-server-board`

Deliberately small. The server has no metrics, tracing or alerting stack and this release adds none (NFR8). The design is the single warning, the unchanged error lines, and an evidence record. Rule IDs are from `../functional-design/rules.md`.

## Design points

| ID | Solution |
|---|---|
| NFR8.1 | `parseCutover(raw, warn)` takes the logger as a value (`(message) => void`). `main` passes `console.warn`. One call to `warn` in the fallback branch only, with the text `BOARD_CUTOVER is invalid (<value>); using 0400`. Unset calls it zero times. A test passes a recording function and asserts the count. |
| NFR8.2 | The board and service handlers take no logger. A test replaces `console.log`, `console.warn` and `console.error` with recorders, sends the fixture requests (including errors) and asserts none was called. |
| NFR8.3 | `kafkaConsumer.ts`, `kafkaWorker.ts` and `start.ts` are touched only where the run-date value is added to a write; their log lines keep their text. The diff review in Build and Test checks this. |
| NFR8.4 | The 503 body is the signal. The reason list is the shared one, so the apps and any later dashboard can count them. |
| NFR8.5 | The benchmark script prints a Markdown table (statement, station, median, 95th percentile, statements run, date, database size); the Build and Test report includes it as the record for NFR1. |

## Correlation and tracing

Not applicable: one process, no outbound calls.

## SLIs for later

If a monitoring stack is ever added, the useful indicators already exist as data: 503 count by reason, answers with `ceilingCut` true, and the request time per mode. Nothing is emitted for them now.
