#!/usr/bin/env bash
# Runs on the server, as root, through SSM.
# Needs DEPLOY_BUCKET, RELEASE_KEY and AWS_REGION in the environment.
# Optional: BACKEND=rust|feed-recorder|ts (default feed-recorder), ARCHIVE_BUCKET.
set -euo pipefail
: "${DEPLOY_BUCKET:?}" "${RELEASE_KEY:?}" "${AWS_REGION:?}"
BACKEND="${BACKEND:-feed-recorder}"
ARCHIVE_BUCKET="${ARCHIVE_BUCKET:-}"
IMAGE_KEY="${IMAGE_KEY:-}"
SERVER_RS_IMAGE_KEY="${SERVER_RS_IMAGE_KEY:-}"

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
mkdir -p /opt/urt-lt/env
chmod 700 /opt/urt-lt/env
has_kafka_env=1
for var in KAFKA_BOOTSTRAP_SERVERS KAFKA_CONSUMER_KEY KAFKA_CONSUMER_SECRET KAFKA_GROUP_ID KAFKA_TOPIC_JSON; do
  if [[ -z "${!var:-}" ]]; then
    has_kafka_env=0
    break
  fi
done
if [[ "$has_kafka_env" -eq 1 ]]; then
  env_tmp="/opt/urt-lt/env/server.env.tmp"
  {
    printf 'TZ=Europe/London\n'
    printf 'KAFKA_BOOTSTRAP_SERVERS=%s\n' "$KAFKA_BOOTSTRAP_SERVERS"
    printf 'KAFKA_CONSUMER_KEY=%s\n' "$KAFKA_CONSUMER_KEY"
    printf 'KAFKA_CONSUMER_SECRET=%s\n' "$KAFKA_CONSUMER_SECRET"
    printf 'KAFKA_GROUP_ID=%s\n' "$KAFKA_GROUP_ID"
    printf 'KAFKA_TOPIC_JSON=%s\n' "$KAFKA_TOPIC_JSON"
    if [[ -n "${KAFKA_SSL_CA_LOCATION:-}" ]]; then
      printf 'KAFKA_SSL_CA_LOCATION=%s\n' "$KAFKA_SSL_CA_LOCATION"
    fi
  } > "$env_tmp"
  chmod 600 "$env_tmp"
  mv -f "$env_tmp" /opt/urt-lt/env/server.env
  echo "wrote /opt/urt-lt/env/server.env from deploy secrets"
elif [[ "$BACKEND" == "feed-recorder" || "$BACKEND" == "rust" ]]; then
  echo "ERROR: missing required KAFKA_* environment variables for $BACKEND" >&2
  exit 1
elif [[ ! -f /opt/urt-lt/env/server.env ]]; then
  printf 'TZ=Europe/London\n' > /opt/urt-lt/env/server.env
  chmod 600 /opt/urt-lt/env/server.env
  echo "WARN: created /opt/urt-lt/env/server.env — add KAFKA_* before enabling consumer"
fi
# Reclaim unused Docker images/cache before building.
docker image prune -af || true
docker builder prune -af || true

if [[ "$BACKEND" == "feed-recorder" || "$BACKEND" == "rust" ]]; then
  if [[ -z "$IMAGE_KEY" ]] && docker container inspect urt-lt-feed-recorder >/dev/null 2>&1; then
    echo "feed-recorder inputs unchanged and container already running; reloading with updated env"
    ARCHIVE_BUCKET="$ARCHIVE_BUCKET" AWS_REGION="$AWS_REGION" STOP_TS_SERVER=1 SKIP_BUILD=1 \
      /opt/urt-lt/app/apps/local-timetable/deploy/aws/run-feed-recorder.sh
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

  if [[ "$BACKEND" == "rust" ]]; then
    if [[ -z "$SERVER_RS_IMAGE_KEY" ]] && docker container inspect urt-lt-server-rs >/dev/null 2>&1; then
      echo "server-rs inputs unchanged and container already running; reloading"
      ARCHIVE_BUCKET="$ARCHIVE_BUCKET" AWS_REGION="$AWS_REGION" STOP_TS_SERVER=1 SKIP_BUILD=1 \
        /opt/urt-lt/app/apps/local-timetable/deploy/aws/run-server-rs.sh
    else
      RS_PULL_KEY="${SERVER_RS_IMAGE_KEY:-releases/server-rs-image-latest.tar.gz}"
      aws s3 cp "s3://$DEPLOY_BUCKET/$RS_PULL_KEY" /tmp/urt-lt-server-rs-image.tar.gz --region "$AWS_REGION"
      gunzip -c /tmp/urt-lt-server-rs-image.tar.gz | docker load
      rm -f /tmp/urt-lt-server-rs-image.tar.gz
      ARCHIVE_BUCKET="$ARCHIVE_BUCKET" AWS_REGION="$AWS_REGION" STOP_TS_SERVER=1 SKIP_BUILD=1 \
        /opt/urt-lt/app/apps/local-timetable/deploy/aws/run-server-rs.sh
    fi
    AWS_REGION="$AWS_REGION" \
      /opt/urt-lt/app/apps/local-timetable/deploy/aws/install-server-rs-monitoring.sh
  fi
elif [[ "$BACKEND" == "ts" ]]; then
  # Rollback path: stop feed-recorder, server-rs, and their timers first so only one consumer holds KAFKA_GROUP_ID.
  systemctl disable --now urt-lt-feed-recorder-metrics.timer 2>/dev/null || true
  systemctl disable --now urt-lt-server-rs-metrics.timer 2>/dev/null || true
  if docker container inspect urt-lt-server-rs >/dev/null 2>&1; then
    docker stop urt-lt-server-rs >/dev/null || true
    docker rm urt-lt-server-rs >/dev/null || true
  fi
  if docker container inspect urt-lt-feed-recorder >/dev/null 2>&1; then
    docker stop urt-lt-feed-recorder >/dev/null || true
    docker rm urt-lt-feed-recorder >/dev/null || true
  fi
  /opt/urt-lt/app/apps/local-timetable/deploy/aws/run-server.sh
else
  echo "unknown BACKEND: $BACKEND (expected rust, feed-recorder, or ts)" >&2
  exit 1
fi
