# Ways of Working

Team and repo conventions for taking releases and epics from idea to merged PR in `uk-rail-tracker`, distilled from Release 0.6 and Release 0.7.

For Antigravity slash commands, model choice, and cost optimization, see [Antigravity Tips & Techniques](antigravity-tips-and-techniques.md).

---

## 1. The Release & Epic Loop

```text
Clarify scope & gaps  →  Draft KDD (.md)  →  Review/Comment  →  Sync Jira & Confluence
                                                                        │
                                                                        ▼
Plan (if multi-layer)  →  Branch  →  Implement (Domain → App/Server/Web)
                                                                        │
                                                                        ▼
Verify locally  →  Single PR per epic  →  CI green  →  Merge  →  Sync main
```

- **Simple epic:** Clarify gaps → implement → verify locally → single PR.
- **Multi-layer epic:** Clarify gaps → agree on a file-by-file plan → implement → verify locally → single PR.

---

## 2. Source-of-Truth Hygiene

Keep the three records aligned at **epic boundaries**, not just in chat:

1. **Repo KDD (`docs/kdd/0XX-*.md`)** — Technical & product spec versioned alongside code/PRs. Every epic should include:
   - **Scope** (what gets built)
   - **User impact (Before → After)** (what changes for the app user)
   - **How to verify** (concrete, checkable steps)
2. **Confluence** — Release hub with consistent child pages (`UX deep dive`, `Feature breakdown`, `Jira epics`, `User stories`) plus deferred/ops child pages (e.g. `vX.Y.Z` follow-ups).
3. **Jira (`SCRUM`)** —
   - Create a **Jira release** to contain all epics for that minor/major release.
   - Create a **sprint** sized to the release duration (~1 day) holding the epics to be delivered.
   - Use one epic per slice with labels (e.g. `release-X.Y`, `<theme>`, `epic-N`). Update the epic description with the merged PR link and any settled scope changes.

---

## 3. Coding, Testing & PR Guardrails

- **Defer rabbit holes into follow-up epics:** When a good idea surfaces mid-review (e.g. a parity comparator, simulator, or recovery follow-up), capture it as a dedicated follow-up page (`vX.Y.Z`) in Confluence instead of bloating the active epic.
- **Pure-JVM `:domain` first:** Write domain models, rules, and state machines in `:domain` with fast unit tests before wiring Android UI, notifications, or foreground services.
- **Protect shared contracts:** When changing server response shapes (e.g. `ServiceDetailAnswer`), update the shared JSON fixtures under `apps/local-timetable/contract/board/` in the same PR.
- **One branch & one PR per epic:** Keep all epic changes (frontend, backend, tests, KDD update) together in a single reviewable PR (`feat/scrum-XX-...`).
- **Verify locally before raising the PR:**
  - Server: `pnpm --dir apps/local-timetable/server test`
  - Android domain: `./gradlew :domain:test`
  - Android app compile: `./gradlew :app:compileDebugKotlin`
- **Triage CI failures before editing code:** Distinguish real regressions from transient runner errors (e.g. Robolectric `MavenArtifactFetcher` `HttpURLConnection` IOExceptions) and rerun failed jobs when appropriate.
- **Sync `main` immediately after merge:** Fetch, checkout `main`, and pull before starting the next epic so branches stay conflict-free.
- **Tidy up Jira & Confluence after merge:**
  - Transition the merged epic and its stories in Jira to **Done** (and note the merged PR link/commit).
  - Confirm the release's **Confluence pages** are still accurate — update any changed scope, statuses, or follow-up release links before starting the next epic.
- **Close out the release:** When the final PR for the release is merged, offer a **user verification test** (walking through each epic's *How to verify* checks), then **close the Jira release** and **end the sprint**.
- **Never delete anything in Jira or Confluence:** No delete automation, no purging/trashing pages or issues. Mark superseded items as done/archived instead.
