# Build and Test summary

## Glossary

| Term | Meaning |
|---|---|
| D9 | Approved stories ruling: at least 3 full rows on the first board view; 6 is not a limit. |
| Happy DOM | DOM emulator used by the web tests. |

## Prerequisites

Node 22, pnpm 10.12.1, JDK 17. Commands are in `build-instructions.md` and `integration-test-instructions.md`.

## Overall build status

Success. Contract, server, web and Android debug builds completed.

## Test type inventory

- Unit and characterisation suites: contract, server, web, Android `:domain`, Android `:app` including U9 Robolectric UI tests.
- Integration: shared board fixtures, catalogue agreement, HTTP board reader, additive web goldens.
- Performance: `bench:board`, U3 projection timer, U5/U6 harnesses, U2 baseline compare, NFR10.1 and NFR10.4 one-off checks, U6 warm-tap record, emulator density recount.
- Security: existing hostile-input, hash, privacy and dependency checks; GitHub secret scanning and Dependabot enabled.

Standard strategy added `integration-test-instructions.md`. Comprehensive performance and security instruction files were not generated.

## Coverage expectations

No line-coverage floor. Each suite that this release touched is green. Web tests ran in Node with Happy DOM, not a real browser.

## Target Verification Matrix

The finalized matrix is in `test-results.md`. Every applicable target is Met. `CI-BEFORE-MERGE` is N/A because the plan runs no CI Pipeline.

## Readiness

- Build-ready: yes
- Test-ready: yes
- Deployment-ready: not in this plan (Operation stages skipped)

## Known limitations

- U9 advisory findings R-01 to R-04 remain for triage. `team.md` still says Robolectric is unused.
- U8 advisory findings R-01 to R-05 remain for triage.
- Real TalkBack and font rendering stay residual.
- GitHub Android and web jobs were not executed in this stage; local equivalent commands passed. U9 work is still uncommitted, so those jobs have not run on this tree.
- The U2 unit `traceability.json` still marks NFR1.7, NFR1.8, NFR1.9, NFR10.1 and NFR10.4 Deferred. This stage executed those checks and they Met.
- U5 marked AC1.1.5 Deferred for the emulator count. This stage counted 10 visible APS rows.
- End-to-end board requests still prepare 12 statements because of reader schema checks; the NFR1.3 query-count test counts `readBoardData` only.
- Platform remains blank when live data belongs to another run date (SCRUM-37).
