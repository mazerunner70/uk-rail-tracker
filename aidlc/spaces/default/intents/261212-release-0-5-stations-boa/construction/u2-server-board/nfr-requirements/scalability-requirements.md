# Scalability requirements: U2 `u2-server-board`

The service is one Node process with a local SQLite file, used by one person and a few devices. The requirement is that the board's cost grows with the size of the station's day, never with the size of the timetable or the number of services.

## Load projection

| Item | Projection | Source |
|---|---|---|
| Devices | 1 to 5 | personal use; NFR3 of the product |
| Foreground refresh | one board every 15 seconds per device (give or take 3) | FR3.1 |
| Requests per refresh | 1 board, plus up to 5 more when the `Toward ★` filter is on (one per favourite, at most 5) | FR2.4, FR5.3 |
| Worst case | 5 devices, each 6 requests per 15 seconds, about 2 requests a second | derived |
| Timetable | 14,523 schedules, 213 stations; the loaded file may grow but stays the West Midlands Railway slice in this release | Data rules |

## Requirements

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR1.9 | The sustained worst case above is carried by one process without queueing. | At the busiest station the server's own time per request (NFR1.1, 150 ms) gives at most 0.3 of one core at 2 requests a second; a typical station at most 0.06. | Arithmetic from the NFR1.1 benchmark, recorded in Build and Test. | BR4.13 | NFR1 |
| NFR10.4 | Cost depends on the calls at the station, not on the timetable size. | Doubling the number of schedules that do not call at the station does not change the time of a request beyond measurement noise (at most 20 percent). | Benchmark with a timetable twice the size and the same station. | BR4.13 | NFR10 |
| NFR10.5 | Memory per request is bounded by the station's day. | The candidate result held in memory is the stops of the schedules that call at the station on three run dates (about 12,000 stops at the busiest station) and is released at the end of the request. | Review; a test that holds no reference after the answer. | BR4.13 | NFR10 |
| NFR10.6 | A synchronous read does not hold the writer for long. | The reader uses its own read-only connection and the writer runs in a worker; the busy timeout stays at 5 seconds; a board request reads its statements inside one short read transaction (a single snapshot), so a recorded update arriving mid-request is seen by none of them. | Existing concurrency tests continue to pass; one test with a writer active during a board request. | BR2.9 | NFR3 |

## Scaling strategy

None is built. The triggers that would call for one are recorded so a later release does not guess:

| Trigger | Response |
|---|---|
| NFR1.1 missed on the busiest station | the memo of NFR1.5 |
| More than about 10 devices, or more than one operator's timetable | a pool of reader workers, or a larger instance; a separate design |
| The whole national timetable is loaded | the candidate query needs an index on station code and run date; reviewed then (the current schema already indexes calling points by schedule) |

## Data growth

The run-date columns add one short text value per calling point and per recorded update. At 14,523 schedules of about 20 stops that is at most 300,000 values of six characters, which is about 2 MB; a new load starts them empty (BR5.8). Recorded updates grow as today; the added column does not change their growth.
