# Delivery Planning: Questions

Release 0.5 "Stations & boards". This stage chooses the order in which the nine Units are built and how they are packaged into Bolts. A **Bolt** is one build pass over a piece of the work that ends in something that runs and passes its checks; here each Bolt is one pull request. The Units, their dependencies and the practices are already settled, so most answers below are confirmations. Inputs: `unit-of-work.md`, `unit-of-work-dependency.md`, `unit-of-work-story-map.md`, `contract-summary.md`, `requirements.md`, and the team practices in `aidlc/spaces/default/memory/team.md` and `project.md`. Answer by writing a letter after `[Answer]:`. Recommended options are marked.

## Glossary

| Term | Meaning |
|---|---|
| Bolt | One build pass over one or more Units, ending in code that runs and passes its checks. In this plan one Bolt is one Unit, one squash commit and one pull request. |
| Unit order | The order Construction builds the Units. The dependency graph allows several orders; this stage picks one. |
| Confidence hypothesis | What shipping a Bolt will prove or disprove, written so it can be checked. |
| Walking skeleton | A thin working slice built first to prove the whole thing connects. The team practice sets `skeleton: off` for this work: there is no separate skeleton checkpoint, but the first visible board is still named as the first demo. |
| WSJF | A scoring model: (value + urgency + risk reduction) divided by size, highest first. |
| Critical path | The longest chain of Units that must be built in order. |

## Already settled, so not asked again

- Nine Units, U1 to U9, and their dependencies (`unit-of-work-dependency.md`). The chain U4, U5, U6, U7, U8 is serial; U2 and U3 depend only on U1; U9 depends on U1 and U7.
- Construction is serial, one Unit at a time through its stages (unit-major, checkpoints on).
- One pull request before Construction starts (the Inception record and documents), then one pull request at the end of each Unit. Each story's Jira issue is updated as it is built, and each pull request title carries the Jira keys.
- Nobody else builds: one person with one AI session. The Bolt owner is the developer agent for every Bolt; you approve each Bolt's checkpoint and its pull request.
- Per-Unit stages already chosen (`unit-of-work.md`): Functional Design for U2, U4, U5, U6, U7; NFR stages for U2 and U6; no Infrastructure Design; Code Generation for all nine.
- Contract Design carries the open items that ride into Construction: NFR10 cost budget (U2), the C4 field names (U1), the Kotlin member lists (U4, U5), the `/pair` behaviour on a pass-through stop (U2), and the single-`0000` rule.

## Q1. [Product owner] What to build first

The Units can be ordered several valid ways. The order matters because the server change (public calls only, the service day, the run-date fixes) is the largest and riskiest piece, and every Android Unit builds on a server contract that is only proved against golden responses until the real server exists.

A. Layer order from the team practice: U1, U2, U3, U4, U5, U6, U7, U8, U9. Server then web then Android, with the tests Unit last.
B. Risk-first with the web kept next to the server and the UI tests pulled earlier: U1, U2, U3, U4, U5, U6, U7, U9, U8. Same as A, except U9 (the Robolectric UI tests, a technical unknown) runs as soon as U7 finishes, and U8 (Nearby, the smallest and best understood epic) goes last. (Recommended)
C. App first, web last (decision D20 puts the web screen lowest): U1, U2, U4, U5, U6, U7, U9, U8, U3.
D. Value-first: U1, U4, U5 and the minimum of U2 to show a board on the phone as early as possible, then the rest.
X. Other (please specify)

[Answer]: B (recommended answer, chosen in chat)

## Q2. [Product owner] How to rank when more than one order is valid

With nine Units and a mostly fixed dependency graph, there is little to rank. A formal score would be mostly arbitrary numbers.

A. No formal score. Order by the dependency graph first, then risk, then the epic order, and write the reasoning down in `risk-and-sequencing-rationale.md`. (Recommended)
B. Score every Unit with WSJF and sequence by the score where the graph allows.
C. Score only the Units that are independent of each other (U2, U3, U4 after U1; U8 and U9 after U7).
X. Other (please specify)

