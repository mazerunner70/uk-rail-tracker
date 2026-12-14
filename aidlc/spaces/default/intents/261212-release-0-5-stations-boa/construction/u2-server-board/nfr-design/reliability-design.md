# Reliability design: U2 `u2-server-board`

The reliability pattern is the existing one: open per request, fail with a typed reason, never throw past the route. This Unit adds a consistent snapshot, a safe schema step and a tolerant reader. There is no retry, circuit breaker or failover because there is no remote call. Rule IDs are from `../functional-design/rules.md`.

## Request lifecycle

```
route -> validate (400) -> open (503 reason) -> BEGIN read snapshot -> S1..S4 -> COMMIT -> answer
           any throw after open: close handle in finally -> 500 {error}
```

## Design points

| ID | Solution |
|---|---|
| NFR3.1 | The route keeps the existing mapping `OpenReaderResult` to `{reason}`, for `/board` in both modes and for `/service`. Reasons come from the one list the fixture holds; a unit test asserts the code's list equals `reasons.json`. |
| NFR3.2 | Validation functions run before `openTimetableReader` (BR2.7). The test sets `simulate: locked` and sends a bad `mode`. |
| NFR3.3 | `parseCutover(raw, warn)` is pure apart from the injected `warn`; it returns `0400` for unset (no warning), and for an invalid or empty value (one warning). `main` calls it once. The server starts in every case. |
| NFR3.4 | The registry compares generations as strings (`load_day`, `hd_sequence`, `loaded_at`). A new load replaces the file; the next request opens the new file and sees a new generation. A request that opened the old file finishes against the old inode, and one read transaction (NFR10.6) means it never sees half of each. |
| NFR3.5 | `detectColumns(db)` runs `table_info` once per request and returns which optional columns exist. Missing run-date columns make `runDateOf` return nothing for every stored call, so BR5.4 shows scheduled values; the `older-schema` test (`REQUIRED_COLUMNS`) is not extended. |
| NFR3.6 | `applyKafkaMessage` stays one transaction per message. `runDateOf` returns nothing instead of throwing. |
| NFR3.7 | `ensureRunDateColumns(db)` checks `table_info` before each `ALTER TABLE ... ADD COLUMN` (the pattern of `ensureCallingPointLiveFields`), and creates the index with `IF NOT EXISTS`. Two writers cannot both pass the check because the add runs inside the open of a single worker; a "duplicate column" error is caught and treated as done. |
| NFR3.8 | Every handler body is `try { ... } finally { db.close() }`, as today; the route's catch-all returns the fixed 500 body. A test forces a failing statement and checks the handle is closed. |
| NFR10.6 | See `scalability-design.md`: one read transaction around S1 to S4. |
| NFR5.2 | `readonly: true` and `fileMustExist: true` (existing); no `PRAGMA` that writes; the hash test (NFR7.4). A read transaction on a read-only connection writes nothing. |
| NFR5.3 | A test reads the source files under `server/src` and fails on the text `schedule_poc`. |
| NFR5.4 | Only `sqliteSchema.ts` (new-load schema, ensure step), `sqliteReplacer.ts` and `overlayWriter.ts` write; a test lists the files that contain `INSERT`, `UPDATE` or `ALTER` and compares with that list. |
| NFR4.4 | The characterisation test freezes the old `buildBoardAnswer` output for a fixed database in a fixture file before the change and compares after it, with the three named differences listed in the test. |
| NFR4.5 | The case `service-no-run-date` and a characterisation test of the unchanged callers. |
| NFR4.6 | The web suite runs in U3; U2 provides the goldens and does not change the web code. |

## Graceful degradation matrix

| Failure | What the board does | Why it is safe |
|---|---|---|
| Live feed down | Schedule only, delay 0, "on time" | BR5.4 shows scheduled values when no live value exists; the apps already treat this as normal |
| Live values for another date | Schedule only | BR5.4 |
| Run-date columns absent | Schedule only | BR5.7 |
| Timetable unreadable | 503 with a reason | the apps keep the last good board (NFR3 of the product) |
| Cutover setting wrong | 0400 and one warning | the apps read the cutover from the answer |

## Backup and recovery

None added. The timetable file is derived from the daily load; live values are an overlay that a new load clears. Recovery is a reload.
