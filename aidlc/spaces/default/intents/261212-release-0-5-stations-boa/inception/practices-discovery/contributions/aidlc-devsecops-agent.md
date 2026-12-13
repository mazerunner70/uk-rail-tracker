**Collaborator:** aidlc-devsecops-agent

## Contribution

Lens: lint/format, SAST/DAST, secret and dependency scanning, supply chain, and Release 0.5 security posture. I read the lead draft and the code and config named in the brief. I ran nothing; the shell was blocked. The draft is accurate and honest on tooling (it states that no controls exist). Its main gap is that it does not record the live security posture, and its one security sentence ("An ignore-file is not a scanner") has no rule behind it.

### 1. Controls that exist vs. controls that are only aspired to

| Control | Status | Evidence |
|---|---|---|
| TypeScript `strict`, Kotlin compile | **Exists** (the only static gate) | `tsconfig.json`; Gradle |
| Android unit tests in CI | **Exists** (the only CI) | `.github/workflows/local-timetable-android.yml` |
| Secrets kept out of git by ignore rules (`**/.env`, `*.tfvars`, `*.tfstate`, `.terraform/`, CIF dumps) | **Exists, ignore-file only** | `.gitignore`. `local.properties` was not visible in the root `.gitignore` I read; confirm it is covered by an Android-level ignore. |
| Remote Terraform state with `encrypt = true` and a DynamoDB lock | **Exists** | `versions.tf` |
| Cognito pool: admin-create-only, 12-char password policy, `prevent_user_existence_errors`, PKCE code flow, no client secret | **Exists** | `cognito.tf` |
| API Gateway JWT authorizer on `ANY /api/{proxy+}` | **Exists** (aud = SPA client id, issuer = pool) | `apigateway.tf` |
| EC2 IMDSv2 required, encrypted root volume, no SSH (SSM only), private S3 buckets with public-access blocks | **Exists** | `ec2.tf`, `network.tf`, `s3.tf` |
| Lint/format (ESLint, Prettier, Biome, ktlint, detekt, `.editorconfig`) | **Absent** | Draft is correct. `senior-typescript.mdc` is prose, not enforced. |
| SAST (CodeQL, Semgrep, SonarQube) | **Absent** | No config found. A SonarQube MCP namespace exists in the Cursor session but is not wired to the repo (no `sonar.projectKey` evidence). |
| Secret scanning (gitleaks, pre-commit, push protection) | **Absent / unconfirmed** | Nothing in the repo. GitHub-side push protection might be on; unverified. |
| Dependency scanning (Dependabot, `pnpm audit`, `pip-audit`, Gradle) | **Unconfirmed** | The commit `fix depdency alert` suggests GitHub alerts are on. There is no `dependabot.yml` in what I saw. |
| IaC scanning (`terraform validate`, tflint, Checkov) | **Absent** | Hand-run `terraform` only. |
| Container image scanning or pinning | **Absent** | `node:22-bookworm-slim` and `nginx:1.27-alpine` are tag-pinned, not digest-pinned. |
| DAST | **Absent** | Nothing to run against in CI. The draft's `Deployment` text is silent, and baseline `team.md` still says to add one "now". |
| Rate limiting, request size limits, WAF | **Absent** | `readJsonBody` has no size cap. API Gateway has no throttle config and CloudFront has no WAF. |

### 2. Release 0.5 security posture (not in the draft)

These are facts the practices doc should record so later stages do not assume controls that are not there.

