# GitHub Actions access: short-lived roles through OIDC, one per kind of job.
# No AWS key is stored in GitHub. Decisions: docs/kdd/009-ci-cd.md, section 5.
#
# The Environments named here must exist in GitHub, limited to `main`, BEFORE these roles do.
# GitHub creates a missing Environment on first use, with no protection.

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

locals {
  region = data.aws_region.current.name

  state_bucket_arn = "arn:aws:s3:::tfstate-${local.account_id}"
  state_key        = "urt/local-timetable/aws/terraform.tfstate"
  state_lock_id    = "tfstate-${local.account_id}/${local.state_key}"
  state_table_arn  = "arn:aws:dynamodb:${local.region}:${local.account_id}:table/tfstate-lock-${local.account_id}"

  # Written out, so the plan can show the policies that use it before it exists.
  github_provider_arn = "arn:aws:iam::${local.account_id}:oidc-provider/token.actions.githubusercontent.com"

  schematic_lambda_arn    = aws_lambda_function.schematic.arn
  metro_layout_lambda_arn = "arn:aws:lambda:${local.region}:${local.account_id}:function:${local.name}-metro-layout"
  run_shell_document      = "arn:aws:ssm:${local.region}::document/AWS-RunShellScript"

  # `subjects` are who GitHub says the job is. A pull request from a fork cannot get a token at all.
  github_roles = {
    plan = {
      subjects = ["pull_request", "ref:refs/heads/main"]
      policy   = data.aws_iam_policy_document.github_plan.json
      hours    = 1
    }
    apply = {
      subjects = ["environment:aws-terraform"]
      policy   = data.aws_iam_policy_document.github_apply.json
      hours    = 1
    }
    deploy = {
      subjects = ["environment:aws-deploy"]
      policy   = data.aws_iam_policy_document.github_deploy.json
      hours    = 1
    }
    apk-build = {
      subjects = ["environment:aws-apk-signing"]
      policy   = data.aws_iam_policy_document.github_apk_build.json
      hours    = 1
    }
    apk-publish = {
      subjects = ["environment:aws-deploy"]
      policy   = data.aws_iam_policy_document.github_apk_publish.json
      hours    = 1
    }
    # A timetable reload may take two hours.
    ops = {
      subjects = ["environment:aws-deploy"]
      policy   = data.aws_iam_policy_document.github_ops.json
      hours    = 3
    }
  }
}

data "aws_iam_policy_document" "github_assume" {
  for_each = { for name, role in local.github_roles : name => role.subjects }

  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = [for subject in each.value : "repo:${var.github_repository}:${subject}"]
    }
  }
}

resource "aws_iam_role" "github" {
  for_each = local.github_roles

  name                 = "${local.name}-github-${each.key}"
  description          = "GitHub Actions ${each.key} (${join(", ", each.value.subjects)})"
  assume_role_policy   = data.aws_iam_policy_document.github_assume[each.key].json
  max_session_duration = each.value.hours * 3600
}

resource "aws_iam_role_policy" "github" {
  for_each = local.github_roles

  name   = "access"
  role   = aws_iam_role.github[each.key].id
  policy = each.value.policy
}

# --- shared parts ---

# Read Terraform outputs. State can hold sensitive values, so only roles that need outputs get this.
data "aws_iam_policy_document" "github_state_read" {
  statement {
    sid       = "StateRead"
    actions   = ["s3:GetObject"]
    resources = ["${local.state_bucket_arn}/${local.state_key}"]
  }

  statement {
    sid       = "StateList"
    actions   = ["s3:ListBucket"]
    resources = [local.state_bucket_arn]
  }

  # Terraform checks the state against a checksum kept in the lock table.
  statement {
    sid       = "StateChecksum"
    actions   = ["dynamodb:GetItem"]
    resources = [local.state_table_arn]
    condition {
      test     = "ForAllValues:StringEquals"
      variable = "dynamodb:LeadingKeys"
      values   = ["${local.state_lock_id}-md5"]
    }
  }
}

# Run a command on the one server. This is root on that machine.
data "aws_iam_policy_document" "github_server_command" {
  statement {
    sid       = "ServerCommand"
    actions   = ["ssm:SendCommand"]
    resources = [local.run_shell_document, aws_instance.server.arn]
  }

  # AWS does not support limiting this one to a resource.
  statement {
    sid       = "ServerCommandResult"
    actions   = ["ssm:GetCommandInvocation"]
    resources = ["*"]
  }
}

# --- plan: read settings, never contents ---

