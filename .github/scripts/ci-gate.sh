#!/usr/bin/env bash
# The one required check. Passes only when every job the change needed succeeded.
#
# NEEDS_JSON is the workflow's `toJSON(needs)`. The `changes` job says which jobs were needed.
# A needed job must be `success`. A job that was not needed may be `skipped` or `success`.
# Anything else fails, including `cancelled`, a needed job that was skipped, and a job that
# `changes` said nothing about.
set -euo pipefail

: "${NEEDS_JSON:?NEEDS_JSON is required}"

if [[ "$(jq -r '.changes.result // "missing"' <<<"$NEEDS_JSON")" != "success" ]]; then
  echo "FAIL  changes: could not work out which checks were needed"
  exit 1
fi

report="$(jq -r '
  .changes.outputs as $needed
  | to_entries[]
  | select(.key != "changes")
  | ($needed[.key] // "unknown") as $want
  | .value.result as $got
  | (if $want == "true" then $got == "success"
     elif $want == "false" then ($got == "skipped" or $got == "success")
     else false end) as $ok
  | "\(if $ok then "ok  " else "FAIL" end)  \(.key): needed=\($want) result=\($got)"
' <<<"$NEEDS_JSON")"

echo "$report"
if [[ -z "$report" ]] || grep -q '^FAIL' <<<"$report"; then
  exit 1
fi
