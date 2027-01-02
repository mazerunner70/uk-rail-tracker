#!/usr/bin/env bash
# Push the Rust metro-layout image only when its inputs changed.
# Needs: AWS credentials, docker, ECR_URL. FORCE=1 rebuilds anyway.
# FN_NAME defaults to urt-lt-metro-layout.
set -euo pipefail
: "${ECR_URL:?}"
region="${AWS_REGION:-eu-west-2}"
fn_name="${FN_NAME:-urt-lt-metro-layout}"
hash="$(bash "$(dirname "$0")/metro-layout-hash.sh")"
force="${FORCE:-0}"
repo="${ECR_URL#*/}"

if [[ "$force" != 1 ]] && aws ecr describe-images --region "$region" \
    --repository-name "$repo" --image-ids "imageTag=$hash" >/dev/null 2>&1; then
  echo "metro-layout inputs unchanged (${hash:0:12}). Skipped."
  exit 0
fi

account="${ECR_URL%%.*}"
aws ecr get-login-password --region "$region" | docker login --username AWS --password-stdin "$account.dkr.ecr.$region.amazonaws.com"

# Build natively on ubuntu-24.04-arm (or via buildx); tag with hash only after Lambda update succeeds.
docker buildx build --platform linux/arm64 --provenance=false --sbom=false --push \
  -f apps/local-timetable/server-rs/crates/metro-layout/Dockerfile \
  -t "$ECR_URL:pending" apps/local-timetable/server-rs/crates/metro-layout

digest="$(aws ecr describe-images --region "$region" --repository-name "$repo" \
  --image-ids imageTag=pending --query 'imageDetails[0].imageDigest' --output text)"

lambda_err="$(mktemp)"
if aws lambda get-function --region "$region" --function-name "$fn_name" >/dev/null 2>"$lambda_err"; then
  aws lambda update-function-code --region "$region" --function-name "$fn_name" \
    --image-uri "$ECR_URL@$digest" >/dev/null
  aws lambda wait function-updated --region "$region" --function-name "$fn_name"
elif ! grep -q 'ResourceNotFoundException' "$lambda_err"; then
  echo "Could not read the metro-layout function."
  exit 1
fi

manifest="$(aws ecr batch-get-image --region "$region" --repository-name "$repo" \
  --image-ids "imageDigest=$digest" --output json | jq -r '.images[0].imageManifest')"
[[ -n "$manifest" && "$manifest" != null ]] || { echo "The pushed metro-layout image could not be read back."; exit 1; }
aws ecr put-image --region "$region" --repository-name "$repo" --image-tag "$hash" --image-manifest "$manifest" >/dev/null
aws ecr put-image --region "$region" --repository-name "$repo" --image-tag latest --image-manifest "$manifest" >/dev/null
echo "metro-layout image shipped (${hash:0:12})."
