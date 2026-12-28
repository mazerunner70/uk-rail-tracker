#!/usr/bin/env bash
# Download a published live app from S3, verify its checksum, and install it on a USB-connected phone.
#
#   pnpm deploy:phone                        latest published commit
#   pnpm deploy:phone <commit>               specific 40-char commit SHA
#   pnpm deploy:phone --serial <device-id>   choose a specific adb device
#
# Needs the operator's AWS login, terraform, python3, and adb.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TF_DIR="${TF_DIR:-$ROOT/deploy/aws/terraform}"
APP_ID="com.ukrailtracker.localtimetable"
ACTIVITY="${APP_ID}/com.ukrailtracker.localtimetable.MainActivity"

COMMIT=""
SERIAL="${ANDROID_SERIAL:-}"

fail() {
  echo "deploy:phone: $1" >&2
  exit 1
}

usage() { sed -n '2,8s/^# \{0,1\}//p' "${BASH_SOURCE[0]}"; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --) shift ;;
    --serial) SERIAL="${2:?--serial needs a device id}"; shift 2 ;;
    -h | --help) usage; exit 0 ;;
    -*) usage >&2; fail "unknown option: $1" ;;
    *)
      [[ -z "$COMMIT" ]] || fail "unexpected extra argument: $1"
      COMMIT="$1"
      shift
      ;;
  esac
done

for tool in aws terraform python3 adb sha256sum; do
  command -v "$tool" >/dev/null 2>&1 || fail "missing required command: $tool"
done

# --- pick a connected device before downloading ---
if [[ -z "$SERIAL" ]]; then
  mapfile -t devices < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  (( ${#devices[@]} > 0 )) || fail "no connected adb device found. Plug in the phone and enable USB debugging."
  mapfile -t phones < <(printf '%s\n' "${devices[@]}" | grep -v '^emulator-' || true)
  if (( ${#phones[@]} == 1 )); then
    SERIAL="${phones[0]}"
  elif (( ${#devices[@]} == 1 )); then
    SERIAL="${devices[0]}"
  else
    fail "multiple adb devices found (${devices[*]}). Pass --serial <device-id>."
  fi
fi

# --- locate the published APK in S3 ---
bucket="$(terraform -chdir="$TF_DIR" output -raw s3_deploy_bucket)"
[[ -n "$bucket" && "$bucket" != null ]] || fail "the deploy bucket output is missing."

if [[ -z "$COMMIT" ]]; then
  COMMIT="$(aws s3api list-objects-v2 --bucket "$bucket" --prefix android/ --output json \
    | python3 -c 'import json,sys
data=json.load(sys.stdin)
rows=[]
for item in data.get("Contents") or []:
    parts=item["Key"].split("/")
    if len(parts)==3 and parts[0]=="android" and parts[2]=="app.apk":
        rows.append((item["LastModified"], parts[1]))
print(sorted(rows)[-1][1] if rows else "")')"
fi
[[ "$COMMIT" =~ ^[0-9a-f]{40}$ ]] || fail "no published live app was found."

# --- download and verify ---
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "Downloading app for ${COMMIT:0:12} from s3://${bucket}/android/${COMMIT}/..."
aws s3 cp --quiet "s3://${bucket}/android/${COMMIT}/app.apk" "$WORK/app.apk"
aws s3 cp --quiet "s3://${bucket}/android/${COMMIT}/app.apk.sha256" "$WORK/app.apk.sha256"

(cd "$WORK" && sha256sum --check --quiet app.apk.sha256) || fail "the app download is damaged. Nothing was installed."

# --- install and launch ---
echo "Installing on ${SERIAL}..."
adb -s "$SERIAL" install -r "$WORK/app.apk" >/dev/null ||
  fail "the app did not install. If its signature changed: adb -s ${SERIAL} uninstall ${APP_ID}"
adb -s "$SERIAL" shell am start -n "$ACTIVITY" >/dev/null

echo
echo "Deployed live app at ${COMMIT}"
echo "  device: ${SERIAL}"
echo "  app:    ${APP_ID}"
