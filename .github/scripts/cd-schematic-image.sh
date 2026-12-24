#!/usr/bin/env bash
# Push the schematic image only when its inputs changed. Never starts a redraw.
# Needs: AWS credentials, docker buildx, ECR_URL, and FORCE=1 to rebuild anyway.
set -euo pipefail
: "${ECR_URL:?}"
region="${AWS_REGION:-eu-west-2}"
hash="$(bash "$(dirname "$0")/schematic-hash.sh")"
force="${FORCE:-0}"

if [[ "$force" != 1 ]] && aws ecr describe-images --region "$region" \
    --repository-name "${ECR_URL#*/}" --image-ids "imageTag=$hash" >/dev/null 2>&1; then
  echo "Schematic inputs unchanged (${hash:0:12}). Skipped."
  exit 0
fi

account="${ECR_URL%%.*}"
aws ecr get-login-password --region "$region" | docker login --username AWS --password-stdin "$account.dkr.ecr.$region.amazonaws.com"
# The hash tag is written only after the Lambda points at the new image, so a failed update is retried.
docker buildx build --platform linux/arm64 --provenance=false --sbom=false --push \
  -f apps/local-timetable/server/lambda/schematic_process/Dockerfile \
  -t "$ECR_URL:pending" apps/local-timetable/server
digest="$(aws ecr describe-images --region "$region" --repository-name "${ECR_URL#*/}" \
  --image-ids imageTag=pending --query 'imageDetails[0].imageDigest' --output text)"

if aws lambda get-function --region "$region" --function-name urt-lt-schematic-process >/dev/null 2>&1; then
  aws lambda update-function-code --region "$region" --function-name urt-lt-schematic-process \
    --image-uri "$ECR_URL@$digest" >/dev/null
  aws lambda wait function-updated --region "$region" --function-name urt-lt-schematic-process
fi

manifest="$(aws ecr batch-get-image --region "$region" --repository-name "${ECR_URL#*/}" \
  --image-ids "imageDigest=$digest" --query 'images[0].imageManifest' --output text)"
aws ecr put-image --region "$region" --repository-name "${ECR_URL#*/}" --image-tag "$hash" --image-manifest "$manifest" >/dev/null
aws ecr put-image --region "$region" --repository-name "${ECR_URL#*/}" --image-tag latest --image-manifest "$manifest" >/dev/null
echo "Schematic image shipped (${hash:0:12})."
