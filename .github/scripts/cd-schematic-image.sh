#!/usr/bin/env bash
# Push the schematic image only when its inputs changed. Never starts a redraw.
# Needs: AWS credentials, docker buildx, ECR_URL. FORCE=1 rebuilds anyway.
# FN_NAME defaults to the Lambda name used by the stack.
set -euo pipefail
: "${ECR_URL:?}"
region="${AWS_REGION:-eu-west-2}"
fn_name="${FN_NAME:-urt-lt-schematic-process}"
hash="$(bash "$(dirname "$0")/schematic-hash.sh")"
force="${FORCE:-0}"
repo="${ECR_URL#*/}"

if [[ "$force" != 1 ]] && aws ecr describe-images --region "$region" \
    --repository-name "$repo" --image-ids "imageTag=$hash" >/dev/null 2>&1; then
  echo "Schematic inputs unchanged (${hash:0:12}). Skipped."
  exit 0
fi

account="${ECR_URL%%.*}"
aws ecr get-login-password --region "$region" | docker login --username AWS --password-stdin "$account.dkr.ecr.$region.amazonaws.com"
# The hash tag is written only after the Lambda points at the new image, so a failed update is retried.
docker buildx build --platform linux/arm64 --provenance=false --sbom=false --push \
  -f apps/local-timetable/server/lambda/schematic_process/Dockerfile \
  -t "$ECR_URL:pending" apps/local-timetable/server
digest="$(aws ecr describe-images --region "$region" --repository-name "$repo" \
  --image-ids imageTag=pending --query 'imageDetails[0].imageDigest' --output text)"

lambda_err="$(mktemp)"
if aws lambda get-function --region "$region" --function-name "$fn_name" >/dev/null 2>"$lambda_err"; then
  aws lambda update-function-code --region "$region" --function-name "$fn_name" \
    --image-uri "$ECR_URL@$digest" >/dev/null
  aws lambda wait function-updated --region "$region" --function-name "$fn_name"
elif ! grep -q 'ResourceNotFoundException' "$lambda_err"; then
  echo "Could not read the schematic function."
  exit 1
fi

manifest="$(aws ecr batch-get-image --region "$region" --repository-name "$repo" \
  --image-ids "imageDigest=$digest" --output json | jq -r '.images[0].imageManifest')"
[[ -n "$manifest" && "$manifest" != null ]] || { echo "The pushed schematic image could not be read back."; exit 1; }
aws ecr put-image --region "$region" --repository-name "$repo" --image-tag "$hash" --image-manifest "$manifest" >/dev/null
aws ecr put-image --region "$region" --repository-name "$repo" --image-tag latest --image-manifest "$manifest" >/dev/null
echo "Schematic image shipped (${hash:0:12})."
