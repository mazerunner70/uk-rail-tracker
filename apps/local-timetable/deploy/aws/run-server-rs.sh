#!/usr/bin/env bash
# Build and (re)run the server-rs HTTP + ingest container on the EC2 host.
#
# Uses its own isolated SQLite database path (/db/server-rs.sqlite) and reads
# feed-recorder's local rolling spool (/data/spool/kafka). Does NOT connect
# directly to RDM Kafka, respecting the single permitted KAFKA_GROUP_ID.
set -euo pipefail

NAME="${NAME:-urt-lt-server-rs}"
IMAGE="${IMAGE:-urt-lt-server-rs:local}"
TS_CONTAINER="${TS_CONTAINER:-urt-lt-server}"
STOP_TS_SERVER="${STOP_TS_SERVER:-1}"
SERVER_RS_DIR="${SERVER_RS_DIR:-/opt/urt-lt/app/apps/local-timetable/server-rs}"
DB_DIR="${DB_DIR:-/db}"
SQLITE_PATH="${SQLITE_PATH:-/db/server-rs.sqlite}"
SPOOL_ROOT="${SPOOL_ROOT:-/data/spool}"
HTTP_PORT="${HTTP_PORT:-8080}"
HEALTH_PORT="${HEALTH_PORT:-8086}"
AWS_REGION="${AWS_REGION:-eu-west-2}"
ARCHIVE_BUCKET="${ARCHIVE_BUCKET:-}"
SKIP_BUILD="${SKIP_BUILD:-0}"

if [[ "${SKIP_BUILD}" != "1" && ! -f "${SERVER_RS_DIR}/Dockerfile.server-rs" ]]; then
  echo "missing Dockerfile.server-rs at ${SERVER_RS_DIR}" >&2
  exit 1
fi

mkdir -p "${DB_DIR}" "${SPOOL_ROOT}/kafka"
chmod 755 "${DB_DIR}" "${SPOOL_ROOT}" "${SPOOL_ROOT}/kafka"

if [[ "${SKIP_BUILD}" != "1" ]]; then
  docker build -f "${SERVER_RS_DIR}/Dockerfile.server-rs" -t "${IMAGE}" "${SERVER_RS_DIR}"
fi

if [[ "${STOP_TS_SERVER}" == "1" ]] && docker container inspect "${TS_CONTAINER}" >/dev/null 2>&1; then
  echo "stopping TS server container ${TS_CONTAINER} before starting server-rs"
  docker stop "${TS_CONTAINER}" >/dev/null || true
  docker rm "${TS_CONTAINER}" >/dev/null || true
fi

if docker container inspect "${NAME}" >/dev/null 2>&1; then
  docker stop "${NAME}" >/dev/null || true
  docker rm "${NAME}" >/dev/null || true
fi

EXTRA_ENV=()
if [[ -n "${ARCHIVE_BUCKET}" ]]; then
  EXTRA_ENV+=(-e "ARCHIVE_BUCKET=${ARCHIVE_BUCKET}")
fi

docker run -d \
  --name "${NAME}" \
  --restart unless-stopped \
  -p "${HTTP_PORT}:8080" \
  -p "127.0.0.1:${HEALTH_PORT}:8086" \
  -v "${DB_DIR}:/db" \
  -v "${SPOOL_ROOT}:/data/spool:ro" \
  -e "TZ=Europe/London" \
  -e "PORT=8080" \
  -e "HEALTH_PORT=8086" \
  -e "HEALTH_BIND=0.0.0.0" \
  -e "SQLITE_PATH=${SQLITE_PATH}" \
  -e "SPOOL_DIR=/data/spool/kafka" \
  -e "AWS_REGION=${AWS_REGION}" \
  "${EXTRA_ENV[@]}" \
  "${IMAGE}"

echo "running ${NAME} (http: :${HTTP_PORT}, health: http://127.0.0.1:${HEALTH_PORT}/health, db=${SQLITE_PATH})"