1. **The Node server has no authentication, no CORS handling, no authorization, and no JWT verification.** `httpServer.ts` routes `/load`, `/network`, `/network-map`, `/pair`, `/board`, `/service` with no auth check. Yet `variables.tf` and `network.tf` describe "Origin lock is Cognito JWT (Gateway + Node)", and `docs/aws-deployment-plan.md` §3 claims Node verifies the JWT. **That claim is false.** The code-quality assessment already records this drift.
2. **The origin is directly reachable.** `open_api_to_internet` defaults to `true`, so the security group allows TCP 8080 from `0.0.0.0/0`, and `run-server.sh` binds `0.0.0.0` on an Elastic IP. The API Gateway integration targets `http://<EIP>:8080`. Anyone who knows or scans the IP can call every route and bypass the Cognito authorizer entirely. The JWT authorizer is therefore not an access control on the origin. It protects only the `/api/*` path through the gateway.
3. **`POST /load` is the highest-impact exposure.** It replaces the whole SQLite file and starts an expensive load with no auth, no caller check and no idempotency guard. Reachable directly on the origin, it is an unauthenticated denial-of-service and data-integrity lever. Locally (compose ports 8080 and 8081 published on all host interfaces) any LAN host can call it as well. `GET /load` leaks progress.
4. **Gateway CORS is `allow_origins = ["*"]` with `authorization` allowed.** Bearer tokens are not cookie-based, so the risk is moderate. It should still be restricted to the CloudFront origin for 0.5.
5. **`/pair` and `/board` have no input validation or size limit.** `readJsonBody` buffers unbounded input and throws a 500 on bad JSON, and the error handler returns `err.message` to the client. `/board` takes `crs` unnormalised. SQL access should be confirmed to be parameterised in `trainViews.ts` / the repositories; I did not verify that. Release 0.5 adds station-keyed inputs, so this is where injection and information-leak checks belong.
6. **Token handling in the clients.**
   - Web (`fe/src/cognitoAuth.ts`) keeps access and ID tokens in `sessionStorage`. That is acceptable for a Cognito SPA, but it means an XSS flaw exposes the tokens. There is no Content-Security-Policy in `fe/nginx.conf`, and no security headers at all.
   - Android (`CognitoAuthManager.kt`) stores the ID token and PKCE verifier in plain `SharedPreferences` (`urt_lt_cognito`), not Keystore-backed `EncryptedSharedPreferences`, and the manifest sets `allowBackup="true"` and `usesCleartextTraffic="true"` for the whole app. The backup rules exclude only `domain="root"`, which does not clearly cover the `sharedpref` domain. Whether the token file is excluded from cloud backup needs confirming. The cleartext allowance exists for the `http://10.0.2.2:8080` emulator base URL but applies to release builds too, and `isMinifyEnabled = false` for release.
   - The nginx `/api/` proxy forwards `Authorization`; the local path has no authentication at all. Auth is off in local mode by design.
7. **The 55 MB `stations.xml` asset** (about 54.7 MB per the code KB). I could not find `stations.xml` under `apps/` by glob. The Android asset is copied at build time (`copyStationsAsset`, a silent no-op if the source is missing), so the committed provenance and licence are unclear. Supply-chain gaps: it has no checksum, no recorded source or licence, no generator and no version contract (`STATIONS_ASSET_VERSION` is a manual int). It is parsed as XML on a device, so the parser should be hardened against external entities (DTD and XXE off) and bounded in memory, because the loader reads the whole file into one `ByteArray`. Treat the three station copies as an integrity-checked artefact: record the source and a hash, and fail the build when the copy is missing.
8. **Secrets handling.** The workspace-root `.env` is loaded by compose (`env_file` with `required: false`) and by `run-server.sh` (`--env-file`). It carries Kafka consumer key and secret. The compose file passes them through `environment:` as well, so they appear in `docker inspect` and process listings on the host. That is acceptable for single-user local use. On EC2 they should come from SSM Parameter Store or Secrets Manager, not a hand-copied env file. Terraform state holds sensitive values, is encrypted in S3, but the repo carries a local `.terraform/terraform.tfstate` pointer, which is gitignored and fine.
9. **Supply chain.**
   - The server Dockerfile runs `npm install`, not `npm ci`, and not pnpm, although pnpm 10.12.1 is declared. `package-lock.json` and `pnpm-lock.yaml` both exist, so the built dependency tree is not guaranteed to match the reviewed lockfile.
   - `layout/requirements.txt` is installed with pip. I did not check whether it is hash-pinned; it very likely is not.
   - `server/pnpm-workspace.yaml` has unresolved `allowBuilds` placeholders, so the lifecycle-script policy is undefined.
   - The GitHub Action is pinned by major tag (`@v4`, `setup-android@v4`), not by commit SHA. The workflow declares no `permissions:` block, so `GITHUB_TOKEN` takes the repository default.
   - Terraform providers are locked (`.terraform.lock.hcl`, aws `~> 5.0`).
10. **Repo hygiene.** Committed `__pycache__/*.pyc` under `server/lambda/schematic_process/` ships compiled bytecode into the Lambda package and should be removed and ignored. `.gitignore` also lacks `__pycache__/`, `*.pyc`, `.venv`, and `local.properties` entries that I could see in the root file.

### 3. Proposed wording for the draft

**Deployment** (add):

