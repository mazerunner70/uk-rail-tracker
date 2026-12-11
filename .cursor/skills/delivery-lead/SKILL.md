---
name: delivery-lead
description: >-
  Acts as delivery lead for UK Rail Tracker session re-entry after time away.
  Confirms plan, Jira board, Confluence adequacy, git hygiene, and AIDLC state;
  surfaces most recent Jira work as a reminder. Use when the user invokes
  /delivery-lead, asks for a session start check, progress briefing, or
  "where are we?" after a gap.
user-invocable: true
disable-model-invocation: true
classification: read-only
---

# Delivery lead — session re-entry

Token-cheap path: run the snapshot script, then only fill judgment.

IDs live in [config.json](config.json). Human notes in [sources.md](sources.md).

## Steps

1. From the workspace root, run:

   ```bash
   python3 .cursor/skills/delivery-lead/scripts/session_check.py
   ```

2. **If the output contains `ATLASSIAN_NEEDED`**, enrich with Atlassian MCP only — do **not** re-do git/AIDLC/docs:
   - Jira open: `project = SCRUM AND statusCategory != Done ORDER BY priority DESC, updated DESC` (`maxResults` ≤ 25)
   - Jira recent: `project = SCRUM ORDER BY updated DESC` (`maxResults` ≤ 5)
   - Confluence: CQL `space = URT AND type = page` — titles + lastModified only; **do not** fetch full page bodies
   - Prefer setting `ATLASSIAN_EMAIL` + `ATLASSIAN_API_TOKEN` next time so the script covers this.

3. From script flags (+ any MCP enrich), write **Recommended next move** and **Gaps (ask before fixing)**. Keep the rest of the brief as the script printed (trim the `<details>` raw block for the user).

4. Stop. Report only — no git/Jira/Confluence creates until the user says yes.

## Flag → judgment cheat sheet

| Flag | Meaning |
| --- | --- |
| `git:dirty` / `git:behind-*` | Hygiene gap; sync/commit before more work |
| `aidlc:workflow-complete` | Need next intent or explicit ad-hoc |
| `jira:placeholder-summaries` / `jira:empty-open` | Board not a real plan |
| `jira:stale-in-progress` | IP tickets >7d untouched |
| `confluence:gaps` | Expected URT pages missing/thin |
| `docs:missing-*` | Repo plan/KDD file absent |

## Rules

- Read-only by default.
- Do not re-run individual git/status/log commands the script already covered.
- Keep the user-facing brief under ~1 minute of reading.
