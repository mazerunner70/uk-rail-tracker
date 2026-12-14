# Security requirements: U2 `u2-server-board`

The server stays behind the existing gateway (NFR7). This Unit adds query parameters and one stored column pair; it adds no authentication, no secret and no route that changes anything. Rule IDs are from `../functional-design/rules.md`.

## Threats considered

| Threat | Relevance | Treatment |
|---|---|---|
| SQL injection through `crs`, `toCrs`, `guid`, `runDate` | The new code builds queries with several run dates and station codes | NFR7.1, NFR7.2 |
| Resource exhaustion through a huge `limit` or a repeated worst-case station | A client can ask for the busiest station repeatedly | NFR7.3 |
| A request that changes data | Any new GET with a side effect | NFR7.4 |
| Leaking paths, queries or stack traces in an error | The 400, 404, 500 and 503 bodies | NFR7.5 |
| Personal data in a request or a log | Favourites and location are device-only | NFR7.6 |
| A new secret or dependency | Supply chain and repository secrets | NFR7.7 |

## Requirements

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR7.1 | Every value from a request reaches the database only as a bound parameter, never joined into the statement text. | No statement is built by joining a request value. Placeholder lists (for example the run dates, or the guids of returned rows) are built only from the count of values, never from the values. | Test with hostile values (`' OR 1=1 --`, a semicolon, a very long string) through every parameter: 400 or an empty answer, never an error body with SQL. Code review of every statement. | BR2.2 to BR2.6, BR7.1 | NFR7 |
| NFR7.2 | Station codes are validated by pattern before use, in service-day mode, and `runDate` by six digits. | Pattern checks BR2.2, BR2.3, BR7.1. | Unit tests of each check. | BR2.2, BR2.3, BR7.1 | NFR7 |
| NFR7.3 | Request cost is bounded. | The row ceiling is 200 (BR4.10); `limit` is at most nine digits and is clamped, so no request can ask for more than 200 rows; the candidate query is bound to one station and three run dates. | Tests of the ceiling and of the largest accepted `limit`. | BR2.6, BR4.10 | NFR7 |
| NFR7.4 | No new route changes anything, and the reader changes nothing. | Every route is GET; the database is opened read-only; its SHA-256 is the same before and after every request, error paths included. | Route inventory test and hash test (AC5.1.5). | BR2.9 | NFR5, NFR7 |
| NFR7.5 | Error bodies carry only `{error}` or `{reason}`; no path, SQL text or stack trace. | `error` is a short fixed sentence; `reason` is one of the four shared values. | Test over every error path. | BR2.10 | NFR7 |
| NFR7.6 | Nothing personal is sent to or stored by the server. | No parameter, log line or stored column holds a location or a favourite. The only new stored values are run dates. | Review of the diff; no new log of request parameters. | BR5.1 | NFR7 |
| NFR7.7 | No new secret and no new runtime dependency. | `package.json` dependencies unchanged; no new file of credentials. | Diff review in Build and Test. | none | NFR7 |
| NFR7.8 | The live-update writer treats an update's `ssd` and `rid` as untrusted text. | A run date is accepted only when it parses as a date; anything else is stored as no run date (BR5.1). | Writer unit test with malformed `ssd` and `rid`. | BR5.1 | NFR7 |

## Authentication and authorization

Unchanged. The existing gateway authenticates; this Unit adds no user, role or token. There is nothing to authorize inside the server.

## Compliance

No personal data is held by this Unit. No further compliance requirement applies to a personal tracker with no accounts on the server.
