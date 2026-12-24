"""One-redraw lock held as a conditional S3 object.

The schematic Lambda already reads and writes artifacts in the MCA bucket.
The lock file is artifacts/locks/schematic-redraw.json.
"""

from __future__ import annotations

import json
import time
import uuid
from datetime import datetime, timezone
from typing import Any, Callable

LOCK_KEY = "artifacts/locks/schematic-redraw.json"
STALE_AFTER_SEC = 960
WAIT_POLL_SEC = 5


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def _iso(moment: datetime) -> str:
    return moment.astimezone(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


def _parse_started(value: Any) -> datetime | None:
    if not isinstance(value, str) or not value:
        return None
    text = value.replace("Z", "+00:00")
    try:
        parsed = datetime.fromisoformat(text)
    except ValueError:
        return None
    if parsed.tzinfo is None:
        return parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def is_fresh_running(record: dict[str, Any], now: datetime, stale_after_sec: int = STALE_AFTER_SEC) -> bool:
    if record.get("state") != "running":
        return False
    started = _parse_started(record.get("startedAt"))
    if started is None:
        return False
    return (now - started).total_seconds() < stale_after_sec


def running_record(now: datetime, holder: str) -> dict[str, Any]:
    return {"state": "running", "startedAt": _iso(now), "holder": holder}


def idle_record() -> dict[str, Any]:
    return {"state": "idle", "startedAt": None, "holder": None}


class RedrawLock:
    def __init__(
        self,
        s3: Any,
        bucket: str,
        *,
        now: Callable[[], datetime] = _utc_now,
        holder: str | None = None,
        stale_after_sec: int = STALE_AFTER_SEC,
        sleep: Callable[[float], None] = time.sleep,
    ) -> None:
        self._s3 = s3
        self._bucket = bucket
        self._now = now
        self._holder = holder or uuid.uuid4().hex
        self._stale_after_sec = stale_after_sec
        self._sleep = sleep
        self._held_etag: str | None = None

    def try_acquire(self) -> bool:
        current = self._read()
        body = running_record(self._now(), self._holder)
        if current is None:
            return self._put_new(body)
        record, etag = current
        if is_fresh_running(record, self._now(), self._stale_after_sec):
            return False
        return self._put_replace(etag, body)

    def wait_acquire(self, timeout_sec: float) -> bool:
        deadline = time.monotonic() + max(0.0, timeout_sec)
        while True:
            if self.try_acquire():
                return True
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                return False
            self._sleep(min(WAIT_POLL_SEC, remaining))

    def release(self) -> None:
        if self._held_etag is None:
            return
        current = self._read()
        if current is None:
            self._held_etag = None
            return
        record, etag = current
        if record.get("holder") != self._holder:
            self._held_etag = None
            return
        try:
            self._s3.put_object(
                Bucket=self._bucket,
                Key=LOCK_KEY,
                Body=(json.dumps(idle_record()) + "\n").encode("utf-8"),
                ContentType="application/json",
                IfMatch=etag,
            )
        except Exception as exc:
            if not _is_precondition(exc):
                raise
        self._held_etag = None

    def _read(self) -> tuple[dict[str, Any], str] | None:
        try:
            obj = self._s3.get_object(Bucket=self._bucket, Key=LOCK_KEY)
        except Exception as exc:
            if _is_missing(exc):
                return None
            raise
        raw = obj["Body"].read()
        etag = str(obj["ETag"]).strip('"')
        try:
            data = json.loads(raw)
        except json.JSONDecodeError:
            data = {}
        if not isinstance(data, dict):
            data = {}
        return data, etag

    def _put_new(self, body: dict[str, Any]) -> bool:
        try:
            resp = self._s3.put_object(
                Bucket=self._bucket,
                Key=LOCK_KEY,
                Body=(json.dumps(body) + "\n").encode("utf-8"),
                ContentType="application/json",
                IfNoneMatch="*",
            )
        except Exception as exc:
            if _is_precondition(exc):
                return False
            raise
        self._remember_hold(resp)
        return True

    def _put_replace(self, etag: str, body: dict[str, Any]) -> bool:
        try:
            resp = self._s3.put_object(
                Bucket=self._bucket,
                Key=LOCK_KEY,
                Body=(json.dumps(body) + "\n").encode("utf-8"),
                ContentType="application/json",
                IfMatch=etag,
            )
        except Exception as exc:
            if _is_precondition(exc):
                return False
            raise
        self._remember_hold(resp)
        return True

    def _remember_hold(self, resp: dict[str, Any]) -> None:
        etag = str(resp.get("ETag", "")).strip('"')
        if etag:
            self._held_etag = etag
            return
        current = self._read()
        self._held_etag = current[1] if current is not None else None


def _error_code(exc: Exception) -> str:
    response = getattr(exc, "response", None)
    if not isinstance(response, dict):
        return ""
    error = response.get("Error")
    if not isinstance(error, dict):
        return ""
    return str(error.get("Code", ""))


def _is_missing(exc: Exception) -> bool:
    return _error_code(exc) in {"404", "NoSuchKey", "NotFound"}


def _is_precondition(exc: Exception) -> bool:
    return _error_code(exc) in {"412", "PreconditionFailed"}
