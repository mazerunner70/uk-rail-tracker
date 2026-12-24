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
check "schematic hash matches the laptop script" "$laptop_hash" "$(bash ./schematic-hash.sh "$root/apps/local-timetable/server")"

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
check "run-server refreshes the reception MCA" "1" "$(grep -c 'ingest-mca-from-s3.sh' "$root/apps/local-timetable/deploy/aws/run-server.sh")"
check "smoke waits for the timetable load" "1" "$(grep -c '8080/load' ./cd-smoke.sh)"

rm -rf /tmp/urt-lt-cd-script-test
if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
