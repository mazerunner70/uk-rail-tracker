# Performance design: U2 `u2-server-board`

How the board meets the targets in `../nfr-requirements/performance-requirements.md`. There is no cache tier: the cost is kept low by the shape of the queries and by doing the rules in memory over one bounded result. Rule IDs are from `../functional-design/rules.md`.

## Request pipeline and its statements

```
validate (no database)  ->  open read-only  ->  generation lookup  ->  station check
  -> S1 day records  -> S2 stops of those schedules  -> pure pipeline (filter, key, window, order, limit, counts)
  -> S3 live columns of returned rows  -> S4 recorded updates of returned rows  -> rows -> answer
```

| Statement | Reads | Bound to | Uses |
|---|---|---|---|
| G | the three `feed_meta` keys that make the generation | nothing | primary key |
| S1 | day records for the three run dates whose schedule has a public-time call at the station (and the cancelled ones with a schedule), with train identity, origin and destination | station code, three run dates | the existing index on station code, then the index on the day record's schedule |
| S2 | every stop of the schedules found by S1, in stop order: station code, scheduled public times; for stops at the requested station only, also the forecast times, platform and live run date | the schedule list of S1 (a join on S1's result, not a placeholder list) | the existing index on a calling point's schedule |
| S3 | all live columns of the stops of the schedules of the rows returned | at most 200 schedule ids (placeholders built from the count) | the same index |
| S4 | the recorded updates of those schedules: type, run date, event tags (board), and also id and applied time (`/service`) | at most 200 schedule ids | a new index on the update's schedule and run date (below) |

S2 is the biggest read. At the busiest station it is about 12,000 stop rows; the narrow projection (no live columns for other stations' stops, no platform text) keeps it at a few hundred kilobytes of row data. S3 and S4 are small because they follow the limit.

## Pure pipeline

One pass builds, per candidate run, the `PublicCallView` (BR1.5, BR1.7) and the physical times (BR3.5). A second pass over the calls at the station applies, in order, the day membership (BR3.6), the strict mode (BR4.6), the calling-order filter (BR4.7), the date-checked key and delay (BR4.2, BR5.4). The paging counts (BR4.11) are taken in one scan of the filtered, keyed list; the list is sorted once (BR4.9) and sliced. Cost is O(S log S) in S, the calls of one station in three run dates; the calling-order filter and `nextCalls` are linear in the stops of one run.

## Design points

| ID | Solution |
|---|---|
| NFR1.1 | The statement set above replaces about 1,230 statements (613 call-point reads, 613 more for cancelled rows' tags and the full event-tag read) with four. The benchmark in Build and Test builds a synthetic database to the sizes in the requirements, with the run-date columns present, and records median and 95th percentile over 30 warm requests. |
| NFR1.2 | The same pipeline; S1 and S2 are proportional to the station's calls, so a station with 100 calls reads about 2,000 stop rows. |
| NFR1.3 | A statement counter wraps the prepared-statement factory in the test; the assertion is at most four statements plus G for any fixture size. The table-column check of `table_info` runs once per request, not per service (today it runs per service). |
| NFR1.4 | `KnownStationRegistry` keeps `{ sqlitePath, generation, codes }` in module memory. A request reads G; equal generation reuses the set, a different generation reads the distinct station codes with a public-time call once and replaces the entry. The registry is derived data: losing it costs one query. |
| NFR1.5 | Not built. If the benchmark misses, a memo of S1+S2's result is added in front of S1, keyed by `(sqlitePath, station, generation, revision)` where `revision` is the highest recorded update id (`MAX(id)` of the recorded updates, a cheap lookup already used by the network answer). A new update or a new load changes the key, so the memo cannot serve a stale forecast. At most 32 entries, least recently used out. |
| NFR1.6 | `BOARD_CUTOVER` is parsed in `main` and passed down as a value; the geo file is loaded once as today. No request path reads the environment or the file system for settings. |
| NFR1.7 | The legacy path uses S1 with one run date and S2 as above, then the existing row shape. It does fewer statements than today, so it cannot be slower at any station that has more than one service. The baseline run on the old code before the change is stored with the benchmark. |
| NFR1.8 | `/service` reads the updates of its own schedule (S4 form) instead of every event tag in the database, using the new index. |
| NFR10.1 | The limit slices the sorted list before S3 and S4, so the work after the slice is proportional to the limit. |
| NFR10.2 | `appliedLimit` is `min(limit or 200, 200)`; one constant, used by the slice and the answer. |
| NFR10.3 | S1 binds one station and three run dates; S3 and S4 take only the returned schedules. |

## New index

`applied_updates` has no index on its schedule today, so each `/service` and each S4 would scan the table, and the table grows all day. The design adds one index on `(service_guid, update_run_date)`. The daily-load schema creates it; the overlay writer's ensure step creates it on an older file (`IF NOT EXISTS`). The reader never creates it, so an old file not yet touched by the writer is read by scan, correctly but more slowly; the writer touches every file in its first message after this release.

## Benchmark method (feeds NFR1.1, NFR1.2, NFR1.7, NFR1.9, NFR10.4)

A builder script writes a synthetic database: 14,523 schedules over 213 stations, one station with 613 calls on the service day, about 20 stops a schedule, three run dates, forecasts on 30 percent of calls. The script runs 5 warm-up requests, then 30 timed requests for each of: the busiest station with no limit, with `limit=10`, a typical station, and legacy mode; it also runs the old code for legacy mode. It prints the table into the Build and Test report. The script is a test helper, not a service.
