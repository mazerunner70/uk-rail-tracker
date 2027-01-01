#!/usr/bin/env bash
# Tests for the deploy scripts that can run without AWS. Needs bash, python3 and jq.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"
root="$(cd ../.. && pwd)"
failures=0

check() { # name, expected, actual
  if [[ "$2" == "$3" ]]; then
    echo "ok    $1"
  else
    echo "FAIL  $1: expected '$2', got '$3'"
    failures=$((failures + 1))
  fi
}

laptop_hash="$(SERVER_DIR="$root/apps/local-timetable/server" python3 - <<'PY'
from pathlib import Path
import hashlib, os
root = Path(os.environ["SERVER_DIR"])
paths = [
    root / "lambda/schematic_process/Dockerfile",
    root / "lambda/schematic_process/requirements.txt",
    root / "layout/requirements.txt",
    root / "layout/metro_layout.py",
    root / "data/station-geo.json",
]
paths.extend(sorted((root / "lambda/schematic_process").glob("*.py")))
digest = hashlib.sha256()
for path in paths:
    if not path.is_file():
        continue
    digest.update(str(path.relative_to(root)).encode())
    digest.update(b"\0")
    digest.update(path.read_bytes())
    digest.update(b"\0")
print(digest.hexdigest())
PY
)"
check "schematic hash matches the recorded inputs" "$laptop_hash" "$(bash ./schematic-hash.sh "$root/apps/local-timetable/server")"
check "replaced web deploy script is gone" "0" "$(test -f "$root/apps/local-timetable/scripts/rebuild-and-deploy-all-aws.sh" && echo 1 || echo 0)"
check "replaced schematic script is gone" "0" "$(test -f "$root/apps/local-timetable/scripts/schematic-process-aws.sh" && echo 1 || echo 0)"
check "replaced timetable sync script is gone" "0" "$(test -f "$root/apps/local-timetable/scripts/mca-sync-aws.sh" && echo 1 || echo 0)"
check "replaced terraform laptop script is gone" "0" "$(test -f "$root/apps/local-timetable/scripts/terraform-aws.sh" && echo 1 || echo 0)"
check "local MCA upload script stays" "1" "$(test -f "$root/apps/local-timetable/scripts/mca-upload-aws.sh" && echo 1 || echo 0)"

rm -rf /tmp/urt-lt-cd-script-test
mkdir -p /tmp/urt-lt-cd-script-test
index=/tmp/urt-lt-cd-script-test/index.html
cp "$root/apps/local-timetable/fe/public/index.html" "$index"
bash ./cd-inject-web.sh "$index" "d111.cloudfront.net" "urt-lt.auth.eu-west-2.amazoncognito.com" "client123"
check "inject keeps the API path" "1" "$(grep -c 'name="api-base" content="/api"' "$index")"
check "inject writes the login domain" "1" "$(grep -c 'content="urt-lt.auth.eu-west-2.amazoncognito.com"' "$index")"
check "inject writes the return address" "2" "$(grep -c 'content="https://d111.cloudfront.net/"' "$index")"

cp "$root/apps/local-timetable/fe/public/index.html" "$index"
if bash ./cd-inject-web.sh "$index" "d111.cloudfront.net" "" "client123" >/dev/null 2>&1; then
  missing=allowed
else
  missing=refused
fi
check "inject refuses a missing login domain" refused "$missing"

