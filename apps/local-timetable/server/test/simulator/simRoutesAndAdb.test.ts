import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { test } from "node:test";
import BetterSqlite3 from "better-sqlite3";
import { createTimetableHttpServer } from "../../src/httpServer.js";
import { SCHEMA_SQL } from "../../src/sqliteSchema.js";
import { createAdbEmulatorDriver } from "../../src/simulator/adbDriver.js";
import { createSimulatorCoordinator } from "../../src/simulator/coordinator.js";
import { harvestBundle, writeBundleToDisk } from "../../src/simulator/harvest.js";

function seedFixtureDb(dir: string): string {
  const sqlitePath = join(dir, "fixture.sqlite");
  const db = new BetterSqlite3(sqlitePath);
  db.exec(SCHEMA_SQL);
  db.prepare(
    `INSERT INTO journeys (
      service_guid, train_uid, run_date, date_runs_to, days_run,
      origin_crs, dest_crs, origin_std, toc, stp_indicator, status
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).run("G_SIM", "Y10001", "261229", "261229", "1111111", "BHM", "EUS", "0800", "VT", "P", "published");
  db.prepare(
    `INSERT INTO calling_points (
      service_guid, seq, tiploc, crs, public_arr, public_dep,
      forecast_arr, forecast_dep, platform, planned_platform,
      platform_suppressed, train_length, live_run_date, activity
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).run("G_SIM", 1, "BIRMNEW", "BHM", null, "0800", null, null, "4A", "4A", 0, null, null, "call");
  db.prepare(
    `INSERT INTO calling_points (
      service_guid, seq, tiploc, crs, public_arr, public_dep,
      forecast_arr, forecast_dep, platform, planned_platform,
      platform_suppressed, train_length, live_run_date, activity
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).run("G_SIM", 2, "EUSTON", "EUS", "0900", null, null, null, "7", "7", 0, null, null, "call");
  db.prepare(
    `INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled)
     VALUES (?, ?, ?, ?)`,
  ).run("Y10001", "261229", "G_SIM", 0);
  db.close();
  return sqlitePath;
}

test("adbEmulatorDriver discovers single emulator, sends geo fix & motion, and degrades gracefully", () => {
  const calls: Array<{ file: string; args: string[] }> = [];
  const warnings: string[] = [];
  const driver = createAdbEmulatorDriver({
    exec: (file, args, cb) => {
      calls.push({ file, args });
      if (args[0] === "devices") {
        cb(null, "List of devices attached\nemulator-5554\tdevice\n", "");
        return;
      }
      cb(null, "", "");
    },
    onWarn: (msg) => warnings.push(msg),
  });

  driver.sendGeoFix({
    epochMs: 0,
    lat: 52.4777,
    lon: -1.8989,
    altM: 50,
    speedMps: 12.5,
    motion: "IN_VEHICLE",
    stopCrs: null,
    legIndex: 0,
  });
  driver.sendMotion("IN_VEHICLE");
  // Duplicate motion state should be deduplicated.
  driver.sendMotion("IN_VEHICLE");
  driver.sendMotion("STILL");

  assert.equal(driver.deviceSerial(), "emulator-5554");
  assert.equal(warnings.length, 0);
  const geoCall = calls.find((c) => c.args.includes("geo"));
  assert.ok(geoCall);
  assert.equal(geoCall.args[5], "-1.898900"); // lon before lat
  assert.equal(geoCall.args[6], "52.477700");
  assert.equal(calls.filter((c) => c.args.includes("broadcast")).length, 2);

  // Graceful degradation when adb fails or no emulators are connected.
  const missingWarnings: string[] = [];
  const missing = createAdbEmulatorDriver({
    exec: (_f, _a, cb) => cb(new Error("ENOENT"), "", ""),
    onWarn: (m) => missingWarnings.push(m),
  });
  missing.sendMotion("STILL");
  assert.match(missing.lastWarning() ?? "", /adb unavailable/);
  assert.equal(missingWarnings.length, 1);

  const noneConnected = createAdbEmulatorDriver({
    exec: (_f, _a, cb) => cb(null, "List of devices attached\n", ""),
    onWarn: () => {},
  });
  noneConnected.sendMotion("STILL");
  assert.match(noneConnected.lastWarning() ?? "", /No connected Android emulator/);

  const multiConnected = createAdbEmulatorDriver({
    exec: (_f, _a, cb) =>
      cb(null, "List of devices attached\nemulator-5554\tdevice\nemulator-5556\tdevice\n", ""),
    onWarn: () => {},
  });
  multiConnected.sendMotion("STILL");
  assert.match(multiConnected.lastWarning() ?? "", /Multiple emulators connected/);
});

test("/sim HTTP routes serve UI, state, load/start/rate/pause/jump/reset/stop and clock header", async () => {
  const dir = mkdtempSync(join(tmpdir(), "ukrt-sim-http-"));
  const bundlesDir = join(dir, "bundles");
  try {
    const sqlitePath = seedFixtureDb(dir);
    const geo = new Map([
      ["BHM", { lat: 52.4777, lon: -1.8989 }],
      ["EUS", { lat: 51.5282, lon: -0.1337 }],
    ]);
    const bundle = harvestBundle({ sqlitePath, serviceGuid: "G_SIM", runDate: "261229", geo });
    writeBundleToDisk(bundle, bundlesDir);

    const simulator = createSimulatorCoordinator({ bundlesDir, autoTick: false });
    const server = createTimetableHttpServer({ simulator, geoCodes: new Set(["BHM", "EUS"]) });
    await new Promise<void>((resolve) => server.listen(0, resolve));
    const addr = server.address() as { port: number };
    const base = `http://127.0.0.1:${addr.port}`;

    try {
      const htmlRes = await fetch(`${base}/sim`);
      assert.equal(htmlRes.status, 200);
      assert.ok((await htmlRes.text()).includes("Journey &amp; Speed Simulator"));
      assert.equal(htmlRes.headers.get("x-simulated-clock"), null);

      const badLoad = await fetch(`${base}/sim/load`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({}),
      });
      assert.equal(badLoad.status, 400);

      const loadRes = await fetch(`${base}/sim/load`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ bundleId: bundle.bundleId }),
      });
      assert.equal(loadRes.status, 200);
      assert.match(loadRes.headers.get("x-simulated-clock") ?? "", /; rate=0$/);

      const startRes = await fetch(`${base}/sim/start`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ rate: 5 }),
      });
      assert.equal(startRes.status, 200);
      assert.match(startRes.headers.get("x-simulated-clock") ?? "", /; rate=5$/);

      const badRate = await fetch(`${base}/sim/rate`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ rate: 99 }),
      });
      assert.equal(badRate.status, 400);

      const rateRes = await fetch(`${base}/sim/rate`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ rate: 20 }),
      });
      assert.equal(rateRes.status, 200);
      assert.equal(((await rateRes.json()) as { rate: number }).rate, 20);

      const pauseRes = await fetch(`${base}/sim/pause`, { method: "POST" });
      assert.equal(pauseRes.status, 200);

      const jumpRes = await fetch(`${base}/sim/jump-next-stop`, { method: "POST" });
      assert.equal(jumpRes.status, 200);

      const resetRes = await fetch(`${base}/sim/reset`, { method: "POST" });
      assert.equal(resetRes.status, 200);

      const stopRes = await fetch(`${base}/sim/stop`, { method: "POST" });
      assert.equal(stopRes.status, 200);
      assert.equal(stopRes.headers.get("x-simulated-clock"), null);

      const stateRes = await fetch(`${base}/sim/state`);
      assert.equal(stateRes.status, 200);
      assert.equal(((await stateRes.json()) as { active: boolean }).active, false);
    } finally {
      simulator.dispose();
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});
