# Team Allocation: Release 0.5 "Stations & boards"

Who builds each Bolt. A **Bolt** is one build pass over one Unit of work, ending in code that runs and passes its checks; in this plan each Bolt is one pull request (`bolt-plan.md` has the sequence B1 to B9). A **mob** is a group that builds together; here it is one person and one AI session. Inputs: `unit-of-work.md`, `unit-of-work-dependency.md`, the team practices in `team.md` ("This is one person working from one session") and your answers in `delivery-planning-questions.md` (Q3 and Q4).

## Glossary

| Term | Meaning |
|---|---|
| Bolt | One build pass over one Unit, one squash commit and one pull request (`B1` to `B9`). |
| Mob | The group that builds a Bolt. Here: you, with the developer agent. |
| Developer agent | The AI-DLC agent that writes the code and tests for a Unit (`aidlc-developer-agent`). Classic scope plans it for every Bolt because no team-formation stage ran. |
| Serial | One Bolt at a time, one Unit through all its stages before the next starts (unit-major). |

## Allocation

| Bolt | Unit | Builder | Approver | Notes |
|---|---|---|---|---|
| B1 | U1 u1-foundations | Developer agent | You | You run the `gh` steps for secret scanning and dependency alerts, or approve the agent running them |
| B2 | U2 u2-server-board | Developer agent | You | Design stages run with the architect's input; a review can be asked for on request |
| B3 | U3 u3-web-board | Developer agent | You | |
| B4 | U4 u4-android-board-foundation | Developer agent | You | |
| B5 | U5 u5-board-first-page | Developer agent | You | The manual device check is yours |
| B6 | U6 u6-freshness-disruption | Developer agent | You | |
| B7 | U7 u7-modes-filters-depth | Developer agent | You | |
| B8 | U9 u9-board-ui-tests | Developer agent | You | |
| B9 | U8 u8-nearby | Developer agent | You | The manual device check is yours |

## Roles

- **Developer agent:** designs where the plan says to (Functional Design, NFR stages), writes the code and tests, runs the checks, opens the pull request with the SCRUM keys, updates each story's Jira issue, and reads the Sonar result on the pull request. After the squash merge, it checks the SonarQube `main` branch analysis and assesses its issues before the next Unit starts.
- **You:** approve each Unit's Plan Approval before code, each checkpoint, each pull request (the squash merge is the review point), and any change to this plan. You also verify the GitHub for Jira link with the first pull request and do the manual checks that need a device.
- **No separate review team:** the pull request and its squash merge are the review, and the AI-DLC approvals are the record (team practice).

## Load and concurrency

One Bolt is in progress at a time (serial, answer to Q4). U2, U3 and U4 could run at the same time in separate copies of the project, but the plan does not use that: three branches would touch the same fixture folder and the same CI file, and only one session builds them. Each Bolt ends merged to `main` before the next starts, so no Bolt waits on an unmerged branch. The pre-Construction pull request (the Inception record and documents) is merged first.

## Skills and gaps

No skill gap is planned. The two areas with little existing test cover are Android board code (B5) and the Robolectric harness (B8); both are covered by the characterisation tests and the harness work in the Bolts themselves.
