#!/usr/bin/env bash
# Runs on the server, as root, through SSM.
# Needs DEPLOY_BUCKET, RELEASE_KEY and AWS_REGION in the environment.
set -euo pipefail
: "${DEPLOY_BUCKET:?}" "${RELEASE_KEY:?}" "${AWS_REGION:?}"

if [[ ! -f /opt/urt-lt/bootstrap.ok ]]; then
  dnf install -y docker git awscli
  systemctl enable --now docker
  mkdir -p /db /mca /opt/urt-lt/env /opt/urt-lt/app
  echo ok > /opt/urt-lt/bootstrap.ok
fi
command -v aws >/dev/null || dnf install -y awscli

aws s3 cp "s3://$DEPLOY_BUCKET/$RELEASE_KEY" /tmp/urt-lt-server.tar.gz --region "$AWS_REGION"
rm -rf /opt/urt-lt/app/apps
mkdir -p /opt/urt-lt/app/apps/local-timetable
tar -xzf /tmp/urt-lt-server.tar.gz -C /opt/urt-lt/app/apps/local-timetable
chmod +x /opt/urt-lt/app/apps/local-timetable/deploy/aws/*.sh
if [[ ! -f /opt/urt-lt/env/server.env ]]; then
  printf 'TZ=Europe/London\n' > /opt/urt-lt/env/server.env
  echo "WARN: created /opt/urt-lt/env/server.env — add KAFKA_* before enabling consumer"
fi
/opt/urt-lt/app/apps/local-timetable/deploy/aws/run-server.sh
