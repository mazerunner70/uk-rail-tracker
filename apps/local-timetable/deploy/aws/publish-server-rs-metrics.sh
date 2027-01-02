#!/usr/bin/env bash
# Poll server-rs's loopback /health endpoint and publish custom CloudWatch metrics.
#
# Emits under namespace "${CW_NAMESPACE:-urt-lt/server-rs}":
#   HTTP:
#     - Heartbeat (Count: 1 if reachable, 0 if unreachable)
#     - TotalRequestsDelta, Status2xxDelta, Status3xxDelta, Status4xxDelta,
#       Status5xxDelta, Non2003xxDelta (Count)
#     - Route4xxDelta / Route5xxDelta with Dimension Route=<path>
#   Spool processing (E5-S4 / SCRUM-145):
#     - SpoolLagBytes (Bytes), SpoolUnreadFiles (Count), SpoolStallSecs (Seconds)
#     - SpoolAppliedDelta, SpoolIgnoredDelta, SpoolRefusedDelta,
#       DeadLetterDelta, Inv06FailureDelta, S3GapRecoveryDelta (Count)
#   CIF .MCA/.CFA arrival & processing (E5-S4 / SCRUM-145):
#     - McaAgeSecs, CfaAgeSecs, McaMirrorToApplyLagSecs, CfaMirrorToApplyLagSecs (Seconds)
#     - McaRecordsRead, CfaRecordsRead (Count)
#     - McaBsNew, McaBsRevise, McaBsDelete, McaAaCount, McaServiceDaysWritten (Count)
#     - CfaBsNew, CfaBsRevise, CfaBsDelete, CfaAaCount, CfaServiceDaysWritten (Count)
#     - CifSeqErrorDelta, CifParseApplyErrorDelta (Count)
#     - SameDayFullArrivals, SameDayUpdateArrivals (Count)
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

spool = snap.get("spool") or {}
sp_applied = int(spool.get("applied_total", 0))
sp_ignored = int(spool.get("ignored_total", 0))
sp_refused = int(spool.get("refused_total", 0))
sp_dead = int(spool.get("dead_letter_total", 0))
sp_inv06 = int(spool.get("inv06_failures_total", 0))
sp_gap = int(spool.get("s3_gap_recoveries_total", 0))

cif = snap.get("cif") or {}
mca = cif.get("mca") or {}
cfa = cif.get("cfa") or {}
seq_errors = (
    int(mca.get("seq_gap_total", 0))
    + int(mca.get("seq_ooo_total", 0))
    + int(mca.get("seq_dup_total", 0))
    + int(cfa.get("seq_gap_total", 0))
    + int(cfa.get("seq_ooo_total", 0))
    + int(cfa.get("seq_dup_total", 0))
)
cif_errors = (
    int(mca.get("parse_failures_total", 0))
    + int(mca.get("apply_failures_total", 0))
    + int(cfa.get("parse_failures_total", 0))
    + int(cfa.get("apply_failures_total", 0))
)

