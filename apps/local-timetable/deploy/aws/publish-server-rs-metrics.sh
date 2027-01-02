#!/usr/bin/env bash
# Poll server-rs's loopback /health endpoint and publish custom CloudWatch metrics.
#
# Emits under namespace "${CW_NAMESPACE:-urt-lt/server-rs}":
#   - Heartbeat (Count: 1 if reachable, 0 if unreachable)
#   - TotalRequestsDelta (Count)
#   - Status2xxDelta (Count)
#   - Status3xxDelta (Count)
#   - Status4xxDelta (Count)
#   - Status5xxDelta (Count)
#   - Non2003xxDelta (Count)
#   - Route4xxDelta / Route5xxDelta with Dimension Route=<path>
#
# Supports --dry-run (or DRY_RUN=1) and HEALTH_JSON_FILE for local verification.
set -euo pipefail

HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8086/health}"
HEALTH_JSON_FILE="${HEALTH_JSON_FILE:-}"
AWS_REGION="${AWS_REGION:-${AWS_DEFAULT_REGION:-eu-west-2}}"
CW_NAMESPACE="${CW_NAMESPACE:-urt-lt/server-rs}"
STATE_FILE="${STATE_FILE:-/var/lib/urt-lt/server-rs-metrics.prev}"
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
    print(json.dumps([{"MetricName": "Heartbeat", "Value": 0, "Unit": "Count"}]))
    sys.exit(0)

try:
    snap = json.loads(raw)
except json.JSONDecodeError:
    print(json.dumps([{"MetricName": "Heartbeat", "Value": 0, "Unit": "Count"}]))
    sys.exit(0)

prev = {}
if state_path.exists():
    try:
        prev = json.loads(state_path.read_text())
    except Exception:
        prev = {}

def delta(bucket: dict, key: str, current: int) -> int:
    old = bucket.get(key)
    if not isinstance(old, int) or current < old:
        return 0 if old is None else current
    return current - old

total = int(snap.get("total_requests", 0))
s2 = int(snap.get("status_2xx", 0))
s3 = int(snap.get("status_3xx", 0))
s4 = int(snap.get("status_4xx", 0))
s5 = int(snap.get("status_5xx", 0))
non_ok = int(snap.get("non_200_3xx", 0))

payload = [
    {"MetricName": "Heartbeat", "Value": 1, "Unit": "Count"},
    {"MetricName": "TotalRequestsDelta", "Value": delta(prev, "total_requests", total), "Unit": "Count"},
    {"MetricName": "Status2xxDelta", "Value": delta(prev, "status_2xx", s2), "Unit": "Count"},
    {"MetricName": "Status3xxDelta", "Value": delta(prev, "status_3xx", s3), "Unit": "Count"},
    {"MetricName": "Status4xxDelta", "Value": delta(prev, "status_4xx", s4), "Unit": "Count"},
    {"MetricName": "Status5xxDelta", "Value": delta(prev, "status_5xx", s5), "Unit": "Count"},
    {"MetricName": "Non2003xxDelta", "Value": delta(prev, "non_200_3xx", non_ok), "Unit": "Count"},
]

prev_routes = prev.get("by_route", {}) if isinstance(prev.get("by_route"), dict) else {}
curr_routes = {}
for route, counts in (snap.get("by_route") or {}).items():
    r4 = int(counts.get("status_4xx", 0))
    r5 = int(counts.get("status_5xx", 0))
    pr = prev_routes.get(route, {}) if isinstance(prev_routes.get(route), dict) else {}
    d4 = delta(pr, "status_4xx", r4)
    d5 = delta(pr, "status_5xx", r5)
    curr_routes[route] = {"status_4xx": r4, "status_5xx": r5}
    if d4 > 0:
        payload.append({
            "MetricName": "Route4xxDelta",
            "Dimensions": [{"Name": "Route", "Value": route}],
            "Value": d4,
            "Unit": "Count",
        })
    if d5 > 0:
        payload.append({
            "MetricName": "Route5xxDelta",
            "Dimensions": [{"Name": "Route", "Value": route}],
            "Value": d5,
            "Unit": "Count",
        })

state_path.parent.mkdir(parents=True, exist_ok=True)
tmp_path = state_path.with_suffix(".tmp")
tmp_path.write_text(json.dumps({
    "total_requests": total,
    "status_2xx": s2,
    "status_3xx": s3,
    "status_4xx": s4,
    "status_5xx": s5,
    "non_200_3xx": non_ok,
    "by_route": curr_routes,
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
