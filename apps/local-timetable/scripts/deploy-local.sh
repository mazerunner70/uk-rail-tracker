#!/usr/bin/env bash
# Run a build made by GitHub on this machine: web in Docker, app on a running emulator.
#
#   pnpm deploy:local                      latest commit of main
#   pnpm deploy:local --ref <branch>       latest pushed commit of a branch
#   pnpm deploy:local --no-emulator        web only
#   pnpm deploy:local --db-dir <folder>    use another database folder (default ./db)
#
# Nothing on this machine changes until the build has been found, checked and downloaded.
# Contract: docs/impl/v0.55/README.md.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=_compose.sh
source "${DIR}/_compose.sh"

REPO="mazerunner70/uk-rail-tracker"
APP_ID="com.ukrailtracker.localtimetable.localhost"
ACTIVITY="${APP_ID}/com.ukrailtracker.localtimetable.MainActivity"
BOARD_URL="http://localhost:8080/board?crs=BHM&mode=departures&limit=1"
CHECK_SECONDS="${CHECK_SECONDS:-90}"

REF="main"
EMULATOR=1
DB_DIR="${ROOT}/db"

fail() {
  echo "deploy:local: $1" >&2
  exit 1
}

usage() { sed -n '2,10s/^# \{0,1\}//p' "${BASH_SOURCE[0]}"; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --) shift ;;
    --ref) REF="${2:?--ref needs a branch}"; shift 2 ;;
    --db-dir) DB_DIR="${2:?--db-dir needs a folder}"; shift 2 ;;
    --no-emulator) EMULATOR=0; shift ;;
    -h | --help) usage; exit 0 ;;
    *) usage >&2; fail "unknown option: $1" ;;
  esac
done

for tool in docker gh jq curl; do
  command -v "$tool" >/dev/null || fail "missing required command: $tool"
done
[[ -d "$DB_DIR" ]] || fail "database folder not found: $DB_DIR"
DB_DIR="$(cd "$DB_DIR" && pwd)"

# --- the app needs a running emulator; a connected phone is never used ---
SERIAL=""
if ((EMULATOR)); then
  command -v adb >/dev/null || fail "missing required command: adb (or use --no-emulator)"
  SERIAL="$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" { print $1; exit }')"
  [[ -n "$SERIAL" ]] || fail "no emulator is running. Start one, or use --no-emulator."
fi

# --- find the build for exactly this commit ---
SHA="$(gh api "repos/${REPO}/git/ref/heads/${REF}" -q .object.sha 2>/dev/null)" ||
  fail "branch not found on GitHub: ${REF}"

# A finished build is one `localhost-<commit>` artifact. Only accept one made from this repository
# at this commit: a pull request from a fork could upload an artifact with the same name.
ARTIFACT="$(gh api "repos/${REPO}/actions/artifacts?name=localhost-${SHA}&per_page=100" | jq -r --arg sha "$SHA" '
  [.artifacts[]
    | select(.expired | not)
    | select(.workflow_run.head_sha == $sha)
    | select(.workflow_run.head_repository_id == .workflow_run.repository_id)]
  | sort_by(.created_at) | last | .workflow_run.id // empty')"
if [[ -z "$ARTIFACT" ]]; then
  fail "no finished build for ${REF} at ${SHA:0:12}. Nothing was changed.
  Start one:  gh workflow run build-local.yml -R ${REPO} --ref ${REF}
  Watch it:   gh run list -R ${REPO} --branch ${REF}"
fi

WORK="$(mktemp -d)"
trap 'find "$WORK" -type f -delete; find "$WORK" -depth -type d -empty -delete' EXIT
gh run download "$ARTIFACT" -R "$REPO" -n "localhost-${SHA}" -D "$WORK"
[[ "$(jq -r .commit "$WORK/build.json")" == "$SHA" ]] || fail "the build does not match ${SHA}. Nothing was changed."
(cd "$WORK" && sha256sum --check --quiet app.apk.sha256) || fail "the app download is damaged. Nothing was changed."

SERVER_IMAGE="$(jq -r .server "$WORK/build.json")"
SCREEN_IMAGE="$(jq -r .screen "$WORK/build.json")"
echo "Downloading images for ${REF} at ${SHA:0:12}..."
for image in "$SERVER_IMAGE" "$SCREEN_IMAGE"; do
  docker pull -q "$image" >/dev/null || fail "could not download ${image}. Nothing was changed."
done

# --- start it ---
export SERVER_IMAGE SCREEN_IMAGE LOCAL_DB_DIR="$DB_DIR"
COMPOSE_ARGS+=(-f "${ROOT}/compose.github-build.yaml")
compose up -d --no-build

# --- the server must answer the way the app needs before the app is installed ---
echo "Checking the server..."
status=000
deadline=$((SECONDS + CHECK_SECONDS))
while ((SECONDS < deadline)); do
  status="$(curl -s -m 10 -o "$WORK/board.json" -w '%{http_code}' "$BOARD_URL" || true)"
  if [[ "$status" == 200 || "$status" == 503 ]]; then break; fi
  sleep 2
done
case "$status" in
  200)
    jq -e 'has("serviceDate") and has("cutover") and has("appliedLimit")' "$WORK/board.json" >/dev/null ||
      fail "the server is running but is too old for the app. The app was not installed."
    ;;
  503) fail "the server is running but has no timetable loaded. Load one (pnpm mca-load), then run this again. The app was not installed." ;;
  *) fail "the server did not answer (last status ${status}). See: pnpm logs:server. The app was not installed." ;;
esac

if ((EMULATOR)); then
  adb -s "$SERIAL" install -r "$WORK/app.apk" >/dev/null ||
    fail "the server is running but the app did not install. If its signature changed: adb -s ${SERIAL} uninstall ${APP_ID}"
  adb -s "$SERIAL" shell am start -n "$ACTIVITY" >/dev/null
fi

echo
echo "Deployed ${REF} at ${SHA}"
echo "  screen: http://localhost:8081/"
echo "  server: http://localhost:8080/"
if ((EMULATOR)); then echo "  app:    Local Timetable (localhost) on ${SERIAL}"; fi
