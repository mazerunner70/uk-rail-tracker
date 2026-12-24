#!/usr/bin/env bash
# Runs on the server, as root, through SSM. Arguments: deploy bucket, release key, region.
set -euo pipefail
bucket="$1"
key="$2"
region="$3"
aws s3 cp "s3://$bucket/$key" /tmp/urt-lt-server.tar.gz --region "$region"
rm -rf /opt/urt-lt/app/apps
mkdir -p /opt/urt-lt/app/apps/local-timetable
tar -xzf /tmp/urt-lt-server.tar.gz -C /opt/urt-lt/app/apps/local-timetable
chmod +x /opt/urt-lt/app/apps/local-timetable/deploy/aws/*.sh
/opt/urt-lt/app/apps/local-timetable/deploy/aws/run-server.sh
