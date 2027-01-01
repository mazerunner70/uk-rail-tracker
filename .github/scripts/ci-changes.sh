#!/usr/bin/env bash
# Decide which CI jobs a change needs.
#
# Reads changed file paths (repository-relative, one per line) on stdin and prints one
# `<job>=true|false` line per job, ready for $GITHUB_OUTPUT.
#   --all    every job is needed (manual runs, or when the change cannot be worked out)
#   --main   server and web are always needed, so the analysis of main has full coverage
set -euo pipefail

APP="apps/local-timetable"
JOBS=(server server_rs web contract android metro_layout schematic terraform image_server)
declare -A needed
for job in "${JOBS[@]}"; do needed[$job]=false; done

need() { for job in "$@"; do needed[$job]=true; done; }

# In a `case` pattern, `*` also matches `/`.
# The blocks are separate on purpose: one file can need jobs from several of them.
classify() {
  case "$1" in
    .github/workflows/* | .github/scripts/*) need "${JOBS[@]}" ;;
    stations.xml | "$APP"/contract/*) need server web contract android ;;
    "$APP"/server/*) need server contract image_server ;;
    "$APP"/server-rs/*) need server_rs ;;
    "$APP"/fe/*) need web contract ;;
    "$APP"/android/*) need android ;;
    "$APP"/deploy/aws/terraform/*) need terraform ;;
  esac
  case "$1" in
    "$APP"/server/layout/* | \
      "$APP"/server/src/metroLayoutBridge.ts | \
      "$APP"/server/src/networkSchematic.ts | \
      "$APP"/server/src/stationGeo.ts | \
      "$APP"/server/data/station-geo.json | \
      "$APP"/server/test/timetable-query/metroLayout* | \
      "$APP"/server/package.json | \
      "$APP"/server/pnpm-lock.yaml) need metro_layout ;;
  esac
  case "$1" in
    "$APP"/server/lambda/schematic_process/* | \
      "$APP"/server/layout/* | \
      "$APP"/server/data/station-geo.json) need schematic ;;
  esac
}

for arg in "$@"; do
  case "$arg" in
    --all) need "${JOBS[@]}" ;;
    --main) need server web ;;
    *)
      echo "unknown option: $arg" >&2
      exit 2
      ;;
  esac
done

while IFS= read -r file || [[ -n "$file" ]]; do
  classify "$file"
done

for job in "${JOBS[@]}"; do echo "$job=${needed[$job]}"; done
