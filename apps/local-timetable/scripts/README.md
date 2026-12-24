# local-timetable scripts

Run from `apps/local-timetable` via the `pnpm` scripts in `package.json`, or call the shell files directly.

GitHub ships the live AWS stack. Laptop AWS scripts remain only where a GitHub replacement has not yet succeeded, or where no GitHub replacement exists.

## When to use what

### Local Docker Compose (day-to-day dev)

| Script / pnpm | Use when |
| --- | --- |
| `pnpm rebuild-server` | Only the Node server image changed; rebuild that service. |
| `pnpm start-server` | Start/restart the server container without rebuilding. |
| `pnpm rebuild-and-start-server` | Rebuild server image and start it. |
| `pnpm rebuild-and-deploy-all` (alias: `rebuild-and-deploy`) | Full local stack: FE build + rebuild/start db, server, screen. |
| `pnpm deploy:local` | Run a build made by GitHub, without building anything here: `pnpm deploy:local --ref <branch>` (default `main`). Starts db, server and screen, checks the server, then installs the app on a running emulator. `--no-emulator` skips the app; `--db-dir <folder>` uses a separate database, for a branch that changes its structure. Needs `gh`, `jq` and Docker. |
| `pnpm mca-load` | Reload the newest MCA in the local folder. The server also loads that file when it starts. |
| `pnpm logs:server` | Tail server container logs. |
| `show-service.sh` | Debug one `service_guid` against a local `timetable.sqlite` (not wired in package.json). |

`_compose.sh` is shared helpers — do not run it directly.

### AWS — GitHub

Start these from `main`. A merge to `main` that passes `ci-gate` already ships the live web screen, server and schematic image.

| Need | GitHub route |
| --- | --- |
| Ship the live web screen, server and schematic image | Merge to `main`, or start **cd-app** from `main` for recovery |
| Change the AWS setup | Start **cd-terraform-apply** from `main`, read the plan summary, then approve |
| Reload the timetable from the reception zip | Start **ops-mca-sync** from `main` |
| Redraw the schematic from the reception zip | Start **ops-schematic-invoke** from `main`. One redraw at a time. A run can take about 15 minutes |
| Install the live phone app | `pnpm apk-link:aws`. Uses your own AWS login |

The reception bucket already starts the schematic Lambda when a new zip arrives. Use the two operations jobs when that automatic path needs help.

### AWS — laptop scripts that stay

| Script / pnpm | Use when |
| --- | --- |
| `pnpm terraform:aws` | Change the AWS stack from this machine until GitHub has applied a real Terraform change once |
| `pnpm terraform:aws:auto` | Same with `-auto-approve` |
| `pnpm mca-upload:aws` | Push a **local** MCA file to the MCA bucket and SSM-ingest on EC2. For a file you already have |
| `pnpm apk-link:aws` | Print a short-lived download link for a published live app. Pass a commit to choose one; otherwise the newest published app |

One-time / rare: `deploy/aws/bootstrap-tf-backend.sh` (remote state bucket) lives under `deploy/aws/`, not here.

## Typical sequences

**Routine code change (FE / server / schematic Python)**

- Merge to `main`. GitHub ships the live stack after `ci-gate`.

**Reload or redraw by hand**

- Start **ops-mca-sync** or **ops-schematic-invoke** from `main`.

**AWS setup change**

- Prefer **cd-terraform-apply** from `main`. Until that job has applied a real change once, `pnpm terraform:aws` remains.

**Only local compose**

- `pnpm rebuild-and-deploy-all`
