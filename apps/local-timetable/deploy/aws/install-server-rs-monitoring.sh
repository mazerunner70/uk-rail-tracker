#!/usr/bin/env bash
# Install and enable the 5-minute systemd timer that publishes server-rs
# HTTP health/status metrics to CloudWatch. Idempotent.
set -euo pipefail

if [[ "$(id -u)" -ne 0 ]]; then
  echo "run as root (SSM / sudo)" >&2
  exit 1
fi

SCRIPT_SRC="${SCRIPT_SRC:-/opt/urt-lt/app/apps/local-timetable/deploy/aws/publish-server-rs-metrics.sh}"
SCRIPT_DEST="/opt/urt-lt/publish-server-rs-metrics.sh"
AWS_REGION="${AWS_REGION:-eu-west-2}"
CW_NAMESPACE="${CW_NAMESPACE:-urt-lt/server-rs}"
HEALTH_URL="${HEALTH_URL:-http://127.0.0.1:8086/health}"

if [[ ! -f "${SCRIPT_SRC}" ]]; then
  echo "missing metrics script at ${SCRIPT_SRC}" >&2
  exit 1
fi

mkdir -p /opt/urt-lt /var/lib/urt-lt
cp -f "${SCRIPT_SRC}" "${SCRIPT_DEST}"
chmod 755 "${SCRIPT_DEST}"

cat > /etc/systemd/system/urt-lt-server-rs-metrics.service <<EOF
[Unit]
Description=Publish server-rs HTTP health metrics to CloudWatch
After=docker.service network-online.target
Wants=network-online.target

[Service]
Type=oneshot
Environment=AWS_REGION=${AWS_REGION}
Environment=CW_NAMESPACE=${CW_NAMESPACE}
Environment=HEALTH_URL=${HEALTH_URL}
ExecStart=${SCRIPT_DEST}
EOF

cat > /etc/systemd/system/urt-lt-server-rs-metrics.timer <<'EOF'
[Unit]
Description=Run server-rs CloudWatch HTTP health check every 5 minutes

[Timer]
OnBootSec=60s
OnUnitActiveSec=5min
AccuracySec=15s
Unit=urt-lt-server-rs-metrics.service

[Install]
WantedBy=timers.target
EOF

systemctl daemon-reload
systemctl enable --now urt-lt-server-rs-metrics.timer
systemctl start urt-lt-server-rs-metrics.service || true

echo "installed urt-lt-server-rs-metrics.timer (namespace=${CW_NAMESPACE}, url=${HEALTH_URL})"