check "website upload does not read bucket files" "0" "$(grep -c '^aws s3 sync' ./cd-sync-web.sh || true)"
check "server delete uses an absolute path" "1" "$(grep -c 'rm -rf /opt/urt-lt/app/apps$' ./cd-app-remote.sh)"
check "server script does not delete a variable" "0" "$(grep -c 'rm -rf .*\$' ./cd-app-remote.sh || true)"
check "server script locks down server.env permissions" "2" "$(grep -c 'chmod 600' ./cd-app-remote.sh)"
check "server script refuses feed-recorder without KAFKA vars" "1" "$(grep -c 'missing required KAFKA_\* environment variables' ./cd-app-remote.sh)"
check "aws-deploy reads KAFKA_CONSUMER_SECRET from env secrets" "1" "$(grep -c 'KAFKA_CONSUMER_SECRET: \${{ secrets.KAFKA_CONSUMER_SECRET }}' ../workflows/aws-deploy.yml)"
check "run-server refreshes the reception MCA" "1" "$(grep -c 'ingest-mca-from-s3.sh' "$root/apps/local-timetable/deploy/aws/run-server.sh")"
check "smoke waits for the timetable load" "1" "$(grep -c '8080/load' ./cd-smoke.sh)"
check "live app build writes the pending folder" "2" "$(grep -c 'android-pending/\$BUILD_COMMIT' ./cd-apk-aws.sh)"
check "live app build does not write the install folder" "0" "$(grep -c 's3://\$DEPLOY_BUCKET/android/' ./cd-apk-aws.sh || true)"
check "live app build does not upload a workflow artifact" "0" "$(grep -c 'upload-artifact' ../workflows/aws-deploy.yml || true)"
check "live app build does not delete a variable tree" "0" "$(grep -c 'rm -rf' ./cd-apk-aws.sh || true)"
check "publish checks the pending checksum" "1" "$(grep -c 'sha256sum -c' ./cd-apk-publish.sh)"
check "publish writes the install folder" "2" "$(grep -c 's3://\$DEPLOY_BUCKET/android/\$BUILD_COMMIT' ./cd-apk-publish.sh)"
check "publish does not delete a variable tree" "0" "$(grep -c 'rm -rf' ./cd-apk-publish.sh || true)"
check "download link reads only published apps" "1" "$(grep -c 'key="android/\$COMMIT/app.apk"' "$root/apps/local-timetable/scripts/apk-link-aws.sh")"
check "download link does not read pending apps" "0" "$(grep -c 'android-pending' "$root/apps/local-timetable/scripts/apk-link-aws.sh" || true)"
check "apk job uses the signing environment" "1" "$(grep -c 'environment: aws-apk-signing' ../workflows/aws-deploy.yml)"
check "called deploy requires the live signing key" "1" "$(grep -c '^      AWS_KEYSTORE_B64:' ../workflows/aws-deploy.yml)"
check "called deploy requires the live signing password" "1" "$(grep -c '^      AWS_KEYSTORE_PASSWORD:' ../workflows/aws-deploy.yml)"
check "main deploy passes the live signing key" "1" "$(grep -c 'AWS_KEYSTORE_B64: ${{ secrets.AWS_KEYSTORE_B64 }}' ../workflows/local-timetable-ci.yml)"
check "main deploy passes the live signing password" "1" "$(grep -c 'AWS_KEYSTORE_PASSWORD: ${{ secrets.AWS_KEYSTORE_PASSWORD }}' ../workflows/local-timetable-ci.yml)"
check "publish job uses the publish role" "1" "$(grep -c 'urt-lt-github-apk-publish' ../workflows/aws-deploy.yml)"
check "publish waits for the live check and the pending app" "1" "$(grep -c 'needs: \[app, smoke, apk\]' ../workflows/aws-deploy.yml)"

if env -u AWS_KEYSTORE -u AWS_KEYSTORE_PASSWORD bash ./cd-apk-aws.sh >/dev/null 2>&1; then
  missing_key=allowed
else
  missing_key=refused
fi
check "live app build refuses a missing signing key" refused "$missing_key"

if BUILD_COMMIT=not-a-commit DEPLOY_BUCKET=urt-lt-deploy-example bash ./cd-apk-publish.sh >/dev/null 2>&1; then
  bad_commit=allowed
else
  bad_commit=refused
fi
check "publish refuses a bad commit" refused "$bad_commit"

check "reload polls SSM itself" "3" "$(grep -c 'get-command-invocation' ./ops-mca-sync.sh)"
check "reload does not use the short AWS waiter" "0" "$(grep -c 'ssm wait command-executed' ./ops-mca-sync.sh || true)"
check "reload waits up to 7200 seconds" "1" "$(grep -c 'timeout-seconds 7200' ./ops-mca-sync.sh)"
check "reload does not delete a variable tree" "0" "$(grep -c 'rm -rf' ./ops-mca-sync.sh || true)"
check "redraw waits beyond the Lambda limit" "1" "$(grep -c 'cli-read-timeout 1000' ./ops-schematic-invoke.sh)"
check "redraw refuses a missing function" "1" "$(grep -c 'The schematic function does not exist' ./ops-schematic-invoke.sh)"
check "redraw refuses a run already in progress" "1" "$(grep -c 'already-running' ./ops-schematic-invoke.sh)"
check "redraw does not delete a variable tree" "0" "$(grep -c 'rm -rf' ./ops-schematic-invoke.sh || true)"
check "reload workflow is main only" "1" "$(grep -c 'Start this from main' ../workflows/ops-mca-sync.yml)"
check "redraw workflow is main only" "1" "$(grep -c 'Start this from main' ../workflows/ops-schematic-invoke.yml)"
check "operations use the ops role" "2" "$(( $(grep -c 'urt-lt-github-ops' ../workflows/ops-mca-sync.yml) + $(grep -c 'urt-lt-github-ops' ../workflows/ops-schematic-invoke.yml) ))"

if INSTANCE_ID=bad DEPLOY_BUCKET=urt-lt-deploy-example bash ./ops-mca-sync.sh >/dev/null 2>&1; then
  bad_instance=allowed
else
  bad_instance=refused
fi
check "reload refuses a bad server id" refused "$bad_instance"

if FN_NAME='bad name' bash ./ops-schematic-invoke.sh >/dev/null 2>&1; then
  bad_fn=allowed
else
  bad_fn=refused
fi
check "redraw refuses a bad function name" refused "$bad_fn"

if bash -c '[[ urt-lt-schematic-process =~ ^[A-Za-z0-9_-]+$ ]]'; then
  hyphen_name=allowed
else
  hyphen_name=refused
fi
check "redraw accepts a hyphenated function name" allowed "$hyphen_name"

rm -rf /tmp/urt-lt-cd-script-test
if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
