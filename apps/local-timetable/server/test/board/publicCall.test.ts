import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  classifyPublicCall,
  classifyStops,
  type StoredStopTimes,
} from "../../src/board/publicCall.js";

type Case = {
  name: string;
  arr: string | null;
  dep: string | null;
  role: "origin" | "intermediate" | "destination";
  expect: { arr: string | null; dep: string | null; pass: boolean };
};

const CASES: Case[] = [
  {
    name: "Rule A: 0000 in both fields of an intermediate stop is a pass (BR1.1)",
    arr: "0000",
    dep: "0000",
    role: "intermediate",
    expect: { arr: null, dep: null, pass: true },
  },
  {
    name: "Rule A: absent in both fields is a pass",
    arr: null,
    dep: null,
    role: "intermediate",
    expect: { arr: null, dep: null, pass: true },
  },
  {
    name: "Rule A: one field absent and the other 0000 is a pass",
    arr: null,
    dep: "0000",
    role: "intermediate",
    expect: { arr: null, dep: null, pass: true },
  },
  {
    name: "Rule B: arrival 2201 with departure 0000 loses only the departure (BR1.2)",
    arr: "2201",
    dep: "0000",
    role: "intermediate",
    expect: { arr: "2201", dep: null, pass: false },
  },
  {
    name: "Rule B: arrival 0000 with departure 0010 loses only the arrival (known edge)",
    arr: "0000",
    dep: "0010",
    role: "intermediate",
    expect: { arr: null, dep: "0010", pass: false },
  },
  {
    name: "Rule B: 2359 with 0000 keeps the real midnight departure",
    arr: "2359",
    dep: "0000",
    role: "intermediate",
    expect: { arr: "2359", dep: "0000", pass: false },
  },
  {
    name: "Rule B: 2358 with 0000 keeps the real midnight departure",
    arr: "2358",
    dep: "0000",
    role: "intermediate",
    expect: { arr: "2358", dep: "0000", pass: false },
  },
  {
    name: "an origin keeps a 0000 departure (BR1.3)",
    arr: null,
    dep: "0000",
    role: "origin",
    expect: { arr: null, dep: "0000", pass: false },
  },
  {
    name: "a destination keeps a 0000 arrival (BR1.3)",
    arr: "0000",
    dep: null,
    role: "destination",
    expect: { arr: "0000", dep: null, pass: false },
  },
  {
    name: "an ordinary intermediate stop is unchanged",
    arr: "0810",
    dep: "0812",
    role: "intermediate",
    expect: { arr: "0810", dep: "0812", pass: false },
  },
];

describe("public-call classifier", () => {
  for (const c of CASES) {
    it(c.name, () => {
      assert.deepEqual(classifyPublicCall(c.arr, c.dep, c.role), c.expect);
    });
  }

  it("an origin reads only its departure and a destination only its arrival", () => {
    assert.deepEqual(classifyPublicCall("0800", "0801", "origin"), {
      arr: null,
      dep: "0801",
      pass: false,
    });
    assert.deepEqual(classifyPublicCall("0800", "0801", "destination"), {
      arr: "0800",
      dep: null,
      pass: false,
    });
  });

  it("never returns a time the input lacked (property check over every pair)", () => {
    const samples = [null, "", "0000", "0001", "0010", "2201", "2358", "2359", "1200"];
    for (const role of ["origin", "intermediate", "destination"] as const) {
      for (const arr of samples) {
        for (const dep of samples) {
          const out = classifyPublicCall(arr, dep, role);
          assert.ok(out.arr === null || out.arr === arr, `arr ${String(arr)}/${String(dep)} ${role}`);
          assert.ok(out.dep === null || out.dep === dep, `dep ${String(arr)}/${String(dep)} ${role}`);
          assert.equal(out.pass, out.arr === null && out.dep === null);
        }
      }
    }
  });
});

describe("classifyStops (BR1.5, BR1.7)", () => {
  const stored: StoredStopTimes[] = [
    { seq: 0, crs: "BHM", publicArr: null, publicDep: "0750" },
    { seq: 1, crs: "SOL", publicArr: "0000", publicDep: "0000" },
    { seq: 2, crs: "LIC", publicArr: "0810", publicDep: "0000" },
    { seq: 3, crs: "WVH", publicArr: "0830", publicDep: null },
  ];

  it("reclassifies by position and time, never by stored activity, and drops passes", () => {
    const stops = classifyStops(stored);
    assert.deepEqual(
      stops.map((s) => [s.seq, s.crs, s.publicArr, s.publicDep]),
      [
        [0, "BHM", null, "0750"],
        [2, "LIC", "0810", null],
        [3, "WVH", "0830", null],
      ],
    );
  });

  it("keeps a 0000 at the origin and the destination", () => {
    const stops = classifyStops([
      { seq: 0, crs: "AAA", publicArr: null, publicDep: "0000" },
      { seq: 1, crs: "BBB", publicArr: "0020", publicDep: "0020" },
      { seq: 2, crs: "CCC", publicArr: "0000", publicDep: null },
    ]);
    assert.deepEqual(stops.map((s) => s.seq), [0, 1, 2]);
    assert.equal(stops[0]?.publicDep, "0000");
    assert.equal(stops[2]?.publicArr, "0000");
  });
});
