#!/usr/bin/env bash
# Build the live phone app and leave it pending. Contract: docs/impl/v0.55/README.md.
set -euo pipefail

: "${AWS_KEYSTORE:?}" "${AWS_KEYSTORE_PASSWORD:?}" "${VERSION_CODE:?}" "${BUILD_COMMIT:?}"
: "${AWS_API_BASE_URL:?}" "${COGNITO_DOMAIN:?}" "${COGNITO_CLIENT_ID:?}" "${DEPLOY_BUCKET:?}"

for value in "$AWS_API_BASE_URL" "$COGNITO_DOMAIN" "$COGNITO_CLIENT_ID" "$DEPLOY_BUCKET" "$BUILD_COMMIT"; do
  [[ "$value" != *'"'* && "$value" != *$'\n'* ]] || { echo "An app setting contains a character that cannot be built in."; exit 1; }
done
[[ "$VERSION_CODE" =~ ^[1-9][0-9]*$ ]] || { echo "The version number is not usable."; exit 1; }
[[ "$BUILD_COMMIT" =~ ^[0-9a-f]{40}$ ]] || { echo "The commit is not usable."; exit 1; }
[[ "$DEPLOY_BUCKET" =~ ^[a-z0-9.-]+$ ]] || { echo "The deploy bucket name is not usable."; exit 1; }
[[ -f "$AWS_KEYSTORE" ]] || { echo "The signing key file is missing."; exit 1; }

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
(
  cd "$root/apps/local-timetable/android"
  ./gradlew :app:assembleAws
)

apk="$root/apps/local-timetable/android/app/build/outputs/apk/aws/app-aws.apk"
[[ -f "$apk" ]] || { echo "The live app build produced no signed APK."; exit 1; }

work="${RUNNER_TEMP:-/tmp}/urt-lt-apk-aws"
mkdir -p "$work"
cleanup() {
  rm -f /tmp/urt-lt-apk-aws/app.apk /tmp/urt-lt-apk-aws/app.apk.sha256
  if [[ -n "${RUNNER_TEMP:-}" ]]; then
    rm -f "$RUNNER_TEMP/urt-lt-apk-aws/app.apk" "$RUNNER_TEMP/urt-lt-apk-aws/app.apk.sha256"
  fi
}
trap cleanup EXIT
cp "$apk" "$work/app.apk"
(cd "$work" && sha256sum app.apk > app.apk.sha256)
aws s3 cp "$work/app.apk" "s3://$DEPLOY_BUCKET/android-pending/$BUILD_COMMIT/app.apk"
aws s3 cp "$work/app.apk.sha256" "s3://$DEPLOY_BUCKET/android-pending/$BUILD_COMMIT/app.apk.sha256"
echo "The live app is pending for $BUILD_COMMIT."