> Release 0.5 is shipped to AWS by hand. The Node server does not verify a JWT and does not check the caller; the API Gateway Cognito authorizer is the only authentication and it only protects `/api/*`. The EC2 origin on TCP 8080 is open to `0.0.0.0/0` by default (`open_api_to_internet = true`), so the origin can be called without a token. Until the origin is locked down, treat `POST /load`, `/board`, and `/pair` as publicly callable on the AWS stack. Locally, compose publishes 8080 and 8081 with no authentication. No scanning of dependencies, containers, Terraform, or code runs anywhere. No CD or promotion gate exists.

**Code Style** (replace the last two paragraphs' security lines):

> Secrets stay in the gitignored workspace-root `.env`, Android `local.properties`, and untracked `*.tfvars`. We never hardcode Kafka or Darwin keys and never commit CIF dumps. An ignore-file is not a scanner: no secret, dependency, IaC, image, or SAST scanner is configured today. These are named gaps, not mandates. The only enforced style gates are TypeScript `strict`, the Kotlin compile, and the Android CI unit tests.

**Mandated / Forbidden** (candidates for the interview, not for silent adoption):

- Mandated: ALWAYS use `npm ci` or `pnpm install --frozen-lockfile` against one committed lockfile in Docker builds. (This is aspirational today; the Dockerfile violates it. Mark it as a target and not as observed practice, or fix it in 0.5.)
- Mandated: ALWAYS restrict `open_api_to_internet` or add origin authentication before relying on the JWT as an access control. (Capture as a Release 0.5 constraint for the architect, not a standing rule.)
- Forbidden: NEVER commit `.env`, `*.tfvars`, `*.tfstate`, `local.properties`, or bytecode (`__pycache__`, `*.pyc`). The draft covers `.env`-style secrets but should add these explicit paths.
- Do **not** add the phrase "JWT is the origin lock" or "Node verifies the token" anywhere; it is untrue.

### 4. Interview questions I recommend adding

1. Should Release 0.5 close the origin (security-group source limited to API Gateway, a shared-secret header, or JWT verification in Node), or is the open origin an accepted risk for a single-user personal tool?
2. Is `POST /load` meant to be reachable on AWS at all? Should it be a local/SSM-only operation?
3. Should a minimal, free CI security baseline be added (Dependabot, secret scanning via GitHub, `pnpm audit` and `terraform validate` in a workflow, workflow `permissions: contents: read`)? Or stay explicitly manual for 0.5?
4. Should the Android release build drop `usesCleartextTraffic` (debug/emulator only via a network security config) and move tokens to Keystore-backed storage and exclude them from backup?
5. What is the source and licence of `stations.xml`, and should the 0.5 change add a hash or contract test?

## Positions

- AGREE: Draft Code Style statement that there is no ESLint, Prettier, Biome, detekt, ktlint or `.editorconfig`, and that `strict` plus the Kotlin compile are the only style gates.
- AGREE: Draft Deployment statement that the Android workflow is the only CI and that nothing runs server tests, web tests, `tsc`, pytest, or Terraform validation.
- AGREE: Draft's "An ignore-file is not a scanner", and its refusal to invent a coverage gate, linter, or scanner as a mandate.
- AGREE: Existing Forbidden rule on hardcoded Kafka/Darwin keys and committed CIF dumps, and the `rm -rf` absolute-path rule.
- OBJECT: The Deployment section omits the security posture: the Node server has no auth, the origin on :8080 is open to `0.0.0.0/0` by default so the Cognito JWT authorizer can be bypassed, and `POST /load` is unauthenticated. Record this plainly (wording in §3).
- OBJECT: The "Secrets stay in the gitignored workspace-root `.env` and Android `local.properties`" line is incomplete and unverified. Terraform `*.tfvars`/state and other paths exist, and I did not confirm that `local.properties` is covered by a root `.gitignore` entry.
- OBJECT: The Deployment text lists the AWS stack and "no automated deploy" but never says there is no dependency, container, IaC, or secret scanning there; add the named gaps so no later stage assumes they exist.
- OBJECT: The draft's evidence note that dependency alerts are "unconfirmed" is correct, but `team-practices.md` states nothing about it. Add "GitHub dependency alerts may be enabled; unverified" or drop the implication.
- OBJECT: Any draft or baseline wording that implies a JWT-checked origin (including `docs/aws-deployment-plan.md` §3 and Terraform descriptions) should be listed as a known-false claim, not carried into the practices.
- OBJECT: Do not promote `npm ci` / lockfile discipline, origin locking, or scanner adoption to Mandated rules until the interview decides them; they are targets the repo does not meet today.
