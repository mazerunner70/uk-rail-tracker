# Canonical sources

Machine-readable pins: **[config.json](config.json)** (used by `scripts/session_check.py`).
Keep this file as the human-readable twin; change both when IDs move.

## Atlassian

| Surface | Value |
| --- | --- |
| Site | `https://mazer92.atlassian.net` |
| cloudId | `mazer92.atlassian.net` |
| Jira project | `SCRUM` (RailTeam) |
| Confluence space | `URT` (UK Rail Tracker) |

### Optional script credentials

If set, the session-check script queries Jira/Confluence without MCP:

```bash
export ATLASSIAN_EMAIL='you@example.com'
export ATLASSIAN_API_TOKEN='…'   # https://id.atlassian.com/manage-profile/security/api-tokens
```

## Expected Confluence pages

See `expectedConfluencePages` in config.json (Overview, Architecture layout, Usage, ADR, ADR-001/002, Roadmap, space home).

Thin/stub pages count as gaps.

## Repo / AIDLC

See `repoDocs`, `activeIntentPath`, `intentStateTemplate` in config.json.

## Plan of record

Healthy session needs evidence in **all**: Jira `SCRUM`, Confluence `URT`, repo KDD/plans, AIDLC active intent (or explicit ad-hoc).
