#!/usr/bin/env bash
# Make the website bucket match the built screen. The deploy role can list, write and delete
# those files. It cannot read them, so this does not use `aws s3 sync`.
# Needs FE_BUCKET and DIST.
set -euo pipefail
: "${FE_BUCKET:?}" "${DIST:?}"
[[ -d "$DIST" ]] || { echo "The web build produced no dist folder."; exit 1; }
[[ -f "$DIST/index.html" ]] || { echo "The web build produced no index.html."; exit 1; }

aws s3 cp "$DIST" "s3://$FE_BUCKET/" --recursive

listing="$(aws s3api list-objects-v2 --bucket "$FE_BUCKET" --output json)"
truncated="$(python3 -c 'import json,sys; print(json.load(sys.stdin).get("IsTruncated", False))' <<<"$listing")"
[[ "$truncated" == False ]] || { echo "The website bucket listing was incomplete."; exit 1; }
remote="$(python3 -c 'import json,sys; print(" ".join(item["Key"] for item in json.load(sys.stdin).get("Contents") or []))' <<<"$listing")"
python3 - "$DIST" "$remote" <<'PY' > /tmp/urt-lt-fe-stale-keys
from pathlib import Path
import sys

dist = Path(sys.argv[1])
local = {str(path.relative_to(dist)) for path in dist.rglob("*") if path.is_file()}
remote = [] if sys.argv[2] in ("", "None") else sys.argv[2].split()
for key in remote:
    if key not in local:
        print(key)
PY

while IFS= read -r key; do
  [[ -n "$key" ]] || continue
  aws s3 rm "s3://$FE_BUCKET/$key"
done < /tmp/urt-lt-fe-stale-keys
rm -f /tmp/urt-lt-fe-stale-keys
