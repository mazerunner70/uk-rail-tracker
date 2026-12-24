#!/usr/bin/env bash
# Reload the timetable from the reception zip. Contract: docs/impl/v0.55/README.md.
# Polls SSM itself. The AWS CLI waiter stops well before 7200 seconds.
set -euo pipefail

: "${INSTANCE_ID:?}" "${DEPLOY_BUCKET:?}"
region="${AWS_REGION:-eu-west-2}"
reception="${RECEPTION_S3_URI:-s3://raildata-ingest-0701//timetable/timetable_full.zip}"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ingest="$root/apps/local-timetable/deploy/aws/ingest-mca-from-s3.sh"

[[ "$INSTANCE_ID" =~ ^i-[0-9a-f]+$ ]] || { echo "The server id is not usable."; exit 1; }
[[ "$DEPLOY_BUCKET" =~ ^[a-z0-9.-]+$ ]] || { echo "The deploy bucket name is not usable."; exit 1; }
[[ "$reception" =~ ^s3://[A-Za-z0-9._/-]+$ ]] || { echo "The reception address is not usable."; exit 1; }
[[ -f "$ingest" ]] || { echo "The ingest helper is missing."; exit 1; }

aws s3 cp "$ingest" "s3://$DEPLOY_BUCKET/scripts/ingest-mca-from-s3.sh" --region "$region"

params="${RUNNER_TEMP:-/tmp}/urt-lt-ops-mca-ssm.json"
python3 - "$params" "$DEPLOY_BUCKET" "$region" "$reception" <<'PY'
import json, sys
out, bucket, region, reception = sys.argv[1:]
commands = [
    "set -euo pipefail",
    f'aws s3 cp "s3://{bucket}/scripts/ingest-mca-from-s3.sh" /opt/urt-lt/ingest-mca-from-s3.sh --region "{region}"',
    "chmod +x /opt/urt-lt/ingest-mca-from-s3.sh",
    f'export AWS_REGION="{region}"',
    f'export RECEPTION_S3_URI="{reception}"',
    "export TRIGGER_LOAD=1",
    "/opt/urt-lt/ingest-mca-from-s3.sh",
]
open(out, "w").write(json.dumps({"commands": commands}))
PY

command_id="$(aws ssm send-command --region "$region" --instance-ids "$INSTANCE_ID" \
  --document-name AWS-RunShellScript --comment "ops-mca-sync" --timeout-seconds 7200 \
  --parameters "file://$params" --query Command.CommandId --output text)"
[[ "$command_id" =~ ^[0-9a-f-]+$ ]] || { echo "The reload command id is not usable."; exit 1; }

status=""
for _ in $(seq 1 720); do
  status="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" \
    --instance-id "$INSTANCE_ID" --query Status --output text 2>/dev/null || true)"
  case "$status" in Success|Failed|Cancelled|TimedOut) break ;; esac
  sleep 10
done

stdout="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" \
  --instance-id "$INSTANCE_ID" --query StandardOutputContent --output text 2>/dev/null || true)"
stderr="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" \
  --instance-id "$INSTANCE_ID" --query StandardErrorContent --output text 2>/dev/null || true)"
[[ -n "$stdout" && "$stdout" != None ]] && printf '%s\n' "$stdout"
[[ -n "$stderr" && "$stderr" != None ]] && printf '%s\n' "$stderr" >&2

if [[ "${status:-}" != Success ]]; then
  echo "The timetable reload ended as ${status:-unknown}."
  exit 1
fi
echo "The timetable reload succeeded."
