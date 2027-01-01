#!/usr/bin/env bash
set -euo pipefail

# Downloads all applied_updates (Kafka PushPort messages) for a train from the
# AWS EC2 host's /db/timetable.sqlite (bind-mounted into the server container).
#
# Usage:
#   ./apps/local-timetable/server/scripts/download-train-kafka-csv.sh <user@ec2-host> [out.csv]
#
# Optional env overrides (defaults target MKCEUS-1509 today):
#   ORIGIN=MKC DEST=EUS DEP_HHMM=1509 RUN_DATE=261229 DB_PATH=/db/timetable.sqlite

if [[ $# -lt 1 ]]; then
  echo "Usage: $0 <user@ec2-host> [out.csv]" >&2
  exit 1
fi

EC2_HOST="$1"
ORIGIN="${ORIGIN:-MKC}"
DEST="${DEST:-EUS}"
DEP_HHMM="${DEP_HHMM:-1509}"
RUN_DATE="${RUN_DATE:-$(date -u +%y%m%d)}"
DB_PATH="${DB_PATH:-/db/timetable.sqlite}"
OUT_FILE="${2:-${ORIGIN}${DEST}-${DEP_HHMM}-${RUN_DATE}.csv}"

SQL="
SELECT
  au.id,
  au.service_guid,
  j.train_uid,
  j.origin_crs,
  j.dest_crs,
  j.origin_std,
  au.update_type,
  au.rid,
  au.applied_at,
  au.source_offset,
  au.update_run_date,
  au.event_tags,
  au.payload_json
FROM applied_updates au
JOIN journeys j ON j.service_guid = au.service_guid
WHERE au.service_guid IN (
  SELECT cp1.service_guid
  FROM calling_points cp1
  JOIN calling_points cp2 ON cp2.service_guid = cp1.service_guid
  WHERE cp1.crs = '${ORIGIN}'
    AND cp1.public_dep = '${DEP_HHMM}'
    AND cp2.crs = '${DEST}'
    AND cp2.seq > cp1.seq
)
AND (au.update_run_date = '${RUN_DATE}' OR au.update_run_date IS NULL)
ORDER BY au.id ASC;
"

echo "Querying ${EC2_HOST}:${DB_PATH} for ${ORIGIN}->${DEST} dep ${DEP_HHMM} (run_date ${RUN_DATE})..." >&2
ssh "$EC2_HOST" "sqlite3 -header -csv '${DB_PATH}'" <<< "$SQL" > "$OUT_FILE"
ROW_COUNT=$(( $(wc -l < "$OUT_FILE") - 1 ))
if [[ $ROW_COUNT -lt 0 ]]; then ROW_COUNT=0; fi
echo "Wrote ${ROW_COUNT} rows to ${OUT_FILE}" >&2
