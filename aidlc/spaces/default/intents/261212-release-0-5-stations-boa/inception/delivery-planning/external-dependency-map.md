# External Dependency Map: Release 0.5 "Stations & boards"

Things outside the build itself that a Bolt needs: tools, data, approvals and accounts. A **Bolt** is one build pass over one Unit of work, ending in code that runs and passes its checks; here each Bolt is one pull request (`bolt-plan.md` has the sequence B1 to B9). Inputs: `requirements.md`, `components.md`, `unit-of-work.md`, `unit-of-work-dependency.md`, `contract-summary.md`, the team practices in `team.md` ("Deployment") and `project.md`, and your answers in `delivery-planning-questions.md` (Q5).

## Glossary

| Term | Meaning |
|---|---|
| Bolt | One build pass over one Unit, one pull request (`B1` to `B9`). |
| Sonar gate | The SonarQube analysis that runs when a pull request is opened (`.github/workflows/build.yml`, using `SONAR_TOKEN`). It is added to this map from your answer to question 5. |
| `.mca` file | The raw timetable source file the server loads into `timetable.sqlite`. It is not on this machine today. |
| GitHub for Jira app | The app that links a pull request to the Jira issues named by the SCRUM keys in its title. |

## Map

| # | Item | Owner | Lead time | Bolts it affects | If it slips |
|---|---|---|---|---|---|
| E1 | GitHub for Jira app linking pull requests to the SCRUM keys | You | Minutes if installed; verify with the first pull request | All (links only, not the build) | Keys stay in the titles; update Jira by hand |
| E2 | Atlassian access so each story's Jira issue can be moved and commented | You | Session sign-in | All | Jira updates are batched at the end of the Unit |
| E3 | GitHub secret scanning and dependency alerts turned on, with pasted `gh` output | You (repository admin) | Minutes | B1 | The item stays open at B1's checkpoint |
| E4 | The raw `.mca` timetable file, to rebuild the database after the CIF loader fix | You | Not on this machine today | B2 real-data check; Build and Test | Fixtures prove the loader; the real-database check is recorded as pending |
| E5 | A refreshed `timetable.sqlite` with the live-update columns | You | Reload time | B2, Build and Test | The reader shows scheduled values only, as the contract says |
| E6 | SonarQube analysis on each pull request (workflow `build.yml`, secret `SONAR_TOKEN`) | You (configured) | Runs on every pull request | All | A failing gate or unresolved findings can hold a merge |
| E7 | Android device or emulator | None needed (Robolectric on the JVM) | n/a | B8 | Real TalkBack and font rendering stay a stated residual |

## Notes on E6 (SonarQube)

- The workflow runs on pull requests (opened, synchronised, reopened) and on pushes to `main` (corrected 2026-12-14: the workflow now names `main`, the trunk, so merged work is analysed on `main` too).
- Each Bolt's Definition of Done includes reading the Sonar result after the pull request is opened and fixing the findings in the same Bolt, or recording a reason in the pull request for each one left open. The SonarQube tool in this workspace can read the result.
- After each Unit's pull request is merged, the `main` branch analysis is checked in SonarQube (the workflow also runs on pushes to `main`) and its issues are assessed before the next Unit starts. (Changed 2026-12-14 at the human's request.)
- The existing path-limited CI workflows (Android unit tests, and the server and web workflow that B1 adds) are separate from the Sonar gate; neither replaces the other.
- No coverage report is uploaded to Sonar today (the team has no line-coverage gate). Sonar coverage metrics are therefore not a Bolt gate in this release.

## Not external

Nothing is deployed by this release: it ships on the local Docker Compose stack and the existing hand-deployed AWS stack, and no new environment is created. No other team, vendor API or approval is needed. Authentication is unchanged: the API gateway protects `/api/*` and the Node server does no token check.
