locals {
  # Where login may return to: the live site, a local dev server and the Android app.
  web_login_urls = concat(
    [for site in aws_cloudfront_distribution.fe : "https://${site.domain_name}/"],
    ["http://localhost:5173/"],
  )
  app_login_scheme = "com.ukrailtracker.localtimetable"
}

resource "aws_cognito_user_pool" "main" {
  count = var.enable_front_door ? 1 : 0

  name = "${local.name}-users"

  username_attributes      = ["email"]
  auto_verified_attributes = ["email"]

  admin_create_user_config {
    allow_admin_create_user_only = true
  }

  password_policy {
    minimum_length    = 12
    require_lowercase = true
    require_numbers   = true
    require_symbols   = true
    require_uppercase = true
  }

  account_recovery_setting {
    recovery_mechanism {
      name     = "verified_email"
      priority = 1
    }
  }
}

resource "aws_cognito_user_pool_domain" "main" {
  count = var.enable_front_door ? 1 : 0

  domain       = local.cognito_domain_prefix
  user_pool_id = aws_cognito_user_pool.main[0].id
}

resource "aws_cognito_user_pool_client" "spa" {
  count = var.enable_front_door ? 1 : 0

  name         = "${local.name}-spa"
  user_pool_id = aws_cognito_user_pool.main[0].id

  generate_secret                      = false
  allowed_oauth_flows_user_pool_client = true
  allowed_oauth_flows                  = ["code"]
  allowed_oauth_scopes                 = ["openid", "email", "profile"]
  supported_identity_providers         = ["COGNITO"]

  callback_urls = concat(local.web_login_urls, ["${local.app_login_scheme}://oauth/callback"])
  logout_urls   = concat(local.web_login_urls, ["${local.app_login_scheme}://oauth/logout"])

  explicit_auth_flows = [
    "ALLOW_REFRESH_TOKEN_AUTH",
    "ALLOW_USER_SRP_AUTH",
  ]

  prevent_user_existence_errors = "ENABLED"
}
