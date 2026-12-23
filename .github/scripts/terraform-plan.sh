#!/usr/bin/env bash
# Make a Terraform plan in the current directory and describe it safely.
#   terraform-plan.sh <plan file> [extra `terraform plan` options]
#
# Terraform's own output goes to files in $RUNNER_TEMP and is never printed or uploaded.
# Writes the summary to $GITHUB_STEP_SUMMARY, and to $GITHUB_OUTPUT:
#   changes      true or false
#   fingerprint  changes when the state or the planned changes do
set -euo pipefail

scripts="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
plan="$1"
shift

quiet() { # name, command...
  local log="$RUNNER_TEMP/$1.log" status=0
  shift
  "$@" >"$log" 2>&1 || status=$?
  # 2 from `plan -detailed-exitcode` means there are changes.
  if ((status != 0 && status != 2)); then
    echo "::error::'$1 $2' failed. Run it on your own machine to see the details."
    grep -aoE 'Error: [A-Za-z ,'\''-]+' "$log" | sort -u || true
  fi
  return "$status"
}

quiet init terraform init -input=false -no-color -lockfile=readonly

state="$(terraform state pull | jq -r '"\(.lineage) \(.serial)"')"

status=0
quiet plan terraform plan -input=false -no-color -detailed-exitcode -out="$plan" "$@" || status=$?
case "$status" in
  0) changes=false ;;
  2) changes=true ;;
  *) exit "$status" ;;
esac

json="$RUNNER_TEMP/plan.json"
terraform show -json "$plan" >"$json"
{
  echo "### AWS setup changes"
  echo
  bash "$scripts/terraform-summary.sh" summary <"$json"
} | tee -a "$GITHUB_STEP_SUMMARY"
digest="$(bash "$scripts/terraform-summary.sh" digest <"$json")"
rm -f "$json"

{
  echo "changes=$changes"
  echo "fingerprint=$(printf '%s %s' "$state" "$digest" | sha256sum | cut -d' ' -f1)"
} >>"$GITHUB_OUTPUT"
