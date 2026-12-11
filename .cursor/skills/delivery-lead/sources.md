# Canonical sources

Pinned IDs for the delivery-lead session check. Update this file when the
board, space, or doc map changes.

## Atlassian

| Surface | Value |
| --- | --- |
| Site | `https://mazer92.atlassian.net` |
| cloudId | `mazer92.atlassian.net` (or `642466a7-9a24-4974-922d-dd7bddf9a28c`) |
| Jira project | `SCRUM` (RailTeam) |
| Confluence space | `URT` (UK Rail Tracker) |

## Expected Confluence pages (adequacy set)

| Role | Title / location |
| --- | --- |
| Space home | UK Rail Tracker (space overview) |
| Product overview | Overview |
| Architecture | Architecture layout |
| Usage | Usage |
| ADR index | ADR |
| Sample ADRs | ADR-001 …, ADR-002 … |
| Roadmap | Roadmap (under Overview) |

Thin/stub pages (templates only, empty “Suggested topics”) count as **gaps**.

## Repo plan / design surfaces

| Role | Path |
| --- | --- |
| KDD index | `docs/kdd/README.md` |
| Terminology | `docs/kdd/002-terminology-map.md` |
| Nearby plans | `docs/*plan*.md`, `apps/**/docs/**/*plan*` |
| AIDLC active intent | `aidlc/spaces/default/intents/active-intent` |
| Intent state | `aidlc/spaces/default/intents/<slug>/aidlc-state.md` |

## Plan of record (all of these)

A healthy session has evidence in **all**:

1. Jira `SCRUM` — backlog / in-progress work
2. Confluence `URT` — project description + architecture + ADRs
3. Repo docs — KDD / plan docs for active themes
4. AIDLC — active intent (or an explicit “no intent; ad-hoc” note from the user)

Missing any one is a **gap** in the brief, not an automatic create.
