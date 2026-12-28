# CI/CD Assessment: `apps/local-timetable`

## Executive Summary

The CI/CD implementation for `apps/local-timetable` is **exceptionally well-crafted, compact, and efficient**. Across **7 GitHub Actions workflows (973 lines)** and **16 shell scripts (838 lines)**—a total of **1,811 lines**—it delivers full-stack CI (Node/TypeScript, React/Vite, Android/Gradle, Python/PuLP/HiGHS, Docker, Terraform, SonarQube), dual-target CD (local GHCR/APK artifacts + AWS EC2/S3/CloudFront/ECR/Lambda/APK), and operational workflows.

Its defining strength is **discipline**: rather than sprawling YAML, business logic is extracted into small, unit-tested Bash scripts, and expensive jobs are gated behind path-based change detection, single-gate branch protection, and content-hashed image builds.

---

## 1. Compactness & Structure

| Layer | Files | Total Lines | Notable Pattern |
| :--- | :--- | :--- | :--- |
| **Workflows** (`.github/workflows/`) | 7 `.yml` files | 973 | Orchestration only; minimal inline shell |
| **Scripts** (`.github/scripts/`) | 14 operational + 2 test `.sh` files | 838 | Average ~52 lines/script; testable locally |
| **Total** | **23 files** | **1,811** | Full CI + Dual CD + Ops in <2k lines |

Key structural choices that keep it compact:
- **Script extraction**: Complex logic (change detection, gate evaluation, web config injection, SSM remote deployment, schematic hashing, smoke testing) lives in `.github/scripts/*.sh` instead of multi-line YAML `run:` blocks.
- **Self-testing CI/CD**: `test-ci-scripts.sh` (82 lines) and `test-cd-scripts.sh` (138 lines) run at the very start of `ci-changes` on every run, catching regressions in CI/CD logic before any build runs.
- **Reusable workflows (`workflow_call`)**: `local-timetable-ci.yml` orchestrates `build-local.yml` and `aws-deploy.yml` via `workflow_call`, while both remain independently triggerable via `workflow_dispatch` for recovery or ad-hoc builds.
- **Single branch-protection gate (`ci-gate`)**: One `ci-gate` job aggregates all conditional job results (`ci-gate.sh`), so GitHub branch rules only need to require a single check rather than managing dynamic matrix/conditional check statuses.

---

## 2. Efficiency & Cost/Time Optimization

### A. Path-Based Change Detection (`ci-changes`)
- `ci-changes.sh` inspects `git diff --name-only` (against `HEAD^1` on PRs, or `github.event.before` on `main` pushes, falling back to `--all` if history is unavailable).
- Only affected components (`server`, `web`, `contract`, `android`, `metro_layout`, `schematic`, `terraform`, `image_server`) run on PRs.
- **Smart SonarQube reuse**: `ci-sonar` downloads `coverage-server` and `coverage-web` artifacts produced by `ci-server` and `ci-web` instead of re-running tests.

### B. Concurrency & Cancellation
- `local-timetable-ci.yml` uses `cancel-in-progress: ${{ github.event_name == 'pull_request' }}`, immediately cancelling superseded PR runs while never cancelling `main` pushes.
- `aws-deploy.yml` uses `group: cd-app` with `cancel-in-progress: false` to serialize production deployments safely.

### C. Caching & Artifact Discipline
- **pnpm**: `actions/setup-node` with `cache: pnpm` and package-specific `cache-dependency-path` (`server`, `fe`, `contract`).
- **Gradle**: `actions/setup-java` with `cache: gradle` and `apps/local-timetable/android/**/*.gradle*`.
- **SonarQube**: `actions/cache` on `~/.sonar/cache`.
- **Short-lived coverage artifacts**: `retention-days: 1` on `coverage-server` and `coverage-web` avoids unnecessary storage bloat.

### D. Content-Addressed & Parallel CD (`aws-deploy.yml`)
- **Conditional ECR/Lambda rebuild**: `cd-schematic-image.sh` hashes schematic inputs (`schematic-hash.sh`) and skips the expensive `arm64` QEMU Docker build unless inputs changed or `force_schematic` is set.
- **Parallel APK signing**: `cd-apk-aws` builds and stages the signed APK in parallel with `cd-schematic-image` + `cd-app`, holding it pending until `cd-smoke` passes, then publishing via `cd-apk-publish`.

---

## 3. Security & Reliability Highlights

- **SHA-pinned actions**: Every third-party action (`actions/checkout`, `setup-node`, `setup-java`, `setup-python`, `setup-terraform`, `configure-aws-credentials`, `sonarqube-scan-action`, etc.) is pinned to a full 40-character commit SHA with a version comment.
- **Least-privilege permissions**: Workflows default to `contents: read`, elevating `id-token: write` (AWS OIDC) or `packages: write` (GHCR) only on the specific jobs that need them.
- **Fork/Dependabot safety**: `SONAR` is disabled for fork PRs and `dependabot[bot]` so `SONAR_TOKEN` is never exposed or expected where unavailable.
- **Strict input validation**: `aws-deploy.yml` validates Terraform outputs for non-null/non-empty values and regex-checks `deploy_bucket` and `key` before constructing SSM commands.
- **Ephemeral keystores**: Base64-decoded Android keystores are written to `$RUNNER_TEMP` and explicitly `rm -f` deleted immediately after the Gradle build.

---

## 4. Minor Observations & Opportunities

1. **Duplicate `pnpm` + `setup-node` + `checkout` boilerplate**: `server`, `web`, `contract`, and `metro_layout` in `local-timetable-ci.yml` repeat the same 10-line setup sequence. A small composite action (`.github/actions/setup-pnpm-node`) could trim ~30 lines of YAML, though the current explicitness is also very readable.
2. **Python dependency caching**: `ci-metro-layout` and `ci-schematic` create fresh virtualenvs and `pip install` on every run without `actions/cache` for pip wheels. Adding `cache: 'pip'` to `actions/setup-python` would shave a few seconds off those jobs.
3. **Terraform `init` in CD**: `cd-schematic-image`, `cd-app`, and `cd-apk-aws` each run `terraform init` independently to read outputs. This is fast and clean for isolation, though passing outputs from a single `tf-outputs` job is an alternative if `terraform init` time ever grows.

---

## Verdict

**Grade: A / Production-Grade.**  
For a multi-language monorepo (`Node/TS`, `React`, `Android/Gradle`, `Python`, `Terraform`, `Docker`), keeping the entire CI/CD + Ops surface under **1,811 lines**—with **unit-tested shell scripts**, **SHA-pinned actions**, **OIDC auth**, **path-based PR filtering**, and **smoke-gated atomic publishing**—is about as compact and efficient as GitHub Actions gets.
