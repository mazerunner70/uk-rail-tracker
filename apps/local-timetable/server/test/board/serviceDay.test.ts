import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  addDays,
  delayAtCall,
  effectiveKey,
  inServiceDay,
  inWindow,
  parseCutover,
  runDatesOf,
  serviceDateOf,
  serviceDayKey,
  windowKeys,
  withPhysicalTimes,
} from "../../src/board/serviceDay.js";

describe("parseCutover (BR3.1)", () => {
  const cases: Array<[string | undefined, string, boolean]> = [
    [undefined, "0400", false],
    ["0400", "0400", false],
    ["04:00", "0400", false],
    ["0530", "0530", false],
    ["05:30", "0530", false],
    ["2359", "2359", false],
    ["25:00", "0400", true],
    ["2500", "0400", true],
    ["0460", "0400", true],
    ["abc", "0400", true],
    ["", "0400", true],
    ["4:00", "0400", true],
    [" 0400", "0400", true],
  ];
  for (const [raw, expected, warns] of cases) {
    it(`${JSON.stringify(raw)} gives ${expected}${warns ? " with one warning" : " silently"}`, () => {
      const warnings: string[] = [];
      assert.equal(parseCutover(raw, (m) => warnings.push(m)), expected);
      assert.equal(warnings.length, warns ? 1 : 0);
    });
  }
});

describe("service date (BR3.2)", () => {
  it("is the calendar date at or after the cutover", () => {
    assert.equal(serviceDateOf("261214", "0400", "0400"), "261214");
    assert.equal(serviceDateOf("261214", "2359", "0400"), "261214");
  });
  it("is the day before when now is before the cutover", () => {
    assert.equal(serviceDateOf("261214", "0359", "0400"), "261213");
    assert.equal(serviceDateOf("261214", "0000", "0400"), "261213");
  });
  it("uses calendar arithmetic across month and year ends", () => {
    assert.equal(serviceDateOf("261201", "0100", "0400"), "261130");
    assert.equal(serviceDateOf("270101", "0100", "0400"), "261231");
    assert.equal(serviceDateOf("280301", "0100", "0400"), "280229");
    assert.equal(addDays("261231", 1), "270101");
  });
  it("reads three run dates (D-U2-2)", () => {
    assert.deepEqual(runDatesOf("261231"), ["261230", "261231", "270101"]);
  });
});

describe("service-day key (BR3.3)", () => {
  const cases: Array<[string, string, number]> = [
    ["0400", "0400", 0],
    ["0401", "0400", 1],
    ["2359", "0400", 1199],
    ["0000", "0400", 1200],
    ["0359", "0400", 1439],
    ["0000", "0000", 0],
    ["0100", "0530", 1170],
  ];
  for (const [hhmm, cutover, key] of cases) {
    it(`${hhmm} with cutover ${cutover} is ${key}`, () => {
      assert.equal(serviceDayKey(hhmm, cutover), key);
    });
  }
});

describe("window (BR3.4)", () => {
  it("has no start and no end when both are absent", () => {
    assert.deepEqual(windowKeys(undefined, undefined, "0400"), { start: 0, end: null });
  });
  it("after equal to the cutover is key 0; before equal to the cutover is 1440", () => {
    assert.deepEqual(windowKeys("0400", "0400", "0400"), { start: 0, end: 1440 });
  });
  it("keeps after inclusive and before exclusive", () => {
    const window = windowKeys("0700", "0800", "0400");
    assert.deepEqual(window, { start: 180, end: 240 });
    assert.equal(inWindow(180, window), true);
    assert.equal(inWindow(239, window), true);
    assert.equal(inWindow(240, window), false);
    assert.equal(inWindow(179, window), false);
  });
  it("after equal to before inside the day is an empty window", () => {
    const window = windowKeys("0700", "0700", "0400");
    assert.equal(inWindow(180, window), false);
  });
  it("no before keeps keys of 1440 or more", () => {
    assert.equal(inWindow(1445, windowKeys("0400", undefined, "0400")), true);
  });
  it("before equal to the cutover drops a delayed 03:55 train", () => {
    assert.equal(inWindow(1445, windowKeys(undefined, "0400", "0400")), false);
    assert.equal(inWindow(1439, windowKeys(undefined, "0400", "0400")), true);
  });
});

