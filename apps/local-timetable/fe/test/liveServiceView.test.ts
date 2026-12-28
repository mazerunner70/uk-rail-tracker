import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  buildServiceRoute,
  evaluateFreshness,
  FEED_STALE_MS,
  FETCH_STALE_MS,
  parseServiceRoute,
  SERVICE_POLL_INTERVAL_MS,
} from "../src/liveServiceView.js";

describe("liveServiceView (SCRUM-107)", () => {
  it("uses 30s poll interval, 60s fetch stale threshold, and 5m feed stale threshold", () => {
    assert.equal(SERVICE_POLL_INTERVAL_MS, 30_000);
    assert.equal(FETCH_STALE_MS, 60_000);
    assert.equal(FEED_STALE_MS, 300_000);
  });

  it("parses and builds REST shareable /service/:guid/:runDate URLs (SCRUM-109)", () => {
    assert.deepEqual(parseServiceRoute("/service/g-123/20261228"), {
      guid: "g-123",
      runDate: "20261228",
    });
    assert.deepEqual(parseServiceRoute("/service/g%20123/20261228/"), {
      guid: "g 123",
      runDate: "20261228",
    });
    assert.equal(parseServiceRoute("/service/only-guid"), null);
    assert.equal(parseServiceRoute("/board/BHM"), null);
    assert.equal(buildServiceRoute("g 123", "20261228"), "/service/g%20123/20261228");
  });

  it("evaluates freshness based on fetch timeout and lastUpdatedAt (SCRUM-110)", () => {
    const now = Date.parse("2026-12-28T12:00:00.000Z");

    assert.deepEqual(evaluateFreshness(null, null, now), {
      isStale: true,
      reason: "fetch_timeout",
    });
    assert.deepEqual(evaluateFreshness(now - 61_000, "2026-12-28T11:59:30.000Z", now), {
      isStale: true,
      reason: "fetch_timeout",
    });
    assert.deepEqual(evaluateFreshness(now - 10_000, "2026-12-28T11:54:00.000Z", now), {
      isStale: true,
      reason: "feed_stale",
    });
    assert.deepEqual(evaluateFreshness(now - 10_000, "2026-12-28T11:58:00.000Z", now), {
      isStale: false,
      reason: "none",
    });
    assert.deepEqual(evaluateFreshness(now - 10_000, null, now), {
      isStale: false,
      reason: "none",
    });
  });
});
