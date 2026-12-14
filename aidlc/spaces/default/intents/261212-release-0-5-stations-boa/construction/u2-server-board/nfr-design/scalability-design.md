# Scalability design: U2 `u2-server-board`

The server is vertically scaled by design: one process, one file, a few devices. The design makes sure that nothing in this Unit forces a change of that, and records what to do if it ever must. Rule IDs are from `../functional-design/rules.md`.

## Shape

- **Stateless request handling.** No request depends on another. The only memory kept between requests is derived and disposable: the geo codes, the cutover and the timetable-station set of the current generation (NFR1.4), and the optional memo of NFR1.5 if it is ever built.
- **Bounded work per request.** S1 and S2 are bound to one station and three dates; S3 and S4 to at most 200 schedules; the answer to 200 rows (BR4.10).
- **No shared mutable state in the reader.** Each request opens and closes its own read-only connection, so concurrent requests cannot interfere, and the live-update writer in its worker thread is isolated by the database's write-ahead log.

## Design points

| ID | Solution |
|---|---|
| NFR1.9 | Capacity is the NFR1.1 time times the request rate. The design keeps the per-request time bounded by the station's calls (NFR10.4) so the arithmetic in the requirements holds. A request that waits for the single thread is a request behind another; with at most about 2 requests a second at 150 ms the queue is empty almost always. |
| NFR10.4 | S1 starts from the station index, so the schedules that do not call at the station are never touched. The benchmark runs the same station on a database with twice the schedules and compares. |
| NFR10.5 | The candidate result is a local variable of the request; nothing stores it. The memo of NFR1.5, if added, stores only the pure pipeline's input for one station and is capped at 32 entries. |
| NFR10.6 | The reader keeps the existing `busy_timeout` of 5 seconds; the writer commits one message per transaction; the reader's four statements are short and run in one open connection, so a write between S1 and S2 can occur. To keep the answer consistent the reader wraps S1 to S4 in one read transaction (`BEGIN` on the read-only connection takes a snapshot in write-ahead mode), so a recorded update arriving mid-request is seen by none of the four statements. |

## Thresholds and responses

| Threshold | Response | Built now |
|---|---|---|
| NFR1.1 missed at the busiest station | the memo of NFR1.5 | no |
| Sustained more than 10 requests a second | a pool of reader worker threads; the pipeline is pure and moves unchanged | no |
| A second operator's timetable in the same file | add the operator to the station index and the candidate key; separate design | no |

## Data growth

Two short text columns (NFR4.2); a new index on recorded updates. The index adds about one entry per recorded update; recorded updates are removed by the daily load as today.