describe("physical time (BR3.5)", () => {
  const stop = (publicArr: string | null, publicDep: string | null) => ({
    seq: 0,
    crs: "AAA",
    publicArr,
    publicDep,
  });

  it("adds no day when the times only go forwards", () => {
    const out = withPhysicalTimes([stop(null, "0810"), stop("0830", "0831")]);
    assert.deepEqual(out.map((s) => [s.physicalArr, s.physicalDep]), [[null, 490], [510, 511]]);
  });
  it("adds a day at each backward step across midnight", () => {
    const out = withPhysicalTimes([stop(null, "2350"), stop("0020", "0021"), stop("0045", null)]);
    assert.deepEqual(out.map((s) => [s.physicalArr, s.physicalDep]), [
      [null, 1430],
      [1460, 1461],
      [1485, null],
    ]);
  });
  it("compares the departure with the same call's arrival", () => {
    const out = withPhysicalTimes([stop(null, "2300"), stop("2359", "0001")]);
    assert.deepEqual(out[1] && [out[1].physicalArr, out[1].physicalDep], [1439, 1441]);
  });
  it("skips a stop with no public time", () => {
    const out = withPhysicalTimes([stop(null, "2350"), stop(null, null), stop("0030", null)]);
    assert.deepEqual(out.map((s) => [s.physicalArr, s.physicalDep]), [[null, 1430], [null, null], [1470, null]]);
  });
  it("is an empty list for an empty run", () => {
    assert.deepEqual(withPhysicalTimes([]), []);
  });
});

describe("selection into a service day (BR3.6)", () => {
  it("includes the cutover minute and excludes the next cutover", () => {
    assert.equal(inServiceDay("261214", 4 * 60, "261214", "0400"), true);
    assert.equal(inServiceDay("261214", 4 * 60 - 1, "261214", "0400"), false);
    assert.equal(inServiceDay("261215", 4 * 60 - 1, "261214", "0400"), true);
    assert.equal(inServiceDay("261215", 4 * 60, "261214", "0400"), false);
  });
  it("puts a 23:45 call on run S and a 01:00 call on run S+1 in the same day", () => {
    assert.equal(inServiceDay("261214", 23 * 60 + 45, "261214", "0400"), true);
    assert.equal(inServiceDay("261215", 60, "261214", "0400"), true);
  });
  it("puts the 23:45 call of run S+1 in the next day", () => {
    assert.equal(inServiceDay("261215", 23 * 60 + 45, "261214", "0400"), false);
    assert.equal(inServiceDay("261215", 23 * 60 + 45, "261215", "0400"), true);
  });
  it("puts a call of run S-1 that is past midnight and after the cutover in day S", () => {
    assert.equal(inServiceDay("261213", 1440 + 5 * 60, "261214", "0400"), true);
  });
});

describe("delay at the call (BR4.2) and effective key (BR4.3)", () => {
  it("is zero with no forecast", () => assert.equal(delayAtCall("0800", null, false), 0));
  it("is zero for a cancelled call", () => assert.equal(delayAtCall("0800", "0830", true), 0));
  it("is the lateness in minutes", () => assert.equal(delayAtCall("0800", "0812", false), 12));
  it("is zero for an early train (D14)", () => assert.equal(delayAtCall("0800", "0755", false), 0));
  it("takes the short way round midnight", () => {
    assert.equal(delayAtCall("2355", "0005", false), 10);
    assert.equal(delayAtCall("0005", "2358", false), 0);
  });
  it("does not make a false day of an early forecast across midnight", () => {
    assert.equal(delayAtCall("0005", "2358", false), 0);
  });
  it("adds the delay to the key; a delayed 03:55 train can pass 1440", () => {
    assert.equal(effectiveKey("0355", 10, "0400"), 1445);
    assert.equal(effectiveKey("0800", 0, "0400"), 240);
  });
});