data "aws_iam_policy_document" "github_plan" {
  source_policy_documents = [data.aws_iam_policy_document.github_state_read.json]

  statement {
    sid = "ReadSettings"
    actions = [
      "budgets:ListTagsForResource",
      "budgets:ViewBudget",
      "cloudfront:GetDistribution",
      "cloudfront:GetOriginAccessControl",
      "cloudfront:ListTagsForResource",
      "cloudwatch:DescribeAlarms",
      "cloudwatch:GetDashboard",
      "cloudwatch:ListDashboards",
      "cloudwatch:ListTagsForResource",
      "cognito-idp:DescribeUserPool",
      "cognito-idp:DescribeUserPoolClient",
      "cognito-idp:DescribeUserPoolDomain",
      "cognito-idp:GetUserPoolMfaConfig",
      "ec2:Describe*",
      "ec2:GetInstanceUefiData",
      "ecr:DescribeRepositories",
      "ecr:GetLifecyclePolicy",
      "ecr:ListTagsForResource",
      "logs:DescribeLogGroups",
      "logs:ListTagsForResource",
      "servicediscovery:Get*",
      "servicediscovery:List*",
      "sns:GetSubscriptionAttributes",
      "sns:GetTopicAttributes",
      "sns:ListSubscriptionsByTopic",
      "sns:ListTagsForResource",
      "sns:ListTopics",
    ]
    resources = ["*"]
  }

  statement {
    sid       = "ReadBudgetEmail"
    actions   = ["ssm:GetParameter"]
    resources = [data.aws_ssm_parameter.budget_email.arn]
  }

  statement {
    sid       = "ReadGateway"
    actions   = ["apigateway:GET"]
    resources = ["arn:aws:apigateway:${local.region}::/apis*", "arn:aws:apigateway:${local.region}::/vpclinks*", "arn:aws:apigateway:${local.region}::/tags/*"]
  }

  statement {
    sid = "ReadLambda"
    actions = [
      "lambda:GetFunction",
      "lambda:GetFunctionCodeSigningConfig",
      "lambda:GetPolicy",
      "lambda:ListVersionsByFunction",
    ]
    resources = [
      local.schematic_lambda_arn,
      local.metro_layout_lambda_arn,
    ]
  }

  statement {
    sid = "ReadIam"
    actions = [
      "iam:GetInstanceProfile",
      "iam:GetOpenIDConnectProvider",
      "iam:GetRole",
      "iam:GetRolePolicy",
      "iam:ListAttachedRolePolicies",
      "iam:ListRolePolicies",
    ]
    resources = [
      "arn:aws:iam::${local.account_id}:instance-profile/${local.name}-*",
      "arn:aws:iam::${local.account_id}:role/${local.name}-*",
      local.github_provider_arn,
    ]
  }

  # Bucket settings only. There is no s3:GetObject here on purpose.
  statement {
    sid = "ReadBucketSettings"
    actions = [
      "s3:GetAccelerateConfiguration",
      "s3:GetBucket*",
      "s3:GetEncryptionConfiguration",
      "s3:GetLifecycleConfiguration",
      "s3:GetReplicationConfiguration",
      "s3:ListBucket",
    ]
    resources = [
      aws_s3_bucket.fe.arn,
      aws_s3_bucket.mca.arn,
      aws_s3_bucket.deploy.arn,
      aws_s3_bucket.feed_archive.arn,
    ]
  }

  statement {
    sid       = "ReadReceptionNotification"
    actions   = ["s3:GetBucketNotification"]
    resources = ["arn:aws:s3:::${var.mca_reception_bucket}"]
  }
}

# --- apply: change the stack ---
# It can change IAM roles, so in practice it can do anything in the stack. Approval on the
# `aws-terraform` Environment is what protects it, not this list.

