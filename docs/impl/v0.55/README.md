# Release 0.55 — CI/CD build plan

**Status:** in progress. The CI functions, `build-local`, the pull command, the Terraform functions, the AWS web deploy and the AWS Android functions are built. The live signing key is backed up and stored for `main`. A signed live app has been published. The operations functions have succeeded once from GitHub. Decisions and reasons are in [KDD-009](../../kdd/009-ci-cd.md). Release scope, outcomes and Epics are in Confluence: [Release 0.55 — CI/CD](https://mazer92.atlassian.net/wiki/spaces/URT/pages/8060930).

This is the canonical home of the function contracts. Paths are relative to `apps/local-timetable/` unless they start with `.github/` or name `stations.xml`, which is at the repository root.

## Glossary

| Term | Meaning |
|------|---------|
| **Function** | A named GitHub Actions job with a trigger, contract and failure rule |
| **Contract** | What must be true when the function succeeds |
| **Stamp** | Shared record of the last schematic source hash pushed; must not live on one laptop |
| **Dispatch** | A workflow started by hand (`workflow_dispatch`) |
| **Pending / published** | An AWS APK that is built but held back / one offered for install after its server passed |
| **Smoke** | A short check after deploy that the screen and API answer |
| **MCA** | The full timetable file loaded into SQLite |
| **SSM** | AWS Systems Manager, used to run commands on the EC2 instance |
| **Reception zip** | The timetable zip delivered to the external RailData S3 bucket |
| **Redraw lock** | `artifacts/locks/schematic-redraw.json` in the MCA bucket. The schematic Lambda holds it so only one redraw runs at a time |

## CI today

Every check is a job in `.github/workflows/local-timetable-ci.yml`. `.github/scripts/ci-changes.sh` decides which jobs a change needs, and `.github/scripts/ci-gate.sh` decides whether the change may merge. `.github/scripts/test-ci-scripts.sh` tests both and runs first in every CI run.

## Setup needed first

- **Done:** `main` requires a pull request and a passing `ci-gate`. Nobody can bypass it. If the gate itself breaks, edit the `base-hygene` ruleset in the repository settings.
- **Done:** three GitHub Environments, each limited to `main`: `aws-terraform` (needs approval), `aws-deploy` and `aws-apk-signing`. They must exist before a role trusts them, because GitHub creates a missing Environment on first use with no protection.
- The AWS app signing key exists, is backed up offline, and is stored as Environment secrets on `aws-apk-signing`. The localhost key exists.
- `workflow_dispatch` appears only once the workflow file is on `main`, so branch builds work only after the workflow has merged.

## CI functions

All run on pull requests and on `main`, when their paths change, unless stated. A change to `.github/workflows/` or `.github/scripts/` runs them all, and so does a manual run.

| Function | Runs when | Contract |
|----------|-----------|----------|
| `ci-server` | `server/**`, `contract/**`, `stations.xml` | Node 22, pnpm 10.12.1, frozen lockfile, `pnpm typecheck`, `pnpm test:coverage` (the same tests as `pnpm test`). Synthetic fixtures only. Always runs on `main`. |
| `ci-web` | `fe/**`, `contract/**`, `stations.xml` | Frozen lockfile, `pnpm typecheck`, `pnpm test:coverage`. Always runs on `main`. |
| `ci-contract` | `contract/**`, `server/**`, `fe/**`, `stations.xml` | Type-check, tests, `pnpm check:catalogue`. |
| `ci-android` | `android/**`, `contract/**`, `stations.xml` | Java 17, `./gradlew :domain:test :app:testDebugUnitTest`. `stations.xml` is a trigger because the app bundles it. Instrumented tests stay off. |
| `ci-metro-layout` | `server/layout/**`, metro-layout tests and bridge code | Project-local Python 3.12 venv, then `pnpm test:metro-layout`. A missing Python or solver fails the job; the test alone would skip. |
| `ci-schematic` | `server/lambda/schematic_process/**`, layout inputs | Runs the package tests (today `test_layout_input.py`) in a venv. No MCA download, no Lambda call. |
| `ci-terraform` | `deploy/aws/terraform/**` | `terraform fmt -check`, `init -backend=false`, `validate`. Needs no AWS credentials. |
| `ci-image-server` | `server/**` | `docker build` succeeds. No push. |
| `ci-sonar` | Every pull request and `main` | Scan with the coverage from `ci-server` and `ci-web`; it runs no tests itself. Quality gate visible on the pull request, but not enforced by `ci-gate`. Skipped for forks and Dependabot, which cannot read the token. |
| `ci-gate` | **Every** pull request and `main`, no path filter | Works out which functions the change needs and passes only if they all pass. A function that was not needed counts as passed; a failed or cancelled one fails the gate. This is the required check. |

`ci-gate` can only see jobs in its own workflow, so all of them live in one, with path detection as the first job.

**Coverage is reused, not measured twice.** Running the tests again for Sonar would double the time and could disagree with the check that gates the merge. On a pull request, a package that did not change has no report, and no new code to cover. On `main` both packages always run, so the overall figure stays complete.

## Build and deploy functions

### `cd-app` — AWS web

- **How it runs:** `.github/workflows/aws-deploy.yml`. On `main`, `local-timetable-ci` calls it after `ci-gate`. It can also be started by hand from `main`. Each job uses the `aws-deploy` Environment, except the live app build, which uses `aws-apk-signing`. The caller must pass the live signing secrets, because a called workflow does not see environment secrets on its own. The schematic job runs first. The check job runs last. A run that is not from `main` fails.
- **Trigger:** every merge to `main` that passes `ci-gate`, or a hand start from `main`. One run at a time.
- **Contract:**
  1. Read Terraform outputs: instance, FE bucket, deploy bucket, CloudFront domain, Cognito domain and client ID.
  2. Run `cd-schematic-image` first when its sources changed.
  3. Build web `dist`; set `/api` and the Cognito values in `index.html`.
  4. Make the FE bucket match the build, deleting files that are no longer part of it; invalidate CloudFront `/*`. The deploy role can list, write and delete those files. It cannot read them.
  5. Upload a release tarball of server sources and host helpers, both stamped and as `latest`.
  6. Through SSM: pull, extract, refresh the latest reception MCA onto `/mca`, run `run-server.sh`, and wait for success. The server then loads that file by itself.
  7. Run `cd-smoke`.
- **Failure:** missing outputs, missing Cognito values, no `dist`, an S3 error or an SSM result other than Success fails the job. The current script only warns when Cognito values are missing; the function must fail, because the site would be unusable. A failed deploy does not roll back Terraform.
- **Recovery:** revert on `main`, or dispatch again from a fixed commit. After a revert, install the APK built from the revert commit, because the app already on the phone may be newer than the server.
- **Replaces:** the web and server half of `rebuild-and-deploy-all-aws.sh`.

### `cd-smoke`

- **Trigger:** after `cd-app`.
- **Contract:** the CloudFront URL returns the screen; `/api` without a token is refused by the gateway; on the instance, `GET /load` reaches `succeeded`, `http://127.0.0.1:8080/network` answers, and `http://127.0.0.1:8080/board?crs=BHM&mode=departures&limit=1` returns 200 with `serviceDate`, `cutover` and `appliedLimit`. Retry while the container starts and the timetable loads.
- **Why the board request:** an older server ignores `mode` and `limit` and returns no `appliedLimit`, so it fails here. When a release adds something the app depends on, add it to this check.
- **Failure:** marks the deploy failed even if SSM succeeded, which also stops `cd-apk-publish`. A 503 from `/board` means no usable timetable is loaded: load one, then run the deploy again.

### `cd-schematic-image`

- **Trigger:** called by `cd-app` when sources changed, or dispatch with an optional force.
- **Contract:** hash the same inputs as today (Dockerfile, both requirements files, package Python, `metro_layout.py`, `station-geo.json`). If the shared stamp matches, skip. Otherwise build arm64 with provenance and SBOM off, push to ECR, update the Lambda if it exists, wait until updated, then write the stamp.
- **Stamp:** an ECR tag or S3 object, not `.last-pushed-hash`. Written last, so a failed update is retried.
- **Failure:** login, build, push or Lambda update failure. Never invokes the Lambda.
- **Replaces:** the build and push half of `schematic-process-aws.sh`.

### `cd-apk-aws` — build the AWS app

- **Trigger:** the same workflow run as `cd-app`, in parallel with it: a dispatch from `main` at first, then every merge. Never a branch.
- **Contract:** build with `API_BASE_URL=https://<cloudfront>/api` and the Cognito values from Terraform outputs. Sign with the AWS key. Set `versionCode` from an increasing number and put the commit in `versionName`. Upload the APK and its SHA-256 file to `s3://<deploy bucket>/android-pending/<commit>/`.
- **Must not:** write to `android/`, attach the APK to the workflow run or a GitHub Release, or print signing values.
- **Key:** Environment secrets `AWS_KEYSTORE_B64` and `AWS_KEYSTORE_PASSWORD` on `aws-apk-signing`. A merge reaches this job through `local-timetable-ci`, which must pass those secrets; a called workflow does not see them on its own. A hand start of `cd-app` reads them from the Environment.
- **Failure:** missing outputs, missing key or a failed upload. The server deploy carries on, because older apps work with a newer server.

### `cd-apk-publish` — release the AWS app

- **Trigger:** in the same run, after `cd-app`, `cd-smoke` and `cd-apk-aws` have all succeeded. It cannot be started on its own.
- **Order:** the server always ships first ([KDD-009](../../kdd/009-ci-cd.md), section 9).
- **Contract:** check the pending APK against its SHA-256 file, copy both from `android-pending/<commit>/` to `android/<commit>/`, then delete the pending copy. It does not rebuild or re-sign.
- **Failure:** a missing pending APK, a checksum mismatch or a failed copy. Nothing is offered for install.
- **If the server failed:** the APK stays pending. Re-running the failed jobs publishes it once the server passes. If it has expired by then, start a new run.
- **Install on a phone:** a small operator command, which reads only `android/`, creates a short-lived download link with the operator's own AWS login. For an emulator, download with the AWS CLI, check the SHA-256, then `adb install`.

### `build-local` — localhost web and emulator

- **Trigger:** merge to `main` after `ci-gate`, or dispatch on any branch.
- **Contract:** for the commit being built:
  - build the web `dist`, then push the server and screen images to GHCR, tagged with the full commit
  - build an APK with `API_BASE_URL=http://10.0.2.2:8080`, login off, its own application ID and login-return scheme, signed with the localhost key
  - last, upload one artifact named `localhost-<commit>` with the APK, its SHA-256 file and a `build.json` naming both images by digest. It exists only when every part worked, so it also marks the build as complete. It is kept for 30 days.
- **How it runs:** `.github/workflows/build-local.yml`. On `main`, `local-timetable-ci` calls it after `ci-gate`. On a branch, start it by hand; the branch must contain the workflow file.
- **App:** the `localhost` build type in `android/app/build.gradle.kts`. Its server address, empty login settings and login scheme are fixed there and ignore `local.properties`.
- **Key:** repository secrets `LOCALHOST_KEYSTORE_B64` and `LOCALHOST_KEYSTORE_PASSWORD`. There is no other copy. If they are lost, make a new key and uninstall the localhost app once.
- **Must not:** use an AWS role, the AWS signing key or any AWS Environment.
- **Failure:** any failed part fails the run, so the pull command never sees half a build.

### Pull command — `pnpm deploy:local`

- **Runs on:** the operator's machine. Needs Docker, `gh` signed in, and `adb` for the APK.
- **Usage:** `pnpm deploy:local --ref <branch>`; default `main`. `--no-emulator` skips the app. `--db-dir <folder>` uses another database.
- **Contract:** find the latest pushed commit of the branch and its `localhost-<commit>` artifact, accepting only one made from this repository at that commit. Check the download against its SHA-256 file. Pull both images by commit, start them with Compose using a small override file that replaces `build` with `image`, wait until the server passes the same `/board` request as `cd-smoke`, then install the matching APK on a running emulator. Print the commit deployed.
- **Failure:** if there is no successful build for that commit, stop, change nothing and say how to start one. Never fall back to an older build silently. If the server check fails, do not install the APK and say why; a 503 means no timetable is loaded.
- **Data:** uses the existing `db/` and `mca/` folders by default. A branch that changes the SQLite schema must be given a separate `db` folder.
- **Limits:** one version at a time, because ports 8080 and 8081 are shared.

### `cd-terraform-plan`

- **Values:** none are passed in. Settings are defaults in `variables.tf`, the budget email is read from Parameter Store, and anything AWS creates is a Terraform output ([KDD-009](../../kdd/009-ci-cd.md), section 5).
- **Trigger:** pull requests from this repository that change Terraform or these two workflows. Not forks or Dependabot. It is not part of `ci-gate`, so an AWS problem cannot block a merge.
- **How it runs:** `.github/workflows/terraform-plan.yml` and `.github/scripts/terraform-plan.sh`. When a plan fails, the log shows only the error titles; run `terraform plan` on your own machine for the rest.
- **Contract:** plan against state key `urt/local-timetable/aws/terraform.tfstate` with a role that cannot change resources. The job summary shows only action counts and resource types. Full output is not logged or uploaded.
- **Failure:** init, plan or credential failure. A plan with changes is not a failure.

### `cd-terraform-apply`

- **Trigger:** dispatch from `main`, with Environment approval.
- **Contract:** make a new plan, show the redacted summary, wait for approval, then apply. If the state or the planned changes differ from what was approved, stop. Uses the existing state key and lock.
- **How it runs:** `.github/workflows/terraform-apply.yml`. A plan file can hold private values and artifacts here are public, so it is not passed between jobs. The apply job plans again and compares a fingerprint of the state and the changes. Sensitive values are masked before the fingerprint is made, so a change to only the budget email between the two plans is not noticed.
- **No changes:** the run ends after the plan and asks for no approval.
- **Failure:** fails visibly. A lock left by a killed run is cleared by hand after checking that nothing is still running.
- **Replaces:** `pnpm terraform:aws` and `terraform:aws:auto`.

## Operations functions

All are dispatch only, from `main`. They run in `.github/workflows/ops-mca-sync.yml` and `.github/workflows/ops-schematic-invoke.yml`.

| Function | Contract | Replaces |
|----------|----------|----------|
| `ops-schematic-invoke` | Call the Lambda and wait, with a read timeout above its 900s limit. Optional MCA S3 address; default is the reception zip. Refuse if the function does not exist or a run is already active. The Lambda holds that lock in `artifacts/locks/schematic-redraw.json`. | `schematic-process:aws -- --invoke` |
| `ops-mca-sync` | Run `ingest-mca-from-s3.sh` through SSM against the reception zip and wait up to 7200s. Fail unless SSM reports Success. Fallback for when the Lambda path did not apply its files. | `mca-sync:aws` |

`ops-mca-sync` must poll SSM itself. The AWS CLI waiter used by today's script stops well before 7200s, so a long ingest can be reported as failed while it is still running.

The reception bucket already triggers the schematic Lambda when a new zip arrives. That path uses the same Lambda lock. A hand start is refused while the lock is held. An automatic start waits for the lock, then redraws.

A GitHub job that uploads a local MCA file is not needed. The live stack takes the reception zip through the Lambda, and `ops-mca-sync` reloads that same zip when the Lambda path did not apply its files. `mca-upload-aws.sh` stays on the laptop for a file that is already local.

## Identity and permissions

The roles are in `deploy/aws/terraform/github.tf`, named `urt-lt-github-<name>`. The Terraform output `github_role_arns` lists them.

| Role | May do | Trusted for |
|----------|--------|-------------|
| `plan` | Read state, the budget email and the settings of the resources being planned, not the files in the buckets | Pull requests in this repository, and `main` |
| `apply` | Manage the stack and state lock. It can change IAM roles, so approval is the real protection | `aws-terraform` |
| `deploy` | Read Terraform outputs, write FE bucket and `releases/`, invalidate CloudFront, SSM to the one instance, push the schematic image, update the Lambda | `aws-deploy` |
| `apk-build` | Read Terraform outputs, write `android-pending/*` in the deploy bucket | `aws-apk-signing` |
| `apk-publish` | Read and delete `android-pending/*`, write `android/*` in the deploy bucket | `aws-deploy` |
| `ops` | Read Terraform outputs, upload the ingest helper, SSM to the instance, invoke the Lambda. Sessions last up to 3 hours | `aws-deploy` |

Terraform state can contain sensitive values, so any role that reads it is not harmless just because it cannot change resources. `id-token: write` is granted per job, not per workflow.

`deploy` and `ops` run commands on the server as root, so they can read what is on it, including the Kafka keys. Only workflows on `main` can use them.

Apps expire after 7 days in `android-pending/` and 90 days in `android/`. If the published app has expired, run the build again.

## Scripts after 0.55

| Script | While building | After one successful replacement |
|--------|----------------|----------------------------------|
| `terraform-aws.sh` | Keep | Keep until GitHub has applied a real Terraform change |
| `rebuild-and-deploy-all-aws.sh` | Deleted | Deleted after the GitHub deploy succeeded |
| `schematic-process-aws.sh` | Deleted | Deleted after the GitHub schematic jobs succeeded |
| `mca-sync-aws.sh` | Deleted | Deleted after `ops-mca-sync` succeeded |
| `mca-upload-aws.sh` | Keep | Keep. There is no GitHub replacement |
| Local Compose scripts | Keep | Keep, for uncommitted work |
| `android/scripts/*` | Keep | Keep, for uncommitted work |
| Host helpers in `deploy/aws/` | Keep | Keep; the functions call them |
| `bootstrap-tf-backend.sh` | Keep | Keep; one-time setup, already run |

`scripts/README.md` changes as each path ships, not before.

## Build order

1. **CI gate.** Path detection, `ci-gate`, then require it on `main`. Done.
2. **CI gaps.** Terraform, schematic, metro-layout and server image checks. Done.
3. **Localhost outputs.** `build-local` and the pull command. Needs no AWS access, so it can run alongside step 4. Done.
4. **OIDC roles**, and the permissions and expiry for `android-pending/` and `android/`. Applied with the existing laptop script, because the apply function does not exist yet. Done.
5. **Terraform plan and apply.** Built. `terraform-aws.sh` goes after the first successful apply from GitHub.
6. **AWS web.** Built. A merge to `main` that passes `ci-gate` ships it. A hand start from `main` remains for recovery.
7. **AWS Android.** Built. `cd-apk-aws`, `cd-apk-publish` and the download-link command. The live key is backed up and stored. A signed live app has been published.
8. **Operations functions.** A hand start from `main` reloads the timetable or redraws the schematic. Both have succeeded once from GitHub. The one-redraw lock lives in the Lambda. `ops-mca-upload` is not built.
9. **Delete replaced scripts** and update `scripts/README.md`. The web, schematic and timetable scripts are gone. `terraform-aws.sh` stays until GitHub has applied a real Terraform change.

## Acceptance checks

- [ ] A pull request that breaks any needed check cannot merge; a documentation-only pull request can.
- [ ] A merge that changes web or server code reaches AWS without a laptop script.
- [ ] A manual run on a branch, then `pnpm deploy:local --ref <branch>`, runs that commit in Docker and on the emulator.
- [ ] The pull command stops without changes when no build exists.
- [ ] A branch workflow cannot assume an AWS deploy role or read the AWS signing key.
- [ ] When the AWS deploy or its check fails, the AWS APK stays pending and the download-link command does not offer it.
- [ ] When only the AWS APK build fails, the server deploy still completes.
- [ ] The APK build role cannot write to `android/`.
- [ ] The server check fails against a server without service-day mode.
- [ ] The AWS APK installs over the previous one, and is not downloadable without AWS access or a valid link.
- [ ] Both APKs can be installed together, and login returns to the AWS one.
- [ ] A Terraform pull request shows a redacted summary, and apply waits for approval.
- [ ] The schematic image is skipped when unchanged, on any runner.
- [ ] Existing local Compose commands still work.
- [ ] No long-lived AWS key is stored in GitHub.

## Open technical questions

None. The Lambda path and `ops-mca-sync` are enough. A hand upload of a local MCA file stays a laptop script.

## Not in this release

- New AWS environments, or changes to the shape of the stack.
- Login checks inside the server. Port 8080 is closed to the internet instead (KDD-007).
- Play Store release.
- Android instrumented tests.
- live-sched tests; that package is a proof of concept.
- Rewriting host helpers.
- Security scanning beyond GitHub secret scanning, Dependabot, Snyk and Sonar.
