---
id: KDD-009
title: CI/CD for the local timetable - four outputs from GitHub Actions
type: Architecture decision
status: proposed
date: 2026-12-23
app: local-timetable
related:
  - docs/kdd/007-aws-deployment.md
  - docs/kdd/008-board-contract.md
  - docs/impl/v0.55/README.md
source_of_truth:
  - .github/workflows/
  - apps/local-timetable/deploy/aws/terraform/
  - apps/local-timetable/compose.yaml
---

# KDD-009 — CI/CD for the local timetable: four outputs from GitHub Actions

How changes to `apps/local-timetable` are checked, built and delivered. This document holds the decisions. The function contracts and build order are in the [Release 0.55 build plan](../impl/v0.55/README.md). Release scope and Epics are in Confluence: [Release 0.55 — CI/CD](https://mazer92.atlassian.net/wiki/spaces/URT/pages/8060930).

## Glossary

| Term | Meaning |
|------|---------|
| **Function** | A named GitHub Actions job with a trigger, inputs and a pass/fail contract, e.g. `cd-app` |
| **Output** | One of the four things a build delivers: AWS web, AWS Android, localhost web, localhost emulator |
| **Pull command** | `pnpm deploy:local`, run on the operator's machine to fetch and start a build made by GitHub |
| **Pending / published** | A pending AWS APK is built but not offered for install. Publishing moves it to the install folder once the server it needs is live |
| **Gate job** | The one CI job that branch rules require; it passes only if every check that was needed passed |
| **Environment** | A GitHub feature that holds secrets and approval rules for a job, and limits which branches may use it |
| **OIDC role** | An AWS IAM role GitHub assumes with a short-lived token, so no AWS key is stored in GitHub |
| **Laptop AWS script** | A script under `apps/local-timetable/scripts/` that deploys to AWS from the operator's machine |
| **Host helper** | A script under `apps/local-timetable/deploy/aws/` that runs on the EC2 instance |
| **GHCR** | GitHub Container Registry, where the localhost images are stored |
| **Redraw lock** | `artifacts/locks/schematic-redraw.json` in the MCA bucket. The schematic Lambda holds it so only one redraw runs at a time |

## Status

**Proposed** · 2026-12-23. The checks in section 8, the localhost outputs, Terraform plan and apply, and the AWS web deploy are built. The AWS Android output is built, and a signed live app has been published. The operations functions have succeeded once from GitHub. [KDD-007](007-aws-deployment.md) still decides what the AWS stack is; this document decides how changes reach it.

## Context

- Tests already run in GitHub Actions. Deployment does not: it depends on laptop scripts, local AWS credentials and a hash file that exists on one machine.
- The Android APK is built only on the operator's machine.
- The repository is **public**. Job logs, job summaries, artifacts and packages must be treated as readable by strangers.
- There is one operator and one AWS stack. There is no dev, staging or prod split, and this decision does not add one.

## Decision

After a deploy or a restart, the server loads the timetable by itself. On AWS, `run-server.sh` first copies the latest reception zip onto `/mca`. The load uses the newest MCA in that folder and is not locked to today's date. `GET /load` includes `timetableDate`. The website and the phone show progress and that date, and they do not start the load. `POST /load` remains for a recovery reload. After that boot load, or when the existing SQLite file is already current, the Kafka overlay resumes on the open timetable file.

### 1. Four outputs

| Output | GitHub builds | Stored in | Deployed by |
|--------|---------------|-----------|-------------|
| **AWS web** | Web files and server release | FE and deploy S3 buckets | GitHub |
| **AWS Android** | APK for CloudFront, Cognito login on | Private deploy S3 bucket: `android-pending/<commit>/`, then `android/<commit>/` once published | Operator installs it |
| **Localhost web** | Server and screen images | GHCR, tagged by commit | Pull command |
| **Localhost emulator** | APK for `http://10.0.2.2:8080`, login off | GitHub Actions artifact | Pull command |

```mermaid
flowchart LR
  Merge["Merge to main"] --> BuildAll["Build all four outputs in parallel"]
  Branch["Manual run on a branch"] --> BuildLocal["Build localhost outputs"]
  BuildAll --> Aws["AWS stack"]
  BuildAll --> Pending["Private S3 bucket: pending AWS APK"]
  Pending --> Publish["Publish AWS APK"]
  Aws -->|"server checked"| Publish
  Publish --> Bucket["Private S3 bucket: published AWS APK"]
  BuildAll --> Store["GHCR images and local APK artifact"]
  BuildLocal --> Store
  Store -->|"pnpm deploy:local"| Machine["Docker and emulator"]
  Bucket -->|"short-lived link"| Phone["Phone"]
```

In text: a merge to `main` builds all four outputs in parallel. A manual run on a branch builds only the two localhost outputs. GitHub deploys AWS web and checks the server while the AWS APK waits as pending, then publishes the APK. The operator's machine pulls the localhost outputs, and the phone installs the AWS APK from a short-lived link.

### 2. Triggers

- **Merge to `main`** builds all four outputs once CI passes. The AWS APK is built alongside the AWS deploy and published only if that deploy succeeds (section 9).
- **AWS web started as a manual deploy.** After one successful run it deploys on every merge to `main` that passes `ci-gate`. A hand start from `main` remains for recovery. The AWS APK build is not switched on yet. Until it is, a merge deploys the web screen and server only.
- **A manual run on a branch** never deploys to AWS and never builds the AWS APK.
- **Terraform apply** is always started by hand and needs Environment approval.

### 3. Localhost uses a pull command

GitHub-hosted runners cannot reach the operator's machine. The pull command fetches a finished build and starts it with Compose, so the script stays thin: Compose defines the stack and CI does the building.

The existing local scripts stay. They build from the working tree, which is still the way to run uncommitted work.

### 4. Named functions, not wrapped scripts

| Option | Verdict |
|--------|---------|
| Run the laptop scripts from a workflow | No. They assume a local hash file, interactive Terraform and laptop tool versions. |
| Copy each script unchanged into a workflow | Only as a short step while a contract is being written. |
| Named functions with the same observable result | **Yes.** Each owns its trigger, credentials, inputs and failure behaviour. |

Laptop AWS scripts remain as a fallback until their replacement has succeeded once, then they are deleted. The live web, schematic and timetable laptop scripts are gone. `terraform-aws.sh` stays until GitHub has applied a real Terraform change. `mca-upload-aws.sh` stays because there is no GitHub replacement.

The one-redraw lock lives in the schematic Lambda, as `artifacts/locks/schematic-redraw.json` in the MCA bucket. Reserved concurrency is not used: this account's Lambda ceiling cannot reserve a slot.

GitHub recovery for the live timetable uses the reception zip. A new zip starts the schematic Lambda. A hand start from `main` can redraw from that zip, or reload it with `ops-mca-sync` when the Lambda path did not apply its files. There is no GitHub job to upload a local MCA file. `mca-upload-aws.sh` stays for a file that is already on the laptop.

### 5. Identity

- GitHub assumes AWS roles through OIDC. No long-lived AWS key is stored in GitHub.
- Trust is limited to this repository, and to the specific Environment or branch each role needs. Trusting the whole repository would let any branch workflow assume a deploy role.
- Plan, apply, app deploy, schematic push and operations use separate least-privilege permissions.
- Kafka and Darwin keys stay on the EC2 instance and never enter GitHub.
- Terraform needs no values from GitHub. Choices are defaults in code, and anything AWS creates is an output. The only private value, the budget email, is in Parameter Store, so a laptop and GitHub read the same one.

### 6. APK storage and signing

- The **AWS APK** goes to the existing deploy bucket, which blocks all public access. It is never published as an Actions artifact or GitHub Release, because this repository is public.
- The **localhost APK** is an Actions artifact. It holds no login configuration and points only at the emulator's host address.
- Neither APK contains a secret. The CloudFront address and Cognito client ID are already visible to anyone who loads the website; Cognito login protects the data.
- **The signing key is the sensitive item.** Someone holding it could produce an update the phone would accept.
  - The AWS key lives in an Environment that only `main` can use, with an offline backup. Losing it means uninstalling the app before a new version can be installed.
  - The localhost key is a different key, so branch builds never touch the AWS one.
- Each AWS APK has a SHA-256 checksum beside it. This catches a corrupt download; the signature is what proves origin.
- The localhost APK has its own application ID and its own login-return scheme, so both apps can be installed together without competing for the same link.

### 7. Public repository rules

- Pull requests show a **redacted** Terraform summary: action counts and resource types. The full plan is never written to logs, summaries or artifacts.
- Pull requests from forks get no AWS credentials and no secrets.
- Localhost images are treated as public. They contain no `.env`, database or timetable data.

### 8. One required check

Path-limited workflows that are skipped leave a required check pending, which blocks the merge. A single gate job therefore always runs, decides which checks the change needs, and passes only when they pass. Branch rules require only that job.

### 9. Server before app

The server and the app share a contract that may only grow ([KDD-008](008-board-contract.md)). An older app therefore works with a newer server. A newer app with an older server is **unsupported**, because the server may not know the parameters the app sends.

- The server deploy and the AWS APK build run in parallel. The finished APK is stored as **pending**, in a private folder the install command never reads.
- The APK is **published** only after the same commit's server has been deployed and has passed its checks. If the deploy or a check fails, it stays pending and expires.
- If only the APK build fails, the server stays live, because older apps work with it.
- The job that holds the signing key can write only pending APKs. A separate job publishes, so building an app is never enough to release it.
- A pending APK is never kept as an Actions artifact, because this repository is public.
- The checks include a board request in service-day mode, so a server that only knows the old answer fails.
- On localhost, the pull command starts and checks the server before it installs the APK. Both come from one commit.
- If the server is taken back to older behaviour, the phone needs the APK built from that same change. An app already installed is not rolled back by the server.

## Consequences

**Positive**

- A merge ships without laptop credentials or a remembered order of scripts.
- Any pushed branch can be run locally from a build made by GitHub.
- The APK on the phone can be traced to a commit.

**Trade-offs**

- Localhost needs one command after the build finishes; it does not update by itself.
- Only one local version runs at a time, because ports are shared.
- Branches that change the database schema need their own `db` folder, or they can damage the main local database.
- There is a signing key to back up.
- A failed AWS deploy also holds back the AWS APK, even when the app itself is fine.
- Some APKs are built and never published.
- The AWS APK needs a small Terraform change: separate permissions for `android-pending/` and `android/`, and expiry for both.

## Alternatives considered

| Option | Why not |
|--------|---------|
| Self-hosted runner on the operator's machine | GitHub advises against this for public repositories: a pull request could run code on the machine. Reconsider if the repository becomes private. |
| AWS APK as an Actions artifact or GitHub Release | Downloadable by others while the repository is public. |
| Build the AWS APK only after the server checks pass | Same safety, but the app waits for the whole deploy and a broken build shows up late. |
| AWS APK in the FE bucket behind CloudFront | The static site is served without login, so the APK would be public. |
| Play Store internal testing | Needs a developer account and release process. Outside Release 0.55. |
| Automatic Terraform apply on merge | Higher risk than an app deploy, on a stack with no second environment. |

## References

- [Release 0.55 build plan](../impl/v0.55/README.md)
- [KDD-007 — AWS deployment](007-aws-deployment.md)
- [Local timetable scripts](../../apps/local-timetable/scripts/README.md)
