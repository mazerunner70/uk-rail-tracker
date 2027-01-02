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

# --- Live spool ingest alarms (E5-S4 / SCRUM-145) ---

resource "aws_cloudwatch_metric_alarm" "server_rs_spool_stall" {
  alarm_name          = "${local.name}-server-rs-spool-stall"
  alarm_description   = "server-rs has unread spool files/bytes and has not processed a message in > 5 minutes."
  namespace           = "${local.name}/server-rs"
  metric_name         = "SpoolStallSecs"
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 300
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_dead_letter" {
  alarm_name          = "${local.name}-server-rs-dead-letter"
  alarm_description   = "Immediate alert: one or more Darwin messages routed to dead_letter."
  namespace           = "${local.name}/server-rs"
  metric_name         = "DeadLetterDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_inv06_failure" {
  alarm_name          = "${local.name}-server-rs-inv06-failure"
  alarm_description   = "P0: INV-06 affected-key SQLite persist check failed."
  namespace           = "${local.name}/server-rs"
  metric_name         = "Inv06FailureDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

# --- .MCA / .CFA arrival, freshness, sequence & anomaly alarms (E5-S4 / SCRUM-145) ---

resource "aws_cloudwatch_metric_alarm" "server_rs_cfa_stale" {
  alarm_name          = "${local.name}-server-rs-cfa-stale"
  alarm_description   = "No .CFA update applied for > 28 hours (past 03:30 London late_dtd window)."
  namespace           = "${local.name}/server-rs"
  metric_name         = "CfaAgeSecs"
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 2
  threshold           = 100800
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_mca_stale" {
  alarm_name          = "${local.name}-server-rs-mca-stale"
  alarm_description   = "No .MCA full timetable applied for > 8 days."
  namespace           = "${local.name}/server-rs"
  metric_name         = "McaAgeSecs"
  statistic           = "Maximum"
  period              = 3600
  evaluation_periods  = 1
  threshold           = 691200
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_cif_seq_error" {
  alarm_name          = "${local.name}-server-rs-cif-seq-error"
  alarm_description   = "CIF per-file-type sequence gap, out-of-order, or duplicate detected."
  namespace           = "${local.name}/server-rs"
  metric_name         = "CifSeqErrorDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_cif_parse_apply_error" {
  alarm_name          = "${local.name}-server-rs-cif-parse-apply-error"
  alarm_description   = "CIF parse or apply failure recorded during .MCA/.CFA ingest."
  namespace           = "${local.name}/server-rs"
  metric_name         = "CifParseApplyErrorDelta"
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "server_rs_mca_records_anomaly" {
  alarm_name          = "${local.name}-server-rs-mca-records-anomaly"
  alarm_description   = "Unusual .MCA record count vs CloudWatch anomaly detection band (zero/truncated or spike)."
  comparison_operator = "LessThanLowerOrGreaterThanUpperThreshold"
  evaluation_periods  = 2
  threshold_metric_id = "ad1"
  treat_missing_data  = "notBreaching"

  metric_query {
    id          = "m1"
    return_data = true
    metric {
      namespace   = "${local.name}/server-rs"
      metric_name = "McaRecordsRead"
      period      = 3600
      stat        = "Average"
    }
  }

  metric_query {
    id          = "ad1"
    expression  = "ANOMALY_DETECTION_BAND(m1, 2)"
    label       = "McaRecordsRead (expected)"
    return_data = true
  }

  alarm_actions = [aws_sns_topic.alerts.arn]
  ok_actions    = [aws_sns_topic.alerts.arn]
}

# Same-day duplicate arrivals: CloudWatch alarm ONLY (no SNS / email actions).
# Server continues applying the latest file.
resource "aws_cloudwatch_metric_alarm" "server_rs_same_day_dup_full" {
  alarm_name          = "${local.name}-server-rs-same-day-dup-full"
  alarm_description   = "More than one timetable_full.zip arrived on the same day (CloudWatch only; no SNS notification)."
  namespace           = "${local.name}/server-rs"
  metric_name         = "SameDayFullArrivals"
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
}

resource "aws_cloudwatch_metric_alarm" "server_rs_same_day_dup_update" {
  alarm_name          = "${local.name}-server-rs-same-day-dup-update"
  alarm_description   = "More than one timetable_update.zip arrived on the same day (CloudWatch only; no SNS notification)."
  namespace           = "${local.name}/server-rs"
  metric_name         = "SameDayUpdateArrivals"
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 1
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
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
          title = "server-rs HTTP & Ingest Alarms"
          alarms = [
            aws_cloudwatch_metric_alarm.server_rs_heartbeat_missing.arn,
            aws_cloudwatch_metric_alarm.server_rs_5xx.arn,
            aws_cloudwatch_metric_alarm.server_rs_4xx_spike.arn,
            aws_cloudwatch_metric_alarm.server_rs_spool_stall.arn,
            aws_cloudwatch_metric_alarm.server_rs_dead_letter.arn,
            aws_cloudwatch_metric_alarm.server_rs_inv06_failure.arn,
            aws_cloudwatch_metric_alarm.server_rs_cfa_stale.arn,
            aws_cloudwatch_metric_alarm.server_rs_mca_stale.arn,
            aws_cloudwatch_metric_alarm.server_rs_cif_seq_error.arn,
            aws_cloudwatch_metric_alarm.server_rs_cif_parse_apply_error.arn,
            aws_cloudwatch_metric_alarm.server_rs_mca_records_anomaly.arn,
            aws_cloudwatch_metric_alarm.server_rs_same_day_dup_full.arn,
            aws_cloudwatch_metric_alarm.server_rs_same_day_dup_update.arn,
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
      {
        type   = "metric"
        x      = 0
        y      = 12
        width  = 12
        height = 6
        properties = {
          title   = "Spool Dispositions per 5m"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = true
          stat    = "Sum"
          period  = 300
          metrics = [
            ["${local.name}/server-rs", "SpoolAppliedDelta", { label = "applied", color = "#2ca02c" }],
            ["${local.name}/server-rs", "SpoolIgnoredDelta", { label = "ignored", color = "#7f7f7f" }],
            ["${local.name}/server-rs", "SpoolRefusedDelta", { label = "refused", color = "#ff7f0e" }],
            ["${local.name}/server-rs", "DeadLetterDelta", { label = "dead_letter", color = "#d62728" }],
          ]
          yAxis = { left = { min = 0 } }
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 12
        width  = 12
        height = 6
        properties = {
          title   = "CIF Extract Records Read (.MCA / .CFA)"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Maximum"
          period  = 300
          metrics = [
            ["${local.name}/server-rs", "McaRecordsRead", { label = "MCA records", color = "#1f77b4" }],
            ["${local.name}/server-rs", "CfaRecordsRead", { label = "CFA records", color = "#ff7f0e" }],
          ]
          yAxis = { left = { min = 0 } }
        }
      },
      {
        type   = "metric"
        x      = 0
        y      = 18
        width  = 12
        height = 6
        properties = {
          title   = "Spool Lag (Bytes) & Stall (Secs)"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Maximum"
          period  = 300
          metrics = [
            ["${local.name}/server-rs", "SpoolLagBytes", { label = "lag_bytes", color = "#1f77b4" }],
            ["${local.name}/server-rs", "SpoolStallSecs", { label = "stall_secs", color = "#d62728", yAxis = "right" }],
          ]
          yAxis = { left = { min = 0 }, right = { min = 0 } }
        }
      },
      {
        type   = "metric"
        x      = 12
        y      = 18
        width  = 12
        height = 6
        properties = {
          title   = "CIF Age & Same-Day Arrivals"
          region  = data.aws_region.current.name
          view    = "timeSeries"
          stacked = false
          stat    = "Maximum"
          period  = 300
          metrics = [
            ["${local.name}/server-rs", "McaAgeSecs", { label = "MCA age (s)", color = "#1f77b4" }],
            ["${local.name}/server-rs", "CfaAgeSecs", { label = "CFA age (s)", color = "#2ca02c" }],
            ["${local.name}/server-rs", "SameDayFullArrivals", { label = "same-day full", color = "#ff7f0e", yAxis = "right" }],
            ["${local.name}/server-rs", "SameDayUpdateArrivals", { label = "same-day update", color = "#9467bd", yAxis = "right" }],
          ]
          yAxis = { left = { min = 0 }, right = { min = 0 } }
        }
      },
    ]
  })
}
