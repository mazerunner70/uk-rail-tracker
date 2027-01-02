variable "aws_region" {
  type        = string
  description = "Primary region (compute, S3, API Gateway, Cognito)."
  default     = "eu-west-2"
}

variable "project" {
  type        = string
  description = "Name prefix / Project tag."
  default     = "urt-lt"
}

variable "budget_limit_usd" {
  type        = number
  description = "Monthly COST budget amount (USD)."
  default     = 20
}

variable "instance_type" {
  type        = string
  description = "EC2 instance type (arm64 Graviton)."
  default     = "t4g.micro"
}

variable "root_volume_gb" {
  type        = number
  description = "gp3 root volume size (sized for all-TOC SQLite, WAL, and MCA/CFA staging)."
  default     = 30
}

variable "enable_front_door" {
  type        = bool
  description = "Create Cognito + HTTP API + CloudFront. Set false for compute-only first apply."
  default     = true
}

variable "cognito_domain_prefix" {
  type        = string
  description = "Cognito Hosted UI domain prefix (must be globally unique)."
  default     = ""
}

variable "mca_reception_bucket" {
  type        = string
  description = "External RailData ingest bucket (timetable_full.zip)."
  default     = "raildata-ingest-0701"
}

variable "mca_reception_key" {
  type        = string
  description = "Object key for the full timetable zip (RailData uses a leading slash)."
  default     = "/timetable/timetable_full.zip"
}

variable "schematic_lambda_image_tag" {
  type        = string
  description = "ECR image tag for the schematic-process Lambda (pushed by schematic-process-aws.sh)."
  default     = "latest"
}

variable "metro_layout_lambda_image_tag" {
  type        = string
  description = "ECR image tag for the Rust metro-layout Lambda (pushed by cd-metro-layout-image.sh)."
  default     = "latest"
}

variable "metro_layout_tocs" {
  type        = string
  description = "Comma-separated TOC allow-list for Rust metro-layout schematic generation."
  default     = "LM"
}

variable "enable_reception_s3_notification" {
  type        = bool
  description = "Attach ObjectCreated notification on the reception bucket → legacy Python schematic Lambda. Disabled by default in favour of feed-recorder mirroring + Rust metro-layout."
  default     = false
}

variable "github_repository" {
  type        = string
  description = "GitHub repository (owner/name) whose workflows may assume the github roles."
  default     = "mazerunner70/uk-rail-tracker"
}

variable "alert_email" {
  type        = string
  description = "Optional email address subscribed to the SNS alerts topic for feed-recorder alarms."
  default     = ""
}
