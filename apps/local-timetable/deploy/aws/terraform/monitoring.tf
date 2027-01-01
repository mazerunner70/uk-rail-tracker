# Operational alerting for feed-recorder (E1-S5 / SCRUM-131).
#
# A 5-minute systemd timer on the EC2 host curls 127.0.0.1:8085/health and
# publishes custom metrics under namespace "${local.name}/feed-recorder".

resource "aws_sns_topic" "alerts" {
  name       = "${local.name}-alerts"
  depends_on = [aws_iam_role_policy.github]

  tags = {
    Release = "0.7.8"
    Purpose = "feed-recorder-alerts"
  }
}

resource "aws_sns_topic_subscription" "alerts_email" {
  count     = var.alert_email != "" ? 1 : 0
  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = var.alert_email
}

resource "aws_cloudwatch_metric_alarm" "feed_recorder_stalled" {
  alarm_name          = "${local.name}-feed-recorder-stalled"
  alarm_description   = "feed-recorder is stalled (>300s without a Kafka write), unreachable, or heartbeat timer stopped."
  namespace           = "${local.name}/feed-recorder"
  metric_name         = "Stalled"
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "breaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "feed_recorder_spool_high" {
  alarm_name          = "${local.name}-feed-recorder-spool-high"
  alarm_description   = "feed-recorder local spool exceeded 4 GiB alert threshold."
  namespace           = "${local.name}/feed-recorder"
  metric_name         = "SpoolBytes"
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 4294967296
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "feed_recorder_s3_upload_errors" {
  alarm_name          = "${local.name}-feed-recorder-s3-upload-errors"
  alarm_description   = "feed-recorder failed uploading hourly gzipped spool files to S3 for 2 consecutive 5-min checks."
  namespace           = "${local.name}/feed-recorder"
  metric_name         = "S3UploadErrorDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 2
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "feed_recorder_mirror_errors" {
  alarm_name          = "${local.name}-feed-recorder-mirror-errors"
  alarm_description   = "feed-recorder failed mirroring MCA/CFA files from raildata-ingest-0701 for 2 consecutive 5-min checks."
  namespace           = "${local.name}/feed-recorder"
  metric_name         = "MirrorErrorDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 2
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_dashboard" "feed_recorder" {
  dashboard_name = "${local.name}-feed-recorder"

  dashboard_body = jsonencode({
    widgets = [
      {
        type   = "alarm"
        x      = 0
        y      = 0
        width  = 24
        height = 3
        properties = {
          title = "feed-recorder Alarms"
          alarms = [
            aws_cloudwatch_metric_alarm.feed_recorder_stalled.arn,
            aws_cloudwatch_metric_alarm.feed_recorder_spool_high.arn,
            aws_cloudwatch_metric_alarm.feed_recorder_s3_upload_errors.arn,
            aws_cloudwatch_metric_alarm.feed_recorder_mirror_errors.arn,
          ]
        }
      },
      {
        type   = "metric"
        x      = 0
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "Heartbeat (1 = up)"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Average"
          period  = 300
          metrics = [["${local.name}/feed-recorder", "Heartbeat"]]
        }
      },
      {
        type   = "metric"
        x      = 6
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "Stall Seconds"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Maximum"
          period  = 300
          metrics = [["${local.name}/feed-recorder", "StallSecs"]]
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "Messages Recorded (5m)"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Sum"
          period  = 300
          metrics = [["${local.name}/feed-recorder", "MessagesRecordedDelta"]]
        }
      },
      {
        type   = "metric"
        x      = 18
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "Local Spool (Bytes)"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Maximum"
          period  = 300
          metrics = [["${local.name}/feed-recorder", "SpoolBytes"]]
        }
      },
      {
        type   = "metric"
        x      = 0
        y      = 6
        width  = 12
        height = 6
        properties = {
          title   = "Messages Recorded per 5m"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Sum"
          period  = 300
          metrics = [["${local.name}/feed-recorder", "MessagesRecordedDelta", { label = "Messages" }]]
          yAxis   = { left = { min = 0 } }
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 6
        width  = 12
        height = 6
        properties = {
          title   = "Stall Seconds & Stalled Flag"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Maximum"
          period  = 300
          metrics = [
            ["${local.name}/feed-recorder", "StallSecs", { label = "StallSecs", yAxis = "left" }],
            ["${local.name}/feed-recorder", "Stalled", { label = "Stalled (0/1)", yAxis = "right", color = "#d62728" }],
          ]
          yAxis = {
            left  = { min = 0 }
            right = { min = 0, max = 1.2 }
          }
          annotations = {
            horizontal = [
              { label = "Stall timeout (300s)", value = 300, color = "#ff7f0e" }
            ]
          }
        }
      },
      {
        type   = "metric"
        x      = 0
        y      = 12
        width  = 12
        height = 6
        properties = {
          title   = "Local Spool Usage (Bytes)"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Maximum"
          period  = 300
          metrics = [["${local.name}/feed-recorder", "SpoolBytes", { label = "SpoolBytes" }]]
          yAxis   = { left = { min = 0 } }
          annotations = {
            horizontal = [
              { label = "4 GiB alert threshold", value = 4294967296, color = "#d62728" }
            ]
          }
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 12
        width  = 12
        height = 6
        properties = {
          title   = "S3 Upload & Mirror Errors per 5m"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Sum"
          period  = 300
          metrics = [
            ["${local.name}/feed-recorder", "S3UploadErrorDelta", { label = "S3 upload errors", color = "#d62728" }],
            ["${local.name}/feed-recorder", "MirrorErrorDelta", { label = "Mirror errors", color = "#ff7f0e" }],
          ]
          yAxis = { left = { min = 0 } }
        }
      },
    ]
  })
}
