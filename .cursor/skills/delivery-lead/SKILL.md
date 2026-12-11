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

Run this when the user starts (or resumes) work after a gap. Behave as a
delivery lead: verify hygiene and planning surfaces, then brief — do not
create or mutate Jira/Confluence/git unless the user explicitly asks after
the report.

Load canonical IDs and expected pages from [sources.md](sources.md).

## Workflow

Copy and track:

```
Session check:
- [ ] 1. Git hygiene
- [ ] 2. AIDLC / local plan
- [ ] 3. Jira board + recent work reminder
- [ ] 4. Confluence adequacy
- [ ] 5. Repo docs cross-check
- [ ] 6. Brief + ask before any fixes
```

Run steps **1–3 in parallel** where possible, then 4–5, then 6.

### 1. Git hygiene

From the workspace root:

```bash
git fetch --quiet
git status -sb
git rev-parse --abbrev-ref HEAD
git rev-list --left-right --count @{u}...HEAD 2>/dev/null || true
git log -5 --oneline --decorate
```

Flag:

| Check | Fail when |
| --- | --- |
| Dirty tree | Modified / staged / untracked files |
| Sync | Ahead or behind upstream (or no upstream) |
| Detached / odd branch | Not on an expected working branch |

Do **not** pull, stash, commit, or push. Report only.

### 2. AIDLC / local plan

1. Read `aidlc/spaces/default/intents/active-intent` → intent slug.
2. Read that intent's `aidlc-state.md` (Current Stage, last completed, next action if present).
3. Optionally run `aidlc engine orchestrate next --status` (read-only) if state is unclear.
4. Note local plan docs under `docs/` and `docs/kdd/` that look current for the active work.

Flag if: no active intent, workflow complete with no next plan, or intent/state missing.

### 3. Jira board + recent-work reminder

Use Atlassian MCP (`cloudId` / site from sources.md).

1. **Board snapshot** — open issues for the project:
   ```jql
   project = SCRUM AND statusCategory != Done ORDER BY priority DESC, updated DESC
   ```
2. **Most recent work (reminder)** — last touched issues (Done or not):
   ```jql
   project = SCRUM ORDER BY updated DESC
   ```
   Take the top ~5. Present as: key, summary, status, updated (relative if easy).
3. **Stale / blocked** — call out In Progress not updated in >7d, or Blocked/Highest open.

Flag if: project empty, no In Progress / planned work, or board looks abandoned vs git/AIDLC activity.

### 4. Confluence adequacy

Search/read space `URT`. Confirm the pages listed in sources.md exist and are not empty stubs.

For each expected page: title, last modified, one-line adequacy (OK / thin / missing / stale vs code).

Flag if Overview, Architecture, or ADR index is missing or obviously placeholder-only.

### 5. Repo docs cross-check

Skim `docs/kdd/README.md` and any plan doc that matches active work. Note mismatches vs Confluence/Jira (e.g. ADR in repo but not linked in URT).

### 6. Brief (report only)

Use this template:

```markdown
# Session re-entry — UK Rail Tracker

**Away since:** <oldest signal from git/Jira/AIDLC, or "unknown">
**Overall:** 🟢 ready / 🟡 gaps / 🔴 blocked hygiene

## Recent work (reminder)
- SCRUM-n — … (status, updated)

## Hygiene
- Git: <branch; clean|dirty; ahead/behind>
- AIDLC: <intent>; <stage / complete>

## Plan
- <present / missing / stale> — sources checked

## Board
- Open: n · In progress: … · Blockers: …

## Docs
- Confluence URT: <OK / gaps>
- Repo KDD/plans: <OK / gaps>

## Recommended next move
1. …
2. …

## Gaps (ask before fixing)
- …
```

**Always stop after the brief.** For each gap, ask whether to create/update
(Jira issues, Confluence pages, git sync). Do not act on gaps until the user says yes.

## Rules

- Read-only by default; no silent creates or git mutations.
- Prefer facts from tools over memory.
- Keep the brief short enough to read in under a minute.
- If Atlassian auth fails, report that and still complete git + AIDLC + repo docs.
