# Observability requirements: U2 `u2-server-board`

NFR8 asks for timing output in debug builds of the app only, so the server adds no new timing log. This Unit adds the one log line the cutover fallback needs (BR3.1) and keeps the existing error lines.

| ID | Requirement | Measure | How verified | Rules | Upstream |
|---|---|---|---|---|---|
| NFR8.1 | An invalid or empty `BOARD_CUTOVER` is logged once at start-up, as one warning line that names the setting and the value used. | Exactly one line; none when the setting is unset or valid. | Unit test with a captured logger. | BR3.1 | NFR8 |
| NFR8.2 | No log line is written per request for the board, and no request parameter is logged. | No new line in the request path. | Test that a request writes nothing to the logger. | BR2.10 | NFR8, NFR7 |
| NFR8.3 | The existing error lines (`kafka overlay apply failed`, `mca-load failed`) keep their text so existing searches still work. | Text unchanged. | Diff review. | BR5.3 | NFR8 |
| NFR8.4 | A client can tell which of the four failures happened without a log. | The 503 body carries `reason`. | Goldens. | BR2.10 | NFR8 |
| NFR8.5 | The numbers behind NFR1.1 to NFR1.3 are recorded once in the Build and Test report, with the date and the database used. | One table in the report. | Build and Test checklist. | BR4.13 | NFR1, NFR8 |

## Not required

Metrics, tracing, dashboards and alerting are not added in this release; the server is one container with no monitoring stack, and none of the stories asks for one.
