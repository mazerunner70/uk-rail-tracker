#!/usr/bin/env bash
# Runs on the server, as root, through SSM.
# Needs DEPLOY_BUCKET, RELEASE_KEY and AWS_REGION in the environment.
# Optional: BACKEND=feed-recorder|ts (default feed-recorder), ARCHIVE_BUCKET.
set -euo pipefail
: "${DEPLOY_BUCKET:?}" "${RELEASE_KEY:?}" "${AWS_REGION:?}"
BACKEND="${BACKEND:-feed-recorder}"
ARCHIVE_BUCKET="${ARCHIVE_BUCKET:-}"
IMAGE_KEY="${IMAGE_KEY:-}"

if [[ ! -f /opt/urt-lt/bootstrap.ok ]]; then
  dnf install -y docker git awscli
  systemctl enable --now docker
  mkdir -p /db /mca /data/spool/kafka /opt/urt-lt/env /opt/urt-lt/app
  echo ok > /opt/urt-lt/bootstrap.ok
fi
command -v aws >/dev/null || dnf install -y awscli
mkdir -p /data/spool/kafka

aws s3 cp "s3://$DEPLOY_BUCKET/$RELEASE_KEY" /tmp/urt-lt-server.tar.gz --region "$AWS_REGION"
rm -rf /opt/urt-lt/app/apps
mkdir -p /opt/urt-lt/app/apps/local-timetable
tar -xzf /tmp/urt-lt-server.tar.gz -C /opt/urt-lt/app/apps/local-timetable
chmod +x /opt/urt-lt/app/apps/local-timetable/deploy/aws/*.sh
if [[ ! -f /opt/urt-lt/env/server.env ]]; then
  printf 'TZ=Europe/London\n' > /opt/urt-lt/env/server.env
  echo "WARN: created /opt/urt-lt/env/server.env — add KAFKA_* before enabling consumer"
fi
# Reclaim unused Docker images/cache before building.
docker image prune -af || true
docker builder prune -af || true

if [[ "$BACKEND" == "feed-recorder" ]]; then
  if [[ -z "$IMAGE_KEY" ]] && docker container inspect urt-lt-feed-recorder >/dev/null 2>&1; then
    echo "feed-recorder inputs unchanged and container already running; skipping image reload"
  else
    PULL_KEY="${IMAGE_KEY:-releases/feed-recorder-image-latest.tar.gz}"
    aws s3 cp "s3://$DEPLOY_BUCKET/$PULL_KEY" /tmp/urt-lt-feed-recorder-image.tar.gz --region "$AWS_REGION"
    gunzip -c /tmp/urt-lt-feed-recorder-image.tar.gz | docker load
    rm -f /tmp/urt-lt-feed-recorder-image.tar.gz
    ARCHIVE_BUCKET="$ARCHIVE_BUCKET" AWS_REGION="$AWS_REGION" STOP_TS_SERVER=1 SKIP_BUILD=1 \
      /opt/urt-lt/app/apps/local-timetable/deploy/aws/run-feed-recorder.sh
  fi
  AWS_REGION="$AWS_REGION" \
    /opt/urt-lt/app/apps/local-timetable/deploy/aws/install-feed-recorder-monitoring.sh
elif [[ "$BACKEND" == "ts" ]]; then
  # Rollback path: stop feed-recorder and its watchdog timer first so only one consumer holds KAFKA_GROUP_ID.
  systemctl disable --now urt-lt-feed-recorder-metrics.timer 2>/dev/null || true
  if docker container inspect urt-lt-feed-recorder >/dev/null 2>&1; then
    docker stop urt-lt-feed-recorder >/dev/null || true
    docker rm urt-lt-feed-recorder >/dev/null || true
  fi
  /opt/urt-lt/app/apps/local-timetable/deploy/aws/run-server.sh
else
  echo "unknown BACKEND: $BACKEND (expected feed-recorder or ts)" >&2
  exit 1
fi
