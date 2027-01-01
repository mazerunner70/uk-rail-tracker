#!/usr/bin/env bash
# Poll feed-recorder's local /health endpoint and publish custom CloudWatch metrics.
#
# Emits under namespace "${CW_NAMESPACE:-urt-lt/feed-recorder}":
#   - Heartbeat (Count: 1 if reachable, 0 if unreachable)
#   - Stalled (Count: 1 if stalled or unreachable, 0 otherwise)
#   - SpoolBytes (Bytes)
#   - StallSecs (Seconds)
#   - MessagesRecordedDelta (Count since previous run)
#   - S3UploadErrorDelta (Count since previous run)
#   - MirrorErrorDelta (Count since previous run)
#
# Supports --dry-run (or DRY_RUN=1) to print the metric-data JSON without calling AWS.
# Also accepts HEALTH_JSON_FILE to test parsing without a live HTTP server.
set -euo pipefail

HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8085/health}"
HEALTH_JSON_FILE="${HEALTH_JSON_FILE:-}"
AWS_REGION="${AWS_REGION:-${AWS_DEFAULT_REGION:-eu-west-2}}"
CW_NAMESPACE="${CW_NAMESPACE:-urt-lt/feed-recorder}"
STATE_FILE="${STATE_FILE:-/var/lib/urt-lt/feed-recorder-metrics.prev}"
DRY_RUN="${DRY_RUN:-0}"

if [[ "${1:-}" == "--dry-run" ]]; then
  DRY_RUN=1
fi

RAW_JSON=""
REACHABLE=0
if [[ -n "${HEALTH_JSON_FILE}" ]]; then
  if [[ -f "${HEALTH_JSON_FILE}" ]]; then
    RAW_JSON="$(cat "${HEALTH_JSON_FILE}")"
    REACHABLE=1
  fi
else
  # Note: feed-recorder returns HTTP 503 when stalled/over limit, so do not use -f.
  if RAW_JSON="$(curl -sS --max-time 10 "${HEALTH_URL}" 2>/dev/null)" && [[ -n "${RAW_JSON}" ]]; then
    REACHABLE=1
  fi
fi

METRICS_JSON="$(python3 - "${REACHABLE}" "${STATE_FILE}" "${RAW_JSON}" <<'PY'
import json
import os
import sys
from pathlib import Path

reachable = sys.argv[1] == "1"
state_path = Path(sys.argv[2])
raw = sys.argv[3]

if not reachable:
    payload = [
        {"MetricName": "Heartbeat", "Value": 0, "Unit": "Count"},
        {"MetricName": "Stalled", "Value": 1, "Unit": "Count"},
    ]
    print(json.dumps(payload))
    sys.exit(0)

try:
    snap = json.loads(raw)
except json.JSONDecodeError:
    payload = [
        {"MetricName": "Heartbeat", "Value": 0, "Unit": "Count"},
        {"MetricName": "Stalled", "Value": 1, "Unit": "Count"},
    ]
    print(json.dumps(payload))
    sys.exit(0)

prev = {}
if state_path.exists():
    try:
        prev = json.loads(state_path.read_text())
    except Exception:
        prev = {}

def delta(key: str, current: int) -> int:
    old = prev.get(key)
    if not isinstance(old, int) or current < old:
        # First sample or container restart reset counter.
        return 0 if old is None else current
    return current - old

msgs = int(snap.get("messages_recorded", 0))
s3_errs = int(snap.get("s3_upload_errors", 0))
mirror_errs = int(snap.get("mirror_errors", 0))
spool_bytes = int(snap.get("spool_bytes", 0))
stall_secs = int(snap.get("stall_secs", 0))
stalled = 1 if snap.get("stalled", False) else 0

payload = [
    {"MetricName": "Heartbeat", "Value": 1, "Unit": "Count"},
    {"MetricName": "Stalled", "Value": stalled, "Unit": "Count"},
    {"MetricName": "SpoolBytes", "Value": spool_bytes, "Unit": "Bytes"},
    {"MetricName": "StallSecs", "Value": stall_secs, "Unit": "Seconds"},
    {"MetricName": "MessagesRecordedDelta", "Value": delta("messages_recorded", msgs), "Unit": "Count"},
    {"MetricName": "S3UploadErrorDelta", "Value": delta("s3_upload_errors", s3_errs), "Unit": "Count"},
    {"MetricName": "MirrorErrorDelta", "Value": delta("mirror_errors", mirror_errs), "Unit": "Count"},
]

state_path.parent.mkdir(parents=True, exist_ok=True)
tmp_path = state_path.with_suffix(".tmp")
tmp_path.write_text(json.dumps({
    "messages_recorded": msgs,
    "s3_upload_errors": s3_errs,
    "mirror_errors": mirror_errs,
}))
os.replace(tmp_path, state_path)

print(json.dumps(payload))
PY
)"

if [[ "${DRY_RUN}" == "1" ]]; then
  echo "${METRICS_JSON}"
  exit 0
fi

aws cloudwatch put-metric-data \
  --region "${AWS_REGION}" \
  --namespace "${CW_NAMESPACE}" \
  --metric-data "${METRICS_JSON}"
