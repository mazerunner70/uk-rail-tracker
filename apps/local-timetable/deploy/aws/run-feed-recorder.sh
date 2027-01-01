#!/usr/bin/env bash
# Build and (re)run the permanent feed-recorder container on the EC2 host.
#
# Rail Data Marketplace allows only ONE KAFKA_GROUP_ID per subscription.
# When STOP_TS_SERVER=1 (the default), this script stops and removes the
# frozen TS server container (`urt-lt-server`) so `feed-recorder` immediately
# owns the sole KAFKA_GROUP_ID without broker contention.
set -euo pipefail

NAME="${NAME:-urt-lt-feed-recorder}"
IMAGE="${IMAGE:-urt-lt-feed-recorder:local}"
TS_CONTAINER="${TS_CONTAINER:-urt-lt-server}"
STOP_TS_SERVER="${STOP_TS_SERVER:-1}"
SERVER_RS_DIR="${SERVER_RS_DIR:-/opt/urt-lt/app/apps/local-timetable/server-rs}"
ENV_FILE="${ENV_FILE:-/opt/urt-lt/env/server.env}"
SPOOL_ROOT="${SPOOL_ROOT:-/data/spool}"
HEALTH_PORT="${HEALTH_PORT:-8085}"
ARCHIVE_BUCKET="${ARCHIVE_BUCKET:-}"
AWS_REGION="${AWS_REGION:-eu-west-2}"
SKIP_BUILD="${SKIP_BUILD:-0}"

if [[ "${SKIP_BUILD}" != "1" && ! -f "${SERVER_RS_DIR}/Dockerfile" ]]; then
  echo "missing Dockerfile at ${SERVER_RS_DIR}" >&2
  exit 1
fi

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "missing env file ${ENV_FILE} (create from SSM / secrets first)" >&2
  exit 1
fi

mkdir -p "${SPOOL_ROOT}/kafka"
chmod 755 "${SPOOL_ROOT}" "${SPOOL_ROOT}/kafka"

if [[ "${SKIP_BUILD}" != "1" ]]; then
  docker build -t "${IMAGE}" "${SERVER_RS_DIR}"
fi

if [[ "${STOP_TS_SERVER}" == "1" ]] && docker container inspect "${TS_CONTAINER}" >/dev/null 2>&1; then
  echo "stopping frozen TS server container ${TS_CONTAINER} to release KAFKA_GROUP_ID"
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
  -p "127.0.0.1:${HEALTH_PORT}:8085" \
  -v "${SPOOL_ROOT}:/data/spool" \
  --env-file "${ENV_FILE}" \
  -e "AWS_REGION=${AWS_REGION}" \
  -e "SPOOL_DIR=/data/spool/kafka" \
  -e "STATE_FILE=/data/spool/recorder_offsets.json" \
  -e "MIRROR_STATE_FILE=/data/spool/mirror_state.json" \
  -e "HEALTH_PORT=8085" \
  "${EXTRA_ENV[@]}" \
  "${IMAGE}"

echo "running ${NAME} (health: http://127.0.0.1:${HEALTH_PORT}/health, archive_bucket=${ARCHIVE_BUCKET:-<unset>})"