[Answer]: A (recommended answer, chosen in chat)

## Q3. [Delivery] How big one Bolt is

A. One Unit per Bolt: nine Bolts, nine pull requests, each Unit's checkpoint and pull request clean. (Recommended)
B. Bundle the two smallest foundation Units (U1 and U3) so there are eight Bolts.
C. Cut the XL Units (U2, U5, U7) into two thin slices each, so there are more, smaller pull requests.
X. Other (please specify)

[Answer]: A (recommended answer, chosen in chat)

## Q4. [Delivery] Serial or parallel

Everything is built from one session, so nothing runs at the same time unless you choose a parallel mode. U2, U3 and U4 do not depend on each other and could be built at the same time in separate copies of the project, at the cost of coordinating three branches.

A. Serial, one Bolt after another, as already set. (Recommended)
B. Parallel batch for U2, U3 and U4 after U1, then serial.
X. Other (please specify)

[Answer]: A (recommended answer, chosen in chat)

## Q5. [Delivery] Anything outside this team that could hold a Bolt up

The dependencies I found are listed below. Confirm them, or add what is missing (an approval, a data file, a service, a person).

| Item | Owner | Lead time | Bolt it affects | If it slips |
|---|---|---|---|---|
| GitHub for Jira app linking pull requests to the SCRUM keys (you to verify with the first pull request) | You | Minutes if installed, unknown otherwise | Every Bolt (links only, not the build) | Keys stay in titles; update Jira by hand |
| Atlassian access so each story's Jira issue can be moved and commented | You | Session sign-in | Every Bolt | Jira updates are batched and done at the end of the Unit |
| GitHub secret scanning and dependency alerts turned on (pasted `gh` output as evidence) | You (repo admin) | Minutes | U1 | The item stays open in the Unit's checkpoint |
| The raw timetable source file (`.mca`) needed to rebuild the database after the CIF loader fix | You | Not on this machine today | U2 (real data check), Build and Test | Fixtures prove the loader; the real-database check moves to when the file is available |
| A refreshed `timetable.sqlite` with live-update columns | You | Reload time | U2, Build and Test | The reader shows scheduled values only (the contract says so) |
| An Android device or emulator | None needed (Robolectric on the JVM) | n/a | U9 | A real TalkBack and font run stays a stated residual |

A. These are all of them. (Recommended)
B. Add or change items (say which).
X. Other (please specify)

[Answer](B):X I have configured sonarqube to run when a pr is raised, this may lead to issues to be resolved

## Q6. [Product owner] What worries you most about this build

Pick any that apply. The ones you pick are tackled early or given an explicit check.

A. The server data fixes (the `0000` times, run dates on live values) changing what the existing web screen and the Android journey screens show.
B. The three large shared Android files that U5 creates and U6, U7 and U8 extend (the reducer, the view model, the screen), and keeping earlier Units' tests passing.
C. The Robolectric UI tests running in CI on the JVM (U9).
D. Android code that has no tests today (Station Detail, search, repositories), so a green run proves little.
E. The size of U2, U5 and U7 (XL each) and how long a single Unit sits unmerged.
F. Nothing in particular.
X. Other (please specify)

(select all that apply)

[Answer](B):F

## Q7. [Delivery] What counts as done for a Bolt

The default Definition of Done is the same for every Bolt:

- Every story the Unit carries has all its acceptance criteria met or marked not applicable with a reason (`unit-of-work.md`, "Stories delivered by Unit").
- The Unit's tests are green and, for TypeScript layers, the type-check passes. The Unit's checkpoint runs the intent's verification command.
- The Unit's pull request lists the stories it touched and its title carries their SCRUM keys; each story's Jira issue is moved and commented.
- Existing tests still pass (the regression baseline taken before code generation).

A. Use this for every Bolt, plus the Unit-specific evidence named in `bolt-plan.md`. (Recommended)
B. Use this, but drop the Jira step from the definition and do it once at the end of Construction.
C. Change it (say how).
X. Other (please specify)

[Answer](B):A
