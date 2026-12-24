"""Lock tests for one schematic redraw at a time."""

from __future__ import annotations

import io
import json
from datetime import datetime, timedelta, timezone
from typing import Any

from .redraw_lock import LOCK_KEY, RedrawLock, idle_record, is_fresh_running, running_record


class FakeS3Error(Exception):
    def __init__(self, code: str) -> None:
        super().__init__(code)
        self.response = {"Error": {"Code": code}}


class FakeS3:
    def __init__(self) -> None:
        self.objects: dict[str, tuple[bytes, str]] = {}
        self.puts = 0

    def get_object(self, Bucket: str, Key: str) -> dict[str, Any]:
        del Bucket
        if Key not in self.objects:
            raise FakeS3Error("NoSuchKey")
        body, etag = self.objects[Key]
        return {"Body": io.BytesIO(body), "ETag": f'"{etag}"'}

    def put_object(
        self,
        Bucket: str,
        Key: str,
        Body: bytes,
        ContentType: str,
        IfNoneMatch: str | None = None,
        IfMatch: str | None = None,
    ) -> dict[str, Any]:
        del Bucket, ContentType
        exists = Key in self.objects
        current_etag = self.objects[Key][1] if exists else None
        if IfNoneMatch == "*" and exists:
            raise FakeS3Error("PreconditionFailed")
        if IfMatch is not None and current_etag != IfMatch:
            raise FakeS3Error("PreconditionFailed")
        self.puts += 1
        etag = f"etag-{self.puts}"
        self.objects[Key] = (Body, etag)
        return {"ETag": f'"{etag}"'}


def _now() -> datetime:
    return datetime(2026, 12, 24, 15, 0, tzinfo=timezone.utc)


def test_first_redraw_takes_the_lock() -> None:
    s3 = FakeS3()
    lock = RedrawLock(s3, "bucket", now=_now, holder="one")
    assert lock.try_acquire() is True
    stored = json.loads(s3.objects[LOCK_KEY][0])
    assert stored["state"] == "running"
    assert stored["holder"] == "one"


def test_second_redraw_is_refused_while_the_lock_is_fresh() -> None:
    s3 = FakeS3()
    first = RedrawLock(s3, "bucket", now=_now, holder="one")
    second = RedrawLock(s3, "bucket", now=_now, holder="two")
    assert first.try_acquire() is True
    assert second.try_acquire() is False
    stored = json.loads(s3.objects[LOCK_KEY][0])
    assert stored["holder"] == "one"


def test_release_lets_the_next_redraw_start() -> None:
    s3 = FakeS3()
    first = RedrawLock(s3, "bucket", now=_now, holder="one")
    second = RedrawLock(s3, "bucket", now=_now, holder="two")
    assert first.try_acquire() is True
    first.release()
    stored = json.loads(s3.objects[LOCK_KEY][0])
    assert stored == idle_record()
    assert second.try_acquire() is True


def test_stale_lock_can_be_taken() -> None:
    s3 = FakeS3()
    started = _now() - timedelta(seconds=961)
    s3.objects[LOCK_KEY] = ((json.dumps(running_record(started, "old")) + "\n").encode(), "etag-old")
    lock = RedrawLock(s3, "bucket", now=_now, holder="new")
    assert lock.try_acquire() is True
    stored = json.loads(s3.objects[LOCK_KEY][0])
    assert stored["holder"] == "new"


def test_fresh_running_record_is_held() -> None:
    record = running_record(_now(), "one")
    assert is_fresh_running(record, _now()) is True
    assert is_fresh_running(idle_record(), _now()) is False


def test_wait_acquire_succeeds_after_release() -> None:
    s3 = FakeS3()
    first = RedrawLock(s3, "bucket", now=_now, holder="one")
    released = {"done": False}

    def sleep(_seconds: float) -> None:
        if not released["done"]:
            first.release()
            released["done"] = True

    second = RedrawLock(s3, "bucket", now=_now, holder="two", sleep=sleep)
    assert first.try_acquire() is True
    assert second.wait_acquire(5) is True


def test_wait_acquire_gives_up_when_the_lock_stays_held() -> None:
    s3 = FakeS3()
    first = RedrawLock(s3, "bucket", now=_now, holder="one")
    second = RedrawLock(s3, "bucket", now=_now, holder="two", sleep=lambda _seconds: None)
    assert first.try_acquire() is True
    assert second.wait_acquire(0) is False
