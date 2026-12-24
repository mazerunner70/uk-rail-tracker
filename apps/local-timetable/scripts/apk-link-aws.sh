#!/usr/bin/env bash
# Print a short-lived download link for a published live app. Needs the operator's AWS login.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TF_DIR="${TF_DIR:-$ROOT/deploy/aws/terraform}"
COMMIT="${1:-}"
EXPIRES="${APK_LINK_SECONDS:-900}"

need() {
  command -v "$1" >/dev/null 2>&1 || { echo "missing required command: $1" >&2; exit 1; }
}
need aws
need terraform
need python3

bucket="$(terraform -chdir="$TF_DIR" output -raw s3_deploy_bucket)"
[[ -n "$bucket" && "$bucket" != null ]] || { echo "The deploy bucket output is missing." >&2; exit 1; }

if [[ -z "$COMMIT" ]]; then
  COMMIT="$(aws s3api list-objects-v2 --bucket "$bucket" --prefix android/ --output json \
    | python3 -c 'import json,sys
data=json.load(sys.stdin)
rows=[]
for item in data.get("Contents") or []:
    parts=item["Key"].split("/")
    if len(parts)==3 and parts[0]=="android" and parts[2]=="app.apk":
        rows.append((item["LastModified"], parts[1]))
print(sorted(rows)[-1][1] if rows else "")')"
fi
[[ "$COMMIT" =~ ^[0-9a-f]{40}$ ]] || { echo "No published live app was found." >&2; exit 1; }

key="android/$COMMIT/app.apk"
aws s3api head-object --bucket "$bucket" --key "$key" >/dev/null
aws s3 presign "s3://$bucket/$key" --expires-in "$EXPIRES"
echo "commit $COMMIT" >&2
echo "checksum s3://$bucket/android/$COMMIT/app.apk.sha256" >&2
