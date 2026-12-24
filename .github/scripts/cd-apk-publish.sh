#!/usr/bin/env bash
# Move a checked pending app into the install folder. Contract: docs/impl/v0.55/README.md.
set -euo pipefail

: "${DEPLOY_BUCKET:?}" "${BUILD_COMMIT:?}"
[[ "$BUILD_COMMIT" =~ ^[0-9a-f]{40}$ ]] || { echo "The commit is not usable."; exit 1; }
[[ "$DEPLOY_BUCKET" =~ ^[a-z0-9.-]+$ ]] || { echo "The deploy bucket name is not usable."; exit 1; }

work="${RUNNER_TEMP:-/tmp}/urt-lt-apk-publish"
mkdir -p "$work"
cleanup() {
  rm -f /tmp/urt-lt-apk-publish/app.apk /tmp/urt-lt-apk-publish/app.apk.sha256
  if [[ -n "${RUNNER_TEMP:-}" ]]; then
    rm -f "$RUNNER_TEMP/urt-lt-apk-publish/app.apk" "$RUNNER_TEMP/urt-lt-apk-publish/app.apk.sha256"
  fi
}
trap cleanup EXIT
aws s3 cp "s3://$DEPLOY_BUCKET/android-pending/$BUILD_COMMIT/app.apk" "$work/app.apk"
aws s3 cp "s3://$DEPLOY_BUCKET/android-pending/$BUILD_COMMIT/app.apk.sha256" "$work/app.apk.sha256"
(cd "$work" && sha256sum -c app.apk.sha256)
aws s3 cp "$work/app.apk" "s3://$DEPLOY_BUCKET/android/$BUILD_COMMIT/app.apk"
aws s3 cp "$work/app.apk.sha256" "s3://$DEPLOY_BUCKET/android/$BUILD_COMMIT/app.apk.sha256"
aws s3 rm "s3://$DEPLOY_BUCKET/android-pending/$BUILD_COMMIT/app.apk"
aws s3 rm "s3://$DEPLOY_BUCKET/android-pending/$BUILD_COMMIT/app.apk.sha256"
echo "The live app is published for $BUILD_COMMIT."
