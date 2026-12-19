# Security requirements: U3 `u3-web-board`

The web screen stays a read-only client of the existing gateway-backed API (NFR7). This Unit changes board projection and tests only; it adds no authentication, no secret, and no call that changes anything. Functional design for this Unit was skipped, so there is no `functional-spec` or `rules` artifact here; threats and targets come from `requirements.md`, `contract-summary.md` (C2, C3, C4), and the existing `fe` client.

## Threats considered

| Threat | Relevance | Treatment |
|---|---|---|
| Treating additive `/board` fields as required and crashing on old or new shapes | Decoders must ignore unknown fields (NFR4) | NFR7.1 |
| Sending window/limit params and widening the attack surface of the query string | AC5.4.1 forbids those params on the web | NFR7.2 |
| Logging personal data or location from the web board | Favourites and location are device/Android concerns; the web board has neither | NFR7.3 |
| A new secret, Cognito change, or dependency with a wider trust boundary | Supply chain and repository secrets | NFR7.4 |
| Trusting `serviceGuid` null / cancelled identity incorrectly when opening `/service` | Cancelled rows have null `serviceGuid`; no calling-points fetch | NFR7.5 |
| XSS via status or destination text painted into the LED board | Existing DOM helpers; no new HTML from untrusted markup | NFR7.6 |

## Requirements

| ID | Requirement | Measure | How verified | Upstream |
|---|---|---|---|---|
| NFR7.1 | Board and service JSON types accept additive fields; unknown keys are ignored at decode time. | Existing type and client tests stay green against golden responses that include new optional fields (`hasMore`, `mode`, and other C1/C2 additives the fixture carries). | Fixture-backed tests (AC5.4.3); type-check. | NFR4, NFR7 |
| NFR7.2 | The web board fetch uses only the legacy query shape (`crs` and optional existing filters the screen already sends); never `mode`, `after`, `before` or `limit`. | URL assertions in tests (AC5.4.1). | Unit test. | NFR7, NFR10 |
| NFR7.3 | No location, favourite list or personal identifier is sent to the server or written into board logs from this Unit. | Diff review: no new request parameter or log of such values. | Review in Build and Test. | NFR7 |
| NFR7.4 | No new secret and no new runtime dependency. | `apps/local-timetable/fe/package.json` dependencies unchanged; no new credential file. | Diff review. | NFR7 |
| NFR7.5 | A cancelled row (`serviceGuid` null) never triggers a `/service` calling-points request. | Characterisation or unit test around the expand/detail path for a cancelled row (C3). | Test. | NFR7 |
| NFR7.6 | Board text is written through the existing DOM helpers as text, not as interpreted HTML. | No new `innerHTML` assignment from train fields in the board paint path. | Code review of the board paint diff. | NFR7 |
| NFR4.3 | Error bodies stay `{error}` or `{reason}` with the shared 503 reason list; the client mapping stays aligned with U1's list. | Existing `apiClient` tests and the shared reason fixture agree. | Tests (C4). | NFR4, NFR7 |

## Authentication and authorization

Unchanged. Cognito / gateway auth stays as today when the screen is pointed at the AWS stack; this Unit does not change token handling.

## Compliance

No personal data is held by the web board projection. No further compliance requirement applies to this Unit.