payload = [
    {"MetricName": "Heartbeat", "Value": 1, "Unit": "Count"},
    {"MetricName": "TotalRequestsDelta", "Value": delta(prev, "total_requests", total), "Unit": "Count"},
    {"MetricName": "Status2xxDelta", "Value": delta(prev, "status_2xx", s2), "Unit": "Count"},
    {"MetricName": "Status3xxDelta", "Value": delta(prev, "status_3xx", s3), "Unit": "Count"},
    {"MetricName": "Status4xxDelta", "Value": delta(prev, "status_4xx", s4), "Unit": "Count"},
    {"MetricName": "Status5xxDelta", "Value": delta(prev, "status_5xx", s5), "Unit": "Count"},
    {"MetricName": "Non2003xxDelta", "Value": delta(prev, "non_200_3xx", non_ok), "Unit": "Count"},
    # Spool processing
    {"MetricName": "SpoolLagBytes", "Value": int(spool.get("lag_bytes", 0)), "Unit": "Bytes"},
    {"MetricName": "SpoolUnreadFiles", "Value": int(spool.get("unread_files", 0)), "Unit": "Count"},
    {"MetricName": "SpoolStallSecs", "Value": int(spool.get("stall_secs", 0)), "Unit": "Seconds"},
    {"MetricName": "SpoolAppliedDelta", "Value": delta(prev, "sp_applied", sp_applied), "Unit": "Count"},
    {"MetricName": "SpoolIgnoredDelta", "Value": delta(prev, "sp_ignored", sp_ignored), "Unit": "Count"},
    {"MetricName": "SpoolRefusedDelta", "Value": delta(prev, "sp_refused", sp_refused), "Unit": "Count"},
    {"MetricName": "DeadLetterDelta", "Value": delta(prev, "sp_dead", sp_dead), "Unit": "Count"},
    {"MetricName": "Inv06FailureDelta", "Value": delta(prev, "sp_inv06", sp_inv06), "Unit": "Count"},
    {"MetricName": "S3GapRecoveryDelta", "Value": delta(prev, "sp_gap", sp_gap), "Unit": "Count"},
    # CIF arrival & processing
    {"MetricName": "McaAgeSecs", "Value": int(mca.get("age_secs", 0)), "Unit": "Seconds"},
    {"MetricName": "CfaAgeSecs", "Value": int(cfa.get("age_secs", 0)), "Unit": "Seconds"},
    {"MetricName": "McaMirrorToApplyLagSecs", "Value": int(mca.get("mirror_to_apply_lag_secs", 0)), "Unit": "Seconds"},
    {"MetricName": "CfaMirrorToApplyLagSecs", "Value": int(cfa.get("mirror_to_apply_lag_secs", 0)), "Unit": "Seconds"},
    {"MetricName": "McaRecordsRead", "Value": int(mca.get("records_read", 0)), "Unit": "Count"},
    {"MetricName": "CfaRecordsRead", "Value": int(cfa.get("records_read", 0)), "Unit": "Count"},
    {"MetricName": "McaBsNew", "Value": int(mca.get("bs_new", 0)), "Unit": "Count"},
    {"MetricName": "McaBsRevise", "Value": int(mca.get("bs_revise", 0)), "Unit": "Count"},
    {"MetricName": "McaBsDelete", "Value": int(mca.get("bs_delete", 0)), "Unit": "Count"},
    {"MetricName": "McaAaCount", "Value": int(mca.get("aa_count", 0)), "Unit": "Count"},
    {"MetricName": "McaServiceDaysWritten", "Value": int(mca.get("service_days_written", 0)), "Unit": "Count"},
    {"MetricName": "CfaBsNew", "Value": int(cfa.get("bs_new", 0)), "Unit": "Count"},
    {"MetricName": "CfaBsRevise", "Value": int(cfa.get("bs_revise", 0)), "Unit": "Count"},
    {"MetricName": "CfaBsDelete", "Value": int(cfa.get("bs_delete", 0)), "Unit": "Count"},
    {"MetricName": "CfaAaCount", "Value": int(cfa.get("aa_count", 0)), "Unit": "Count"},
    {"MetricName": "CfaServiceDaysWritten", "Value": int(cfa.get("service_days_written", 0)), "Unit": "Count"},
    {"MetricName": "CifSeqErrorDelta", "Value": delta(prev, "seq_errors", seq_errors), "Unit": "Count"},
    {"MetricName": "CifParseApplyErrorDelta", "Value": delta(prev, "cif_errors", cif_errors), "Unit": "Count"},
    {"MetricName": "SameDayFullArrivals", "Value": int(cif.get("same_day_full_arrivals", 0)), "Unit": "Count"},
    {"MetricName": "SameDayUpdateArrivals", "Value": int(cif.get("same_day_update_arrivals", 0)), "Unit": "Count"},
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
    "sp_applied": sp_applied,
    "sp_ignored": sp_ignored,
    "sp_refused": sp_refused,
    "sp_dead": sp_dead,
    "sp_inv06": sp_inv06,
    "sp_gap": sp_gap,
    "seq_errors": seq_errors,
    "cif_errors": cif_errors,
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

# CloudWatch put-metric-data accepts at most 1000 metrics per call; send in chunks of 20.
python3 - "${AWS_REGION}" "${CW_NAMESPACE}" "${METRICS_JSON}" <<'PY'
import json
import subprocess
import sys

region, namespace, raw = sys.argv[1], sys.argv[2], sys.argv[3]
metrics = json.loads(raw)
for i in range(0, len(metrics), 20):
    chunk = json.dumps(metrics[i : i + 20])
    subprocess.run(
        [
            "aws", "cloudwatch", "put-metric-data",
            "--region", region,
            "--namespace", namespace,
            "--metric-data", chunk,
        ],
        check=True,
    )
PY
