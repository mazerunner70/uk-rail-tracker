#!/usr/bin/env bash
# Check the live site after a deploy. Needs SITE, INSTANCE and AWS credentials.
set -euo pipefail
: "${SITE:?}" "${INSTANCE:?}"
region="${AWS_REGION:-eu-west-2}"
backend="${BACKEND:-feed-recorder}"

code=""
for _ in $(seq 1 12); do
  code="$(curl -s -o /dev/null -w '%{http_code}' "$SITE" || true)"
  [[ "$code" == 200 ]] && break
  sleep 5
done
[[ "$code" == 200 ]] || { echo "The live screen returned ${code:-no answer}."; exit 1; }

if [[ "$backend" == "feed-recorder" || "$backend" == "rust" ]]; then
  check_cmd="curl -sf http://127.0.0.1:8085/health"
  if [[ "$backend" == "rust" ]]; then
    check_cmd="curl -sf http://127.0.0.1:8085/health && curl -sf http://127.0.0.1:8086/health"
  fi
  for _ in $(seq 1 12); do
    command_id="$(aws ssm send-command --region "$region" --instance-ids "$INSTANCE" \
      --document-name AWS-RunShellScript \
      --parameters "commands=[\"$check_cmd\"]" \
      --query Command.CommandId --output text)"
    status=""
    for _ in $(seq 1 8); do
      status="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" --instance-id "$INSTANCE" --query Status --output text 2>/dev/null || true)"
      [[ "$status" == Success || "$status" == Failed || "$status" == Cancelled || "$status" == TimedOut ]] && break
      sleep 5
    done
    if [[ "$status" == Success ]]; then
      echo "$backend health check passed."
      exit 0
    fi
    sleep 5
  done
  echo "$backend health check did not pass. Last result: ${status:-unknown}."
  exit 1
fi

api="$(curl -s -o /dev/null -w '%{http_code}' "${SITE}api/network" || true)"
[[ "$api" == 401 ]] || { echo "A request without a login returned $api, not 401."; exit 1; }

# A restart starts the timetable load. Wait until that load has finished.
load_state=""
for _ in $(seq 1 90); do
  command_id="$(aws ssm send-command --region "$region" --instance-ids "$INSTANCE" \
    --document-name AWS-RunShellScript \
    --parameters 'commands=["curl -sf http://127.0.0.1:8080/load"]' \
    --query Command.CommandId --output text)"
  status=""
  for _ in $(seq 1 8); do
    status="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" --instance-id "$INSTANCE" --query Status --output text 2>/dev/null || true)"
    [[ "$status" == Success || "$status" == Failed || "$status" == Cancelled || "$status" == TimedOut ]] && break
    sleep 5
  done
  if [[ "$status" == Success ]]; then
    load_body="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" --instance-id "$INSTANCE" --query StandardOutputContent --output text)"
    load_state="$(python3 -c 'import json,sys; print(json.loads(sys.argv[1]).get("state",""))' "$load_body" 2>/dev/null || true)"
    if [[ "$load_state" == succeeded ]]; then
      break
    fi
    if [[ "$load_state" == failed ]]; then
      echo "The timetable load failed: $load_body"
      exit 1
    fi
  fi
  sleep 10
done
[[ "$load_state" == succeeded ]] || { echo "The timetable load did not finish. Last state: ${load_state:-unknown}."; exit 1; }

# The container can take a short time to answer after the server restarts.
status=""
body=""
for _ in $(seq 1 12); do
  command_id="$(aws ssm send-command --region "$region" --instance-ids "$INSTANCE" \
    --document-name AWS-RunShellScript \
    --parameters 'commands=["curl -sf -o /dev/null http://127.0.0.1:8080/network","curl -sf \"http://127.0.0.1:8080/board?crs=BHM&mode=departures&limit=1\""]' \
    --query Command.CommandId --output text)"
  status=""
  for _ in $(seq 1 8); do
    status="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" --instance-id "$INSTANCE" --query Status --output text 2>/dev/null || true)"
    [[ "$status" == Success || "$status" == Failed || "$status" == Cancelled || "$status" == TimedOut ]] && break
    sleep 5
  done
  if [[ "$status" == Success ]]; then
    body="$(aws ssm get-command-invocation --region "$region" --command-id "$command_id" --instance-id "$INSTANCE" --query StandardOutputContent --output text)"
    if python3 -c 'import json,sys; body=json.loads(sys.argv[1]); missing=[k for k in ("serviceDate","cutover","appliedLimit") if k not in body]; sys.exit(0 if not missing else 1)' "$body"; then
      echo "Live checks passed."
      exit 0
    fi
  fi
  sleep 5
done
echo "The server check did not pass. Last result: ${status:-unknown}."
exit 1
