#!/usr/bin/env bash
# Tests for ci-changes.sh, ci-gate.sh and terraform-summary.sh. Needs bash and jq only.
# Deploy-script tests live in test-cd-scripts.sh and are run from CI beside this file.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

APP="apps/local-timetable"
failures=0

check() { # name, expected, actual
  if [[ "$2" == "$3" ]]; then
    echo "ok    $1"
  else
    echo "FAIL  $1: expected '$2', got '$3'"
    failures=$((failures + 1))
  fi
}

needed_for() { # files (newline separated), then options
  local files="$1"
  shift
  printf '%s' "$files" | bash ./ci-changes.sh "$@" | sed -n 's/=true$//p' | paste -sd' ' -
}

ALL="server server_rs web contract android metro_layout schematic terraform image_server"
check "documentation needs nothing" "" "$(needed_for $'docs/README.md\nREADME.md\n')"
check "no files needs nothing" "" "$(needed_for '')"
check "server source" "server contract image_server" "$(needed_for "$APP/server/src/httpServer.ts")"
check "server-rs source" "server_rs" "$(needed_for "$APP/server-rs/crates/feed-recorder/src/main.rs")"
check "web source" "web contract" "$(needed_for "$APP/fe/src/dom.ts")"
check "android source" "android" "$(needed_for "$APP/android/app/build.gradle.kts")"
check "contract" "server web contract android" "$(needed_for "$APP/contract/board/reasons.json")"
check "station list" "server web contract android" "$(needed_for stations.xml)"
check "terraform" "terraform" "$(needed_for "$APP/deploy/aws/terraform/s3.tf")"
check "layout solver" "server contract metro_layout schematic image_server" "$(needed_for "$APP/server/layout/metro_layout.py")"
check "layout bridge" "server contract metro_layout image_server" "$(needed_for "$APP/server/src/metroLayoutBridge.ts")"
check "schematic package" "server contract schematic image_server" "$(needed_for "$APP/server/lambda/schematic_process/pipeline.py")"
check "workflow change needs all" "$ALL" "$(needed_for .github/workflows/local-timetable-ci.yml)"
check "several files, last without newline" "web contract terraform" "$(needed_for "$APP/fe/src/a.ts"$'\n'"$APP/deploy/aws/terraform/s3.tf")"
check "similar path is not a match" "" "$(needed_for "docs/$APP/server/x.md")"
check "--all" "$ALL" "$(needed_for '' --all)"
check "--main adds server and web" "server web" "$(needed_for docs/README.md --main)"

gate() { # changes result, needed value, job result
  local json
  json="$(jq -n --arg c "$1" --arg n "$2" --arg r "$3" \
    '{changes: {result: $c, outputs: (if $n == "" then {} else {server: $n} end)}, server: {result: $r, outputs: {}}}')"
  if NEEDS_JSON="$json" bash ./ci-gate.sh >/dev/null; then echo pass; else echo fail; fi
}

check "needed and passed" pass "$(gate success true success)"
check "not needed and skipped" pass "$(gate success false skipped)"
check "needed and failed" fail "$(gate success true failure)"
check "needed and cancelled" fail "$(gate success true cancelled)"
check "needed but skipped" fail "$(gate success true skipped)"
check "not needed but failed" fail "$(gate success false failure)"
check "job missing from changes" fail "$(gate success "" skipped)"
check "changes failed" fail "$(gate failure true success)"

plan_json() { # actions (JSON), password, size
  jq -n --argjson a "$1" --arg p "$2" --arg s "$3" '{resource_changes: [
    {address: "aws_db.x", type: "aws_db", change: {actions: $a,
      before: {password: "old", size: "1"}, before_sensitive: {password: true},
      after: {password: $p, size: $s}, after_sensitive: {password: true}, after_unknown: {}}},
    {address: "aws_s3.y", type: "aws_s3", change: {actions: ["no-op"]}}]}'
}
summary() { bash ./terraform-summary.sh summary; }
digest() { bash ./terraform-summary.sh digest; }

check "plan: no changes" "No changes. AWS matches the code." "$(plan_json '["no-op"]' a 1 | summary)"
check "plan: counts" "**0 to add, 1 to change, 0 to replace, 0 to destroy.**" "$(plan_json '["update"]' a 1 | summary | head -1)"
check "plan: type row" "| change | \`aws_db\` | 1 |" "$(plan_json '["update"]' a 1 | summary | tail -1)"
check "plan: replace warns" "1" "$(plan_json '["delete","create"]' a 1 | summary | grep -c WARNING)"
check "plan: no names or values" "" "$(plan_json '["update"]' s3cret 77 | summary | grep -E 's3cret|77|aws_db\.x' || true)"
check "digest: same plan" "$(plan_json '["update"]' a 1 | digest)" "$(plan_json '["update"]' a 1 | digest)"
check "digest: ignores sensitive values" "$(plan_json '["update"]' a 1 | digest)" "$(plan_json '["update"]' b 1 | digest)"
check "digest: sees other values" "differs" "$([[ "$(plan_json '["update"]' a 1 | digest)" == "$(plan_json '["update"]' a 2 | digest)" ]] && echo same || echo differs)"

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
