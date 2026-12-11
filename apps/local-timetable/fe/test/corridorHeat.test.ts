import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  HEAT_BAD,
  HEAT_MID,
  HEAT_NONE,
  HEAT_OK,
  corridorTraffic,
  heatColor,
  heatScore,
  journeyTouchesCorridor,
  paintCorridors,
} from "../src/corridorHeat.js";
import type { CorridorLayout, NetworkTrain } from "../src/types.js";

function corridor(
  from: string,
  to: string,
  via: string[] = [],
  color = "#7dffa8",
): CorridorLayout {
  return {
    from,
    to,
    via,
    points: [
      { x: 0, y: 0 },
      { x: 10, y: 0 },
    ],
    color,
  };
}

function service(
  guid: string,
  stops: Array<{ crs: string }>,
  opts: Partial<NetworkTrain> = {},
): NetworkTrain {
  return {
    serviceGuid: guid,
    problem: false,
    statusLabel: "on time",
    stops: stops.map((stop) => ({ crs: stop.crs, arr: null, dep: null })),
    ...opts,
  };
}

describe("journeyTouchesCorridor", () => {
  const mid = corridor("EUS", "CRE", ["MKC", "RUG"]);

  it("matches when Journey calling stops share an adjacent Station pair", () => {
    assert.equal(
      journeyTouchesCorridor(
        [
          { crs: "EUS", arr: null, dep: "1200" },
          { crs: "MKC", arr: "1230", dep: "1232" },
          { crs: "RUG", arr: "1300", dep: null },
        ],
        mid,
      ),
      true,
    );
  });

  it("matches reverse Journey direction on the same corridor", () => {
    assert.equal(
      journeyTouchesCorridor(
        [
          { crs: "CRE", arr: null, dep: "1200" },
          { crs: "RUG", arr: "1230", dep: null },
        ],
        mid,
      ),
      true,
    );
  });

  it("does not match an unrelated Journey", () => {
    assert.equal(
      journeyTouchesCorridor(
        [
          { crs: "BHM", arr: null, dep: "1200" },
          { crs: "STA", arr: "1300", dep: null },
        ],
        mid,
      ),
      false,
    );
  });
});

describe("heatScore / heatColor", () => {
  it("returns null / no-traffic blue when empty", () => {
    assert.equal(heatScore({ onTime: 0, delayed: 0, cancelled: 0 }), null);
    assert.equal(heatColor(null), HEAT_NONE);
  });

  it("maps all on-time to green", () => {
    assert.equal(heatScore({ onTime: 3, delayed: 0, cancelled: 0 }), 0);
    assert.equal(heatColor(0), HEAT_OK);
  });

  it("weights a cancelled service as triple a delayed one", () => {
    const oneCancelled = heatScore({ onTime: 2, delayed: 0, cancelled: 1 });
    const oneDelayed = heatScore({ onTime: 2, delayed: 1, cancelled: 0 });
    assert.equal(oneCancelled, 1);
    assert.ok(oneDelayed !== null && oneDelayed < 1);
    assert.ok(oneDelayed! < oneCancelled!);
  });

  it("interpolates mid and bad ends of the scale", () => {
    assert.equal(heatColor(0.5), HEAT_MID);
    assert.equal(heatColor(1), HEAT_BAD);
  });
});

describe("corridorTraffic / paintCorridors", () => {
  const corridors = [
    corridor("EUS", "MKC"),
    corridor("MKC", "CRE", ["RUG"]),
    corridor("BHM", "NUN"),
  ];

  it("attributes Journey services across a multi-Station corridor", () => {
    const services = [
      service("ok", [{ crs: "EUS" }, { crs: "MKC" }, { crs: "RUG" }, { crs: "CRE" }]),
      service(
        "late",
        [{ crs: "MKC" }, { crs: "RUG" }, { crs: "CRE" }],
        { problem: true, statusLabel: "delayed" },
      ),
      service(
        "cx",
        [{ crs: "EUS" }, { crs: "MKC" }],
        { problem: true, statusLabel: "cancelled" },
      ),
    ];
    const traffic = corridorTraffic(services, corridors);
    assert.deepEqual(traffic[0], { onTime: 1, delayed: 0, cancelled: 1 });
    assert.deepEqual(traffic[1], { onTime: 1, delayed: 1, cancelled: 0 });
    assert.deepEqual(traffic[2], { onTime: 0, delayed: 0, cancelled: 0 });

    const painted = paintCorridors(corridors, services);
    assert.equal(painted[2]?.color, HEAT_NONE);
    assert.notEqual(painted[0]?.color, HEAT_NONE);
    assert.notEqual(painted[0]?.color, HEAT_OK);
    assert.equal(painted[1]?.color, heatColor(heatScore(traffic[1]!)));
  });
});
