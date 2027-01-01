resource "aws_s3_bucket" "fe" {
  bucket = local.bucket_fe
}

resource "aws_s3_bucket" "mca" {
  bucket = local.bucket_mca

  tags = {
    Release = "0.55"
  }
}

resource "aws_s3_bucket" "deploy" {
  bucket = local.bucket_deploy
}

resource "aws_s3_bucket" "feed_archive" {
  bucket = local.bucket_feed_archive

  tags = {
    Release = "0.7.8"
    Purpose = "feed-archive"
  }
}

resource "aws_s3_bucket_public_access_block" "fe" {
  bucket                  = aws_s3_bucket.fe.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_public_access_block" "mca" {
  bucket                  = aws_s3_bucket.mca.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_public_access_block" "deploy" {
  bucket                  = aws_s3_bucket.deploy.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_public_access_block" "feed_archive" {
  bucket                  = aws_s3_bucket.feed_archive.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "fe" {
  bucket = aws_s3_bucket.fe.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_ownership_controls" "mca" {
  bucket = aws_s3_bucket.mca.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_ownership_controls" "deploy" {
  bucket = aws_s3_bucket.deploy.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_ownership_controls" "feed_archive" {
  bucket = aws_s3_bucket.feed_archive.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

# Raw Kafka (.jsonl.gz) and mirrored .MCA/.CFA archive:
# transition to Glacier after 90 days and expire after 365 days.
resource "aws_s3_bucket_lifecycle_configuration" "feed_archive" {
  bucket = aws_s3_bucket.feed_archive.id

  rule {
    id     = "archive-90d-glacier-lifecycle"
    status = "Enabled"
    filter {
      prefix = "feed-archive/"
    }
    transition {
      days          = 90
      storage_class = "GLACIER"
    }
    expiration {
      days = 365
    }
    abort_incomplete_multipart_upload {
      days_after_initiation = 7
    }
  }
}

# Android apps: pending ones are leftovers from failed deploys; published ones can be rebuilt.
resource "aws_s3_bucket_lifecycle_configuration" "deploy" {
  bucket = aws_s3_bucket.deploy.id

  rule {
    id     = "expire-pending-apps"
    status = "Enabled"
    filter {
      prefix = "android-pending/"
    }
    expiration {
      days = 7
    }
  }

  rule {
    id     = "expire-published-apps"
    status = "Enabled"
    filter {
      prefix = "android/"
    }
    expiration {
      days = 90
    }
  }
}
