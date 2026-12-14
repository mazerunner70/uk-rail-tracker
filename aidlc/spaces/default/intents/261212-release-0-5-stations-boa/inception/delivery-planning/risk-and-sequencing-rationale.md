# Risk and Sequencing Rationale: Release 0.5 "Stations & boards"

Why the Bolts are in the order `bolt-plan.md` gives. A **Bolt** is one build pass over one Unit of work, ending in code that runs and passes its checks; here each Bolt is one pull request. Inputs: `requirements.md`, `stories.md`, `mockups.md`, `components.md`, `unit-of-work.md`, `unit-of-work-dependency.md`, `unit-of-work-story-map.md`, `contract-summary.md`, `team.md`, `project.md`, and your answers in `delivery-planning-questions.md` (Q1, Q2, Q6).

## Glossary

| Term | Meaning |
|---|---|
| Bolt | One build pass over one Unit, one pull request (`B1` to `B9`). |
| Risk-first | Build the highest-uncertainty work early so later work is not built on a wrong guess (Boehm's spiral model). |
| WSJF | Weighted Shortest Job First: (value + urgency + risk reduction) divided by size. Not used here (see "Method"). |
| Topological order | An order in which every Unit comes after the Units it depends on. |
| Contract-first | The server's written contract and the shared fixture exist before the clients that read them. |

## Method

No formal scoring model (answer to Q2). With nine Units and a mostly fixed dependency graph, WSJF would mean inventing numbers for a result that the graph and the risks already determine. The order is chosen by three rules, in this order:

1. **Dependencies.** Every Unit comes after the Units it depends on (`unit-of-work-dependency.md`). This is a hard rule.
2. **Risk.** Among Units the graph leaves free, the one with the larger unknown goes first.
3. **Epic order and team practice.** Otherwise follow the epic order (Epic 1 to 4) and the team's layer order: catalogue and server, then web, then Android `:domain`, then `:app` (`team.md`, Testing Posture).

Your answer to Q1 chose the risk-first order with the web next to the server and the UI tests pulled ahead of Nearby: **U1, U2, U3, U4, U5, U6, U7, U9, U8**.

## Why each Bolt is where it is

| Position | Unit | Argument |
|---|---|---|
| B1 | U1 | Everything depends on it: the fixture, the contract KDD, the CI that runs the checks. The catalogue check and guardrails must exist before later Bolts rely on a green run. |
| B2 | U2 | The riskiest and largest Unit (XL). It changes the contract, fixes the `0000` times in the CIF loader (112,571 of 253,481 calls are not real stops), adds run dates to live values, and sets the row ceiling. Every client reads its answer, so a wrong guess here is expensive later. Built early so the clients target a contract already proved against real code. |
| B3 | U3 | Independent of the Android chain, but the server change alters the answer the web screen reads. Building it right after B2 keeps the web screen working and proves the additive answer against the existing web tests while the server is fresh. D20 puts the web at lowest priority, so it is small (M) and not placed ahead of Android. |
| B4 | U4 | The Android foundation: clock, projector, repository, timing recorder. Needs only U1, so it could come earlier; it is placed after the server and web so the client is built against a stable contract. |
| B5 | U5 | Creates the shared reducer, view model and screen that B6, B7 and B9 extend, so it is the point where a wrong shape would cost most. It is also the first demo on a phone. |
| B6 | U6 | A fixed chain: it extends the files B5 created. Takes the NFR1 timing record that B7 relies on. |
| B7 | U7 | Extends the same files and is the largest epic. It uses the up-to-10 requests per refresh that B6's timing record checks. |
| B8 | U9 | Moved ahead of Nearby by the risk-first rule. Robolectric Compose tests on the JVM, in CI, with no device, is a technical unknown, and this Unit amends the practice "no Robolectric" (D21). It depends on B7 (the finished board screen) and not on B9. Settling the unknown before the last feature means B9 is tested on the harness. |
| B9 | U8 | The smallest and best understood epic (M); both of its requirements are fully specified, and it only fills the header slot B5 created. Left to last because its failure would not block anything. |

## Comparison with the other orders

| Order | Result |
|---|---|
| A (layer order, U9 last) | Valid and close to the chosen order. Leaves the Robolectric unknown to the very end, after all the features are built. |
| C (app first, web last) | Valid. Leaves the web screen on the new server answer unchecked for six Bolts, so a web regression from B2 would be found late. |
| D (value first, minimal server) | Rejected. It would build the app on a thin slice of a contract that is still moving (the data rules, the run date, the ceiling) and would rework the join. |

## Risk register

| ID | Risk | Likelihood | Impact | Mitigation | Bolt |
|---|---|---|---|---|---|
| RK1 | The server data fixes (`0000` times, run dates) change what the existing web screen and the Android journey screens show | Medium | High | The contract keeps an absent `runDate` as today's behaviour; fixture cases cover the web scope; the existing web tests and type-check run in B3; the characterisation test pins the journey path | B2, B3 |
| RK2 | The raw `.mca` source file is not on this machine, so the real-database check after the loader fix cannot run | High | Medium | Fixture and synthetic `.mca` tests prove the loader; the real check is recorded as pending in Build and Test until the file is available | B2 |
| RK3 | B5 replaces the Station Detail view model, which has little test cover | Medium | Medium | Characterisation tests pin the old behaviour before the change; manual device check recorded | B5 |
| RK4 | The shared files that B5 creates are edited by three later Bolts, so a wrong shape forces rework | Medium | High | The reducer sketch with extension slots is written in B5's Functional Design; each Bolt only adds events, effects and state fields; earlier Bolts' tests must keep passing | B5 to B9 |
| RK5 | Robolectric Compose tests do not run on the JVM in CI as hoped | Medium | Medium | Pulled to B8 so it is known before B9; the Code Generation plan states what the harness can prove; the residual is stated | B8 |
| RK6 | The `tsc --noEmit` first run shows many errors in the web app | Medium | Low | Time-boxed in B1, scoped by a `tsconfig` if noisy | B1 |
| RK7 | The Sonar gate on a pull request raises issues that need fixing before merge | Medium | Low | The result is read after each pull request is opened; findings fixed in the same Bolt or recorded with a reason; after merge, the `main` branch analysis is checked and its issues assessed before the next Unit starts | Every Bolt |
| RK8 | XL Units (B2, B5, B7) sit unmerged for a long time and drift from `main` | Medium | Medium | One Unit per Bolt keeps each branch short-lived; the Unit's stages run in one pass; a Unit is split only if a checkpoint shows it too large | B2, B5, B7 |

Your answer to Q6 was "nothing in particular", so no risk is singled out by you. The register above is the planner's own, ranked by likelihood and impact.

## Order check

The sequence is a valid topological order of the Unit graph, so there is no deviation from the dependency order to justify. It differs from the team's layer order (`catalogue and server, web, Android :domain, Android :app`) only in that the UI test Unit (U9) runs before the feature Unit U8, for the reason in the B8 row.

## What would change the plan

- Reordering the Bolts only changes this document. The runtime order of Units comes from the Unit graph and the recorded iteration choice, not from this file.
- If the raw `.mca` file becomes available, RK2 closes and B2's checkpoint gains the real-database check.
- If the B1 type-check needs more than its time box, the overrun moves to a follow-up task, not into later Bolts.
