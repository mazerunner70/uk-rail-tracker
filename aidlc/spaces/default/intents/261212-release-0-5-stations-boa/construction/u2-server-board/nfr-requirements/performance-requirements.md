# Performance requirements: U2 `u2-server-board`

Scope: the server share of the tap-to-board time (NFR1) and the efficiency rule (NFR10) for `/board` (C1, C2) and `/service` (C3). The device timing record (median 1 second warm) is U4 and U6; it is not measured here. Rule IDs are from `../functional-design/rules.md`.

## Basis

| Fact | Value | Source |
|---|---|---|
| Timetable loaded 15 Nov | 14,523 schedules, 213 stations, West Midlands Railway only | KDD-008 Data rules |
| Busiest station, one Monday | Birmingham New Street, 613 public calls | KDD-008 Data rule 4 |
| Stops of those 613 calls' schedules | about 12,000 | estimate: 20 stops a schedule |
| Today's `/board` query count at that station | 613 plus 613 (one call-point read per service) and a full read of all event tags | `trainViews.ts` today |
| Server | one Node process, synchronous SQLite reads, one request at a time | existing |

## Requirements

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR1.1 | A service-day `/board` request for the busiest station (613 calls, no `limit`, so 200 rows) answers fast enough to leave the device most of its 1 second. | Server time, warm, on the development machine: median at most 60 ms, 95th percentile at most 150 ms, over at least 30 requests. | Benchmark test against a synthetic database built to the Basis sizes; numbers recorded in the Build and Test report. A miss triggers NFR1.5. | BR4.13 | NFR1 |
| NFR1.2 | A service-day request for a typical station (100 calls or fewer) is much cheaper. | 95th percentile at most 30 ms, warm. | The same benchmark with a small station. | BR4.13 | NFR1 |
| NFR1.3 | The number of database queries for one `/board` request is fixed, not proportional to the rows or services. | At most 4 statements after the station check (BR4.13: the day records, the stops, the live columns of the returned rows, the recorded updates of the returned rows), plus one generation lookup; a test counts the statements run. | Query-count test with the busiest-station fixture. | BR4.13 | NFR10 |
| NFR1.4 | The known-station set is read once per timetable load, not per request. | A second request in the same generation runs no station-set query; a changed generation runs it once. | Test with two generations. | BR2.8, BR4.13 | NFR10 |
| NFR1.5 | If NFR1.1 is missed, a memo of the candidate query result may be added, keyed by station, generation and the overlay revision (the highest recorded update id). | The memo is invalidated by any new recorded update and by a new load. Not built unless the benchmark misses. | Decision recorded in Build and Test. | BR4.13 | NFR1 |
| NFR1.6 | The cutover, geo file and other settings are read at start-up, not per request. | No file or environment read in the request path. | Code review and a test that changes the environment after start-up. | BR3.1 | NFR1 |
| NFR1.7 | The legacy `/board` is no slower than today for the same request. | Median and 95th percentile no more than today's on the same database. | Same benchmark run on the old code (baseline) and the new. | BR6.1 | NFR4 |
| NFR1.8 | `/service` is no slower than today. | The read of all event tags in the database is replaced by a read of that service's updates only. | Benchmark. | BR7.2 | NFR10 |

## Payload

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR10.1 | A windowed request is much smaller than the whole day. | With `limit=10` against a 300-call fixture the body is at most one fifth of the body of the same request with no limit. | Test (AC5.2.2). | BR4.10 | NFR10 |
| NFR10.2 | The row ceiling bounds any service-day answer. | At most 200 rows whatever the request. | Test (case row-ceiling-cut). | BR4.10 | NFR10 |
| NFR10.3 | The server never reads or builds the whole day for the answer when only a window is wanted beyond what BR4.13 needs. | The candidate query is limited to the station and three run dates; query 2 and 3 only for returned rows. | Query test. | BR4.13 | NFR10 |

## Out of scope

Throughput under load is in `scalability-requirements.md`. Device timing and first-paint are U4 and U6.
