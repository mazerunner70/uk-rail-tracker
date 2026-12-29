import assert from "node:assert/strict";
import { test } from "node:test";
import {
  buildTrapezoidalTrack,
  renderGpx,
  trapezoidalProfile,
} from "../../src/simulator/trapezoidTrack.js";

test("trapezoidalProfile satisfies 15/70/15 ramp/cruise/decel shape", () => {
  assert.equal(trapezoidalProfile(0).progress, 0);
  assert.equal(trapezoidalProfile(0).speedFactor, 0);
  assert.equal(trapezoidalProfile(1).progress, 1);
  assert.equal(trapezoidalProfile(1).speedFactor, 0);

  const cruise = trapezoidalProfile(0.5);
  assert.ok(Math.abs(cruise.progress - 0.5) < 1e-6);
  assert.ok(Math.abs(cruise.speedFactor - 1 / 0.85) < 1e-6);

  const accel = trapezoidalProfile(0.075);
  assert.ok(accel.speedFactor > 0 && accel.speedFactor < cruise.speedFactor);
  const decel = trapezoidalProfile(0.925);
  assert.ok(Math.abs(decel.speedFactor - accel.speedFactor) < 1e-6);
});

test("buildTrapezoidalTrack skips stops without CRS/geo with warnings and emits dwell", () => {
  const geo = new Map([
    ["BHM", { lat: 52.4777, lon: -1.8989 }],
    ["EUS", { lat: 51.5282, lon: -0.1337 }],
  ]);
  const base = Date.UTC(2026, 11, 29, 8, 0, 0);
  const result = buildTrapezoidalTrack(
    [
      {
        seq: 1,
        tiploc: "BHM",
        crs: "BHM",
        publicArr: null,
        publicDep: "0800",
        arrEpochMs: null,
        depEpochMs: base,
      },
      {
        seq: 2,
        tiploc: "NO_CRS",
        crs: null,
        publicArr: "0810",
        publicDep: "0811",
        arrEpochMs: base + 10 * 60_000,
        depEpochMs: base + 11 * 60_000,
      },
      {
        seq: 3,
        tiploc: "NO_GEO",
        crs: "ZZZ",
        publicArr: "0820",
        publicDep: "0821",
        arrEpochMs: base + 20 * 60_000,
        depEpochMs: base + 21 * 60_000,
      },
      {
        seq: 4,
        tiploc: "EUS",
        crs: "EUS",
        publicArr: "0900",
        publicDep: null,
        arrEpochMs: base + 60 * 60_000,
        depEpochMs: null,
      },
    ],
    geo,
    { sampleIntervalMs: 60_000 },
  );

  assert.equal(result.warnings.length, 2);
  assert.match(result.warnings[0], /missing CRS/);
  assert.match(result.warnings[1], /missing geo/);
  assert.ok(result.track.some((pt) => pt.motion === "STILL" && pt.speedMps === 0));
  assert.ok(result.track.some((pt) => pt.motion === "IN_VEHICLE" && pt.speedMps > 0));

  const gpx = renderGpx("BHM-EUS", result.track);
  assert.ok(gpx.includes("<gpx"));
  assert.ok(gpx.includes("<speed>"));
});
