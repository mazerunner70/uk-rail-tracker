# Security design: U3 `u3-web-board`

The web screen stays a read-only client. This Unit adds no token, role, secret or writing call. Targets are in `../nfr-requirements/security-requirements.md`. Stack choices are in `../nfr-requirements/tech-stack-decisions.md`. Live wire shape is C2 in `inception/contract-design/contract-summary.md`; C3 covers `/service`; C4 is the shared fixture. There is no `functional-spec` (functional design was skipped).

## Layers

| Layer | Design |
|---|---|
| 1 Request | `getBoard` sends only `crs` and optional `toCrs`. No window or limit parameter. |
| 2 Decode | `BoardAnswer` / `BoardTrain` accept C2 additives (`serviceDate`, `cutover`, per-row `runDate`) as optional fields. Unknown keys are ignored. Decode does not require C1 paging fields. |
| 3 Fixture | Shared `web` cases may feed a C1-shaped `answer` for projection. The live screen still consumes C2. Extra fixture keys must not crash decode. |
| 4 Identity | A cancelled row has `serviceGuid: null`. That row is never used to build a `/service` request. |
| 5 Paint | Board cells are filled through the existing `el()` helper with text children, not `innerHTML` of train fields. |
| 6 Errors | Existing `apiClient` mapping of `{error}` and `{reason}` stays aligned with the U1 shared 503 list. |

## Design points

| ID | Solution |
|---|---|
| NFR7.1 | Three separate decode rules: (1) live C2 additives the screen must accept are `serviceDate`, `cutover` and per-row `runDate`; (2) any other unknown key is ignored for forward compatibility; (3) C4 `web` cases may supply a C1-shaped `answer` used only in projection tests. `mode` is a request parameter, not a C2 response field. `hasMore` and other paging fields belong to C1, not to the live C2 answer. Golden-response tests cover (1) and (2); fixture tests cover (3). |
| NFR7.2 | Characterisation test of `getBoard`: URL query is `crs` and, when set, `toCrs`. Assert absence of `mode`, `after`, `before`, `limit`. |
| NFR7.3 | No new request parameter or log line for location, favourites or a personal id. Diff review in Build and Test. |
| NFR7.4 | `fe/package.json` dependencies unchanged. No new credential file. |
| NFR7.5 | Opening a detail pane uses a non-null `serviceGuid`. A cancelled board row (`serviceGuid` null) cannot become a train track, so `loadServiceDetail` is not reached from that row. A test covers a cancelled row with a null guid. |
| NFR7.6 | Board paint in `dom.ts` keeps using `el(...)` with string children (`scheduledTimeLabel`, station name, platform, `expectedLabel`). No new `innerHTML` of those values. |
| NFR4.3 | `apiClient` still maps 503 `{reason}` against the shared list (`missing`, `deleted`, `locked`, `older-schema`) and other errors as `{error}`. Existing client tests stay green. |

## Authentication

Unchanged. Cognito token attach in `apiClient` stays as today. This Unit does not change it.

## Hostile / compatibility inputs (tests)

- C2 golden response with `serviceDate`, `cutover`, `runDate`, and an extra unknown key: decode succeeds; projection runs.
- C2 golden response missing the new additives (today's shape): decode succeeds (AC5.4.3).
- Board URL: only `crs` / `toCrs`.
- Cancelled row with `serviceGuid: null`: shown when upcoming, hidden when past; no `/service` call.
