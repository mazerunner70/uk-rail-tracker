# Operational HTTP monitoring for server-rs (E4-S5 / SCRUM-141).
#
# A 5-minute systemd timer on the EC2 host curls 127.0.0.1:8086/health and
# publishes custom HTTP status/error metrics under namespace "${local.name}/server-rs",
# sharing the existing SNS alerts topic from monitoring.tf.

resource "aws_cloudwatch_metric_alarm" "server_rs_heartbeat_missing" {
  alarm_name          = "${local.name}-server-rs-heartbeat-missing"
  alarm_description   = "server-rs loopback /health is unreachable or metrics timer stopped."
  namespace           = "${local.name}/server-rs"
  metric_name         = "Heartbeat"
  statistic           = "Minimum"
  period              = 300
  evaluation_periods  = 2
  threshold           = 1
  comparison_operator = "LessThanThreshold"
  treat_missing_data  = "breaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_5xx" {
  alarm_name          = "${local.name}-server-rs-5xx"
  alarm_description   = "server-rs emitted one or more HTTP 5xx responses in a 5-min window."
  namespace           = "${local.name}/server-rs"
  metric_name         = "Status5xxDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_4xx_spike" {
  alarm_name          = "${local.name}-server-rs-4xx-spike"
  alarm_description   = "server-rs had sustained elevated HTTP 4xx responses (>=20 per 5 min for 2 consecutive checks)."
  namespace           = "${local.name}/server-rs"
  metric_name         = "Status4xxDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 2
  threshold           = 20
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_dashboard" "server_rs" {
  dashboard_name = "${local.name}-server-rs"

  dashboard_body = jsonencode({
    widgets = [
      {
        type   = "alarm"
        x      = 0
        y      = 0
        width  = 24
        height = 3
        properties = {
          title = "server-rs HTTP Alarms"
          alarms = [
            aws_cloudwatch_metric_alarm.server_rs_heartbeat_missing.arn,
            aws_cloudwatch_metric_alarm.server_rs_5xx.arn,
            aws_cloudwatch_metric_alarm.server_rs_4xx_spike.arn,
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
          metrics = [["${local.name}/server-rs", "Heartbeat"]]
        }
      },
      {
        type   = "metric"
        x      = 6
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "Requests (5m)"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Sum"
          period  = 300
          metrics = [["${local.name}/server-rs", "TotalRequestsDelta"]]
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "4xx Errors (5m)"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Sum"
          period  = 300
          metrics = [["${local.name}/server-rs", "Status4xxDelta"]]
        }
      },
      {
        type   = "metric"
        x      = 18
        y      = 3
        width  = 6
        height = 3
        properties = {
          title   = "5xx Errors (5m)"
          region  = data.aws_region.current.name
          view    = "singleValue"
          stat    = "Sum"
          period  = 300
          metrics = [["${local.name}/server-rs", "Status5xxDelta"]]
        }
      },
      {
        type   = "metric"
        x      = 0
        y      = 6
        width  = 12
        height = 6
        properties = {
          title   = "HTTP Status Classes per 5m"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = true
          stat    = "Sum"
          period  = 300
          metrics = [
            ["${local.name}/server-rs", "Status2xxDelta", { label = "2xx", color = "#2ca02c" }],
            ["${local.name}/server-rs", "Status3xxDelta", { label = "3xx", color = "#1f77b4" }],
            ["${local.name}/server-rs", "Status4xxDelta", { label = "4xx", color = "#ff7f0e" }],
            ["${local.name}/server-rs", "Status5xxDelta", { label = "5xx", color = "#d62728" }],
          ]
          yAxis = { left = { min = 0 } }
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 6
        width  = 12
        height = 6
        properties = {
          title   = "Non-200/3xx Responses per 5m"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Sum"
          period  = 300
          metrics = [
            ["${local.name}/server-rs", "Non2003xxDelta", { label = "non_200_3xx", color = "#d62728" }],
          ]
          yAxis = { left = { min = 0 } }
        }
      },
    ]
  })
}
