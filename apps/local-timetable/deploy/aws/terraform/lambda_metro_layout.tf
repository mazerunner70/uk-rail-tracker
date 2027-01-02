# Separate Rust metro-layout Lambda (good_lp + HiGHS, arm64).
# Replaces the legacy Python schematic Lambda S3 trigger (switched off via
# enable_reception_s3_notification = false) while leaving that resource intact
# for rollback.

resource "aws_ecr_repository" "metro_layout" {
  name                 = "${local.name}-metro-layout"
  image_tag_mutability = "MUTABLE"

  image_scanning_configuration {
    scan_on_push = false
  }

  depends_on = [aws_iam_role_policy.github["apply"]]
}

resource "aws_ecr_lifecycle_policy" "metro_layout" {
  repository = aws_ecr_repository.metro_layout.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep last 5 images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 5
      }
      action = { type = "expire" }
    }]
  })
}

data "aws_iam_policy_document" "metro_layout_lambda_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["lambda.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "metro_layout_lambda" {
  name               = "${local.name}-metro-layout-lambda"
  assume_role_policy = data.aws_iam_policy_document.metro_layout_lambda_assume.json
}

data "aws_iam_policy_document" "metro_layout_lambda" {
  statement {
    sid = "Logs"
    actions = [
      "logs:CreateLogGroup",
      "logs:CreateLogStream",
      "logs:PutLogEvents",
    ]
    resources = ["arn:aws:logs:${data.aws_region.current.name}:${local.account_id}:*"]
  }

  statement {
    sid = "ArtifactsReadWrite"
    actions = [
      "s3:GetObject",
      "s3:PutObject",
      "s3:ListBucket",
    ]
    resources = [
      aws_s3_bucket.mca.arn,
      "${aws_s3_bucket.mca.arn}/*",
      aws_s3_bucket.feed_archive.arn,
      "${aws_s3_bucket.feed_archive.arn}/*",
    ]
  }
}

resource "aws_iam_role_policy" "metro_layout_lambda" {
  name   = "${local.name}-metro-layout-lambda"
  role   = aws_iam_role.metro_layout_lambda.id
  policy = data.aws_iam_policy_document.metro_layout_lambda.json
}

resource "aws_cloudwatch_log_group" "metro_layout_lambda" {
  name              = "/aws/lambda/${local.name}-metro-layout"
  retention_in_days = 14
}

resource "aws_lambda_function" "metro_layout" {
  function_name = "${local.name}-metro-layout"
  role          = aws_iam_role.metro_layout_lambda.arn
  package_type  = "Image"
  image_uri     = "${aws_ecr_repository.metro_layout.repository_url}:${var.metro_layout_lambda_image_tag}"
  architectures = ["arm64"]
  timeout       = 900
  memory_size   = 3008

  environment {
    variables = {
      ARTIFACT_BUCKET             = aws_s3_bucket.mca.bucket
      TOC_ALLOWLIST               = var.metro_layout_tocs
      METRO_LAYOUT_TIME_LIMIT_SEC = "840"
    }
  }

  depends_on = [aws_cloudwatch_log_group.metro_layout_lambda]

  lifecycle {
    # Image is pushed by .github/scripts/cd-metro-layout-image.sh only when inputs change.
    ignore_changes = [image_uri]
  }
}