data "aws_iam_policy_document" "github_apply" {
  source_policy_documents = [data.aws_iam_policy_document.github_plan.json]

  statement {
    sid       = "StateWrite"
    actions   = ["s3:PutObject"]
    resources = ["${local.state_bucket_arn}/${local.state_key}"]
  }

  statement {
    sid       = "StateLock"
    actions   = ["dynamodb:DeleteItem", "dynamodb:GetItem", "dynamodb:PutItem"]
    resources = [local.state_table_arn]
    condition {
      test     = "ForAllValues:StringEquals"
      variable = "dynamodb:LeadingKeys"
      values   = [local.state_lock_id, "${local.state_lock_id}-md5"]
    }
  }

  statement {
    sid       = "ManageRegional"
    actions   = ["apigateway:*", "cloudwatch:*", "cognito-idp:*", "ec2:*", "servicediscovery:*", "sns:*"]
    resources = ["*"]
    condition {
      test     = "StringEquals"
      variable = "aws:RequestedRegion"
      values   = [local.region]
    }
  }

  statement {
    sid       = "ManageGlobal"
    actions   = ["budgets:*", "cloudfront:*"]
    resources = ["*"]
  }

  statement {
    sid     = "ManageNamed"
    actions = ["ecr:*", "lambda:*", "logs:*"]
    resources = [
      "arn:aws:ecr:${local.region}:${local.account_id}:repository/${local.name}-*",
      "arn:aws:lambda:${local.region}:${local.account_id}:function:${local.name}-*",
      "arn:aws:logs:${local.region}:${local.account_id}:log-group:/aws/lambda/${local.name}-*",
    ]
  }

  statement {
    sid       = "ManageBuckets"
    actions   = ["s3:*"]
    resources = ["arn:aws:s3:::${local.name}-*"]
  }

  statement {
    sid       = "ManageReceptionNotification"
    actions   = ["s3:PutBucketNotification"]
    resources = ["arn:aws:s3:::${var.mca_reception_bucket}"]
  }

  statement {
    sid     = "ManageRoles"
    actions = ["iam:*"]
    resources = [
      "arn:aws:iam::${local.account_id}:instance-profile/${local.name}-*",
      "arn:aws:iam::${local.account_id}:role/${local.name}-*",
      local.github_provider_arn,
    ]
  }
}

# --- deploy: web screen, server release and schematic image ---

data "aws_iam_policy_document" "github_deploy" {
  source_policy_documents = [
    data.aws_iam_policy_document.github_state_read.json,
    data.aws_iam_policy_document.github_server_command.json,
  ]

  statement {
    sid       = "WebFilesList"
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.fe.arn]
  }

  statement {
    sid       = "WebFiles"
    actions   = ["s3:DeleteObject", "s3:PutObject"]
    resources = ["${aws_s3_bucket.fe.arn}/*"]
  }

  statement {
    sid       = "ServerRelease"
    actions   = ["s3:PutObject"]
    resources = ["${aws_s3_bucket.deploy.arn}/releases/*"]
  }

  dynamic "statement" {
    for_each = aws_cloudfront_distribution.fe
    content {
      sid       = "ClearWebCache"
      actions   = ["cloudfront:CreateInvalidation"]
      resources = [statement.value.arn]
    }
  }

  statement {
    sid       = "RegistryLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid = "SchematicImage"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages",
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart",
    ]
    resources = [
      aws_ecr_repository.schematic.arn,
      "arn:aws:ecr:${local.region}:${local.account_id}:repository/${local.name}-metro-layout",
    ]
  }

  statement {
    sid     = "SchematicFunction"
    actions = ["lambda:GetFunction", "lambda:GetFunctionConfiguration", "lambda:UpdateFunctionCode"]
    resources = [
      local.schematic_lambda_arn,
      local.metro_layout_lambda_arn,
    ]
  }
}

# --- Android app: the job that signs it can only leave it as pending ---

data "aws_iam_policy_document" "github_apk_build" {
  source_policy_documents = [data.aws_iam_policy_document.github_state_read.json]

  statement {
    sid       = "PendingApp"
    actions   = ["s3:PutObject"]
    resources = ["${aws_s3_bucket.deploy.arn}/android-pending/*"]
  }
}

data "aws_iam_policy_document" "github_apk_publish" {
  statement {
    sid       = "FindApp"
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.deploy.arn]
    condition {
      test     = "StringLike"
      variable = "s3:prefix"
      values   = ["android-pending/*", "android/*"]
    }
  }

  statement {
    sid       = "TakePendingApp"
    actions   = ["s3:DeleteObject", "s3:GetObject", "s3:GetObjectTagging"]
    resources = ["${aws_s3_bucket.deploy.arn}/android-pending/*"]
  }

  statement {
    sid       = "PublishApp"
    actions   = ["s3:PutObject"]
    resources = ["${aws_s3_bucket.deploy.arn}/android/*"]
  }
}

# --- operations: timetable reload and schematic redraw ---

data "aws_iam_policy_document" "github_ops" {
  source_policy_documents = [
    data.aws_iam_policy_document.github_state_read.json,
    data.aws_iam_policy_document.github_server_command.json,
  ]

  statement {
    sid       = "IngestHelper"
    actions   = ["s3:PutObject"]
    resources = ["${aws_s3_bucket.deploy.arn}/scripts/*"]
  }

  statement {
    sid     = "SchematicRedraw"
    actions = ["lambda:GetFunction", "lambda:GetFunctionConfiguration", "lambda:InvokeFunction"]
    resources = [
      local.schematic_lambda_arn,
      local.metro_layout_lambda_arn,
    ]
  }
}
