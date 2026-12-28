# Antigravity Tips & Techniques

Practical guide to using Antigravity slash commands, choosing when to plan, and keeping agent-based development cost-effective.

For repo process, PR guardrails, and source-of-truth conventions, see [Ways of Working](ways-of-working.md).

---

## 1. Which Antigravity Command to Use When

| Command | Best used for | Example in this repo |
|---------|---------------|----------------------|
| **`/grill-me`** | Before writing any spec or code on a new release or epic. Forces a structured interview in rounds until edge cases, UX tradeoffs, and scope boundaries are settled. | *"review epic 1 — any gaps?"* → surfaced Activity Recognition (`IN_VEHICLE`), foreground-only window, single-best-match, next-stop re-match, and Undo. |
| **`/plan`** | Multi-file or cross-stack changes where you want an explicit ordered step list approved before editing code. | Breaking a full-stack epic into server contract, Android `:domain`, Android `:app`, and web changes. |
| **`/boost`** | Complex architecture or debugging that benefits from deeper thinking, multiple perspectives, and rigorous verification. | Designing a tricky Kafka/Darwin parity comparator or tracking down a subtle race condition. |
| **`/goal`** | Long-running, well-specified implementation tasks where you want the agent to keep going until tests, build, and PR checks are all green. | Implementing a fully specced epic end-to-end. |
| **`/teamwork`** | Large releases split across independent layers (e.g., server, Android, web) that can be worked in parallel. | Running Epic 0 (backend) and Epic 3 (web) concurrently. |
| **`/learn`** | When you correct the agent or discover a recurring repo rule you want remembered in future sessions. | *"always keep an entire epic in one PR"* or *"always update KDD + Confluence + Jira together."* |
| **`/compact`** | When a single conversation gets long across multiple epics and you want to free context without losing the key decisions. | After merging 2–3 epics in a release. |

---

## 2. Should `/plan` Be Used at Epic Level Just Before Implementation?

**Yes — selectively, not automatically.**

- **Use `/plan`** when the epic spans **multiple layers** (e.g. server + shared contract + Android/web), touches a **DB schema/API contract**, or has tricky ordering dependencies. Approving the file-by-file plan once prevents expensive mid-implementation backtracking.
- **Skip `/plan`** when the epic is small, single-layer, and already well-specced in the KDD (e.g. a pure `:domain` helper or a targeted server fix) — going straight to code is cheaper and faster.

---

## 3. Cost Optimization Strategy (Default Cheap, Escalate Deliberately)

Default to the **lowest-cost model and shortest loop** for routine work, and only spend more when the upfront cost saves rework, debugging cycles, or wasted PRs.

### Default cheap habits
- **Keep context small:** Start a fresh conversation per epic (or run **`/compact`** after 2–3 merged epics). Every turn re-sends conversation history, so long threads multiply cost.
- **Read targeted ranges:** Ask for specific files/lines instead of broad repo sweeps.
- **Run fast local checks first:** A 2-second `pnpm test` or `:domain:test` is far cheaper than burning CI minutes and agent turns fixing PR failures.
- **Use lighter/faster models for routine tasks:**
  - Boilerplate edits, unit test additions, fixture updates, doc/Confluence/Jira sync, git/PR chores, and straightforward single-layer changes.
- **Batch independent asks:** Give related edits or doc updates in one message instead of many small back-and-forth turns.
- **Avoid redundant loops:** Once an epic's KDD is agreed, implement directly without re-running discovery.

### When higher-cost commands or larger models are actually cheaper overall

| Higher-cost option | Why it pays for itself | Use it when... |
|--------------------|------------------------|----------------|
| **`/grill-me`** (front-loaded) | Spending 2–3 short Q&A rounds prevents building the wrong UX/architecture and throwing away an entire PR. | Starting a new release, an ambiguous epic, or anything with tricky edge cases (e.g., Activity Recognition, `MISSED_STOP`). |
| **`/plan`** | One approved plan avoids mid-implementation backtracking across server/Android/web. | A change touches 3+ layers, shared contracts, or DB schemas. |
| **`/boost`** / **larger model** | Solves hard problems in 1–2 attempts instead of 8–10 cheap trial-and-error turns that cost more in total. | Subtle concurrency bugs, complex Darwin/Kafka edge cases, non-trivial architecture, or repeated test failures on a lighter model. |
| **`/goal`** | Worth it only for well-specified work where uninterrupted execution finishes cleanly without human back-and-forth. | A fully specced epic with clear tests and acceptance checks. |
| **`/teamwork`** | Higher token burn (multiple agents), but saves wall-clock time when layers truly don't overlap. | Independent parallel tracks (e.g., backend + web + docs) on a large release. |

### Quick rule of thumb
> **Cheap model for execution & plumbing · `/grill-me` + `/plan` to avoid rework · Escalate to `/boost` or a larger model only after 2 failed attempts or on genuinely hard design problems.**
