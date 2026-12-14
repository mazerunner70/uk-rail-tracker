# Security design: U2 `u2-server-board`

Defence in depth for a small read-only service: validate first, bind everything, open read-only, say little on error. There is no authentication, authorization or encryption design here because the gateway owns them and this Unit adds no role, token or stored secret. Rule IDs are from `../functional-design/rules.md`.

## Layers

| Layer | Design |
|---|---|
| 1 Parse and validate | One pure function per parameter (`crs`, `toCrs`, `mode`, `after`, `before`, `limit`, `guid`, `runDate`) returns either a typed value or a failure with a fixed message. The route calls them all before it opens the database (BR2.7). |
| 2 Open | The reader opens the file read-only with `fileMustExist`; it never creates, alters or locks it beyond the shared read lock (BR2.9). |
| 3 Query | Every statement is a prepared statement with bound values. A list of schedule ids is expressed as a run of placeholders built from the length of the list, never from its content. |
| 4 Answer | Errors pass through one function that builds `{error}` or `{reason}` from a fixed vocabulary. |
| 5 Write side | The overlay writer reads `ssd` and `rid` through one pure parser (BR5.1) that returns a date or nothing. |

## Design points

| ID | Solution |
|---|---|
| NFR7.1 | One module, `board/statements`, holds every SQL string as a constant; none is assembled from request values. The only dynamic part is a placeholder run (`?,?,?`) whose length comes from a count. A test greps the module for template literals with `${` outside the placeholder helper. |
| NFR7.2 | `parseCrs`, `parseRunDate` and friends are the pure validators of BR2.2, BR2.3 and BR7.1; their patterns are the contract's (`^[A-Z]{3}$`, `^[0-9]{6}$`). |
| NFR7.3 | `clampLimit` and the 200 constant; S1 and S2 are bound to one station and three dates. The largest accepted limit (nine digits) is covered by a test that asserts 200 rows at most. |
| NFR7.4 | Route table lists method per route; a test iterates it and fails on any non-GET. `openTimetableReader` already opens `readonly: true`; the hash test reads the file before and after a request set that includes every error path. |
| NFR7.5 | `toErrorBody(kind)` maps a closed set of failure kinds to fixed sentences; the 500 handler returns the existing fixed body and logs nothing from the request. |
| NFR7.6 | The new stored values are dates. No parameter is logged (NFR8.2). |
| NFR7.7 | No dependency added; `package.json` is diffed in Build and Test. |
| NFR7.8 | `runDateOf(item)` accepts `ssd` only when it is `YYYY-MM-DD` or `YYYYMMDD` and the month and day are in range, and `rid` only when its first eight digits form such a date; otherwise no run date. Test inputs: letters, a short string, month 13, an empty string. |

## Hostile-input test list

`crs`: `' OR 1=1 --`, `SOL;DROP`, lower case, four letters, empty, 10 kB of text. `toCrs`: the same plus equal to `crs`. `mode`: `departures'`, empty. `after`, `before`: `2460`, `24:00`, `abc`, empty. `limit`: `0`, `-1`, `1.5`, `+5`, `007`, ten digits, `1e3`. `guid`: a quote, a very long string. `runDate`: `26121`, `2612145`, `abcdef`. Each gives a 400 (or 404 for an unknown `guid`) with a body of only `error`, and the file hash is unchanged.
