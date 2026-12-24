#!/usr/bin/env bash
# Redraw the schematic. Contract: docs/impl/v0.55/README.md.
# Refuses if the function is missing or a redraw is already running.
set -euo pipefail

: "${FN_NAME:?}"
region="${AWS_REGION:-eu-west-2}"
reception="${MCA_S3_URI:-s3://raildata-ingest-0701//timetable/timetable_full.zip}"

[[ "$FN_NAME" =~ ^[A-Za-z0-9_-]+$ ]] || { echo "The schematic function name is not usable."; exit 1; }
[[ "$reception" =~ ^s3://[A-Za-z0-9._/-]+$ ]] || { echo "The timetable address is not usable."; exit 1; }

if ! aws lambda get-function --region "$region" --function-name "$FN_NAME" >/dev/null; then
  echo "The schematic function does not exist."
  exit 1
fi

out="${RUNNER_TEMP:-/tmp}/urt-lt-ops-schematic.json"
meta="${RUNNER_TEMP:-/tmp}/urt-lt-ops-schematic-meta.json"
err="${RUNNER_TEMP:-/tmp}/urt-lt-ops-schematic.err"
payload="$(python3 -c 'import json,sys; print(json.dumps({"mcaS3Uri": sys.argv[1]}))' "$reception")"

set +e
aws lambda invoke \
  --region "$region" \
  --function-name "$FN_NAME" \
  --cli-binary-format raw-in-base64-out \
  --cli-read-timeout 1000 \
  --cli-connect-timeout 60 \
  --payload "$payload" \
  "$out" >"$meta" 2>"$err"
invoke_rc=$?
set -e

if grep -q 'TooManyRequestsException' "$err"; then
  echo "A schematic redraw is already running."
  exit 1
fi
if ((invoke_rc != 0)); then
  echo "The schematic redraw did not start."
  cat "$err" >&2
  exit 1
fi
if grep -q 'FunctionError' "$meta"; then
  echo "The schematic redraw failed."
  cat "$out" >&2 || true
  exit 1
fi
python3 - "$out" <<'PY'
import json, sys
data = json.load(open(sys.argv[1]))
if isinstance(data, dict) and data.get("reason") == "already-running":
    raise SystemExit("A schematic redraw is already running.")
if not isinstance(data, dict) or not data.get("mcaKey"):
    raise SystemExit("The schematic redraw returned no timetable artifact.")
print("The schematic redraw succeeded.")
PY
