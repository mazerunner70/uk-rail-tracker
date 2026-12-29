import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import BetterSqlite3 from "better-sqlite3";
import { SCHEMA_SQL } from "../../src/sqliteSchema.js";
import {
  harvestBundle,
  writeBundleToDisk,
} from "../../src/simulator/harvest.js";
import { createSimulatorCoordinator } from "../../src/simulator/coordinator.js";

function createFixtureSqlite(dir: string): string {
  const path = join(dir, "fixture.sqlite");
  const db = new BetterSqlite3(path);
  db.exec(SCHEMA_SQL);

  const insertJourney = db.prepare(`
    INSERT INTO journeys (
      service_guid, train_uid, run_date, date_runs_to, days_run,
      origin_crs, dest_crs, origin_std, toc, stp_indicator, status
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  `);
  const insertCall = db.prepare(`
    INSERT INTO calling_points (
      service_guid, seq, tiploc, crs, public_arr, public_dep,
      forecast_arr, forecast_dep, platform, planned_platform,
      platform_suppressed, train_length, live_run_date, activity
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  `);
  const insertDay = db.prepare(`
    INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled)
    VALUES (?, ?, ?, ?)
  `);
  const insertUpdate = db.prepare(`
    INSERT INTO applied_updates (
      service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags, update_run_date
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
  `);

  // Target service (BHM -> EUS) with dirty live values to be cleaned.
  insertJourney.run("G_TARGET", "Y12345", "261229", "261229", "1111111", "BHM", "EUS", "0800", "VT", "P", "deactivated");
  insertCall.run("G_TARGET", 1, "BIRMNEW", "BHM", null, "0800", null, "0805", "4B", "4A", 1, 11, "261229", "call");
  insertCall.run("G_TARGET", 2, "EUSTON", "EUS", "0920", null, "0925", null, "9", "7", 0, 11, "261229", "call");
  insertDay.run("Y12345", "261229", "G_TARGET", 1);

  // Competing service within ±30 min at BHM (0815).
  insertJourney.run("G_COMP", "Y22222", "261229", "261229", "1111111", "BHM", "EUS", "0815", "LN", "P", "published");
  insertCall.run("G_COMP", 1, "BIRMNEW", "BHM", null, "0815", null, null, "1", "1", 0, null, null, "call");
  insertDay.run("Y22222", "261229", "G_COMP", 0);

  // Far service outside ±30 min at BHM (1100) — must be excluded.
  insertJourney.run("G_FAR", "Y33333", "261229", "261229", "1111111", "BHM", "EUS", "1100", "VT", "P", "published");
  insertCall.run("G_FAR", 1, "BIRMNEW", "BHM", null, "1100", null, null, "2", "2", 0, null, null, "call");
  insertDay.run("Y33333", "261229", "G_FAR", 0);

  // One pre-departure TS update (07:53 UTC) and one mid-journey TS update (08:10 UTC).
  const tsPayload = JSON.stringify({
    rid: "202612290800001",
    uid: "Y12345",
    ssd: "2026-12-29",
    Location: [{ tpl: "BIRMNEW", dep: { et: "08:04" }, plat: "4B" }],
  });
  insertUpdate.run("G_TARGET", "TS", "202612290800001", tsPayload, "2026-12-29T07:53:00.000Z", 10, "[]", "261229");
  const tsPayload2 = JSON.stringify({
    rid: "202612290800001",
    uid: "Y12345",
    ssd: "2026-12-29",
    Location: [{ tpl: "EUSTON", arr: { et: "09:27" } }],
  });
  insertUpdate.run("G_TARGET", "TS", "202612290800001", tsPayload2, "2026-12-29T08:10:00.000Z", 11, "[]", "261229");

  db.close();
  return path;
}

test("harvestBundle cleans base schedule, captures ±30m competitors, and coordinator replays updates", () => {
  const dir = mkdtempSync(join(tmpdir(), "ukrt-harvest-test-"));
  const bundlesDir = join(dir, "bundles");
  try {
    const sqlitePath = createFixtureSqlite(dir);
    const geo = new Map([
      ["BHM", { lat: 52.4777, lon: -1.8989 }],
      ["EUS", { lat: 51.5282, lon: -0.1337 }],
    ]);
    const bundle = harvestBundle({
      sqlitePath,
      serviceGuid: "G_TARGET",
      runDate: "261229",
      geo,
    });

    assert.deepEqual(bundle.competingServiceGuids, ["G_COMP"]);
    const targetJourney = bundle.journeys.find((j) => j.service_guid === "G_TARGET");
    assert.equal(targetJourney?.status, "published");
    const targetCall = bundle.callingPoints.find((c) => c.service_guid === "G_TARGET" && c.seq === 1);
    assert.equal(targetCall?.forecast_dep, null);
    assert.equal(targetCall?.platform, "4A");
    assert.equal(targetCall?.platform_suppressed, 0);
    assert.equal(targetCall?.train_length, null);
    assert.equal(bundle.appliedUpdates.length, 2);

    writeBundleToDisk(bundle, bundlesDir);

    const motions: string[] = [];
    const coordinator = createSimulatorCoordinator({
      bundlesDir,
      autoTick: false,
      adb: {
        sendGeoFix: () => {},
        sendMotion: (m) => motions.push(m),
        lastWarning: () => null,
        deviceSerial: () => "emulator-5554",
      },
    });
    try {
      const loaded = coordinator.loadBundle(bundle.bundleId);
      assert.equal(loaded.active, true);
      // Starts at origin - 5m (07:55 UTC) -> pre-applies the 07:53 update only.
      assert.equal(loaded.appliedUpdateCount, 1);
      assert.match(coordinator.clockHeaderValue() ?? "", /; rate=0$/);

      const simDb = coordinator.getDatabase()!;
      const bhm = simDb
        .prepare("SELECT forecast_dep, platform FROM calling_points WHERE service_guid = 'G_TARGET' AND seq = 1")
        .get() as { forecast_dep: string | null; platform: string | null };
      assert.equal(bhm.forecast_dep, "0804");
      assert.equal(bhm.platform, "4B");

      const started = coordinator.start(5);
      assert.equal(started.rate, 5);
      assert.match(coordinator.clockHeaderValue() ?? "", /; rate=5$/);

      // Advance past 08:10 update.
      const advanced = coordinator.advanceTo(Date.parse("2026-12-29T08:15:00.000Z"));
      assert.equal(advanced.appliedUpdateCount, 2);
      const eus = simDb
        .prepare("SELECT forecast_arr FROM calling_points WHERE service_guid = 'G_TARGET' AND seq = 2")
        .get() as { forecast_arr: string | null };
      assert.equal(eus.forecast_arr, "0927");
      assert.ok(motions.includes("IN_VEHICLE"));

      // Reset re-seeds clean DB and rewinds.
      const reset = coordinator.reset();
      assert.equal(reset.appliedUpdateCount, 1);

      // Stop clears X-Simulated-Clock header.
      coordinator.stop();
      assert.equal(coordinator.clockHeaderValue(), null);
    } finally {
      coordinator.dispose();
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
