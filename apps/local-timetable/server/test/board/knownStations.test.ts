import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  createKnownStationRegistry,
  readGeneration,
  readTimetableCodes,
} from "../../src/board/knownStations.js";
import { createSyntheticTimetable, insertGeneration, simpleService } from "./synthetic.js";
import { createTempDb, openReadOnly } from "./helpers.js";
import type { SyntheticService } from "./synthetic.js";

const svc: SyntheticService = {
  serviceGuid: "g-1",
  trainUid: "U-1",
  runDates: ["261214"],
  cancelledOn: [],
  deactivated: [],
  eventTags: [],
  stops: [
    { crs: "BHM", kind: "call", publicArr: null, publicDep: "0750", platform: null },
    { crs: "SMW", kind: "call", publicArr: "0000", publicDep: "0000", platform: null },
    { crs: "XGQ", kind: "pass", publicArr: null, publicDep: null, platform: null },
    { crs: "ALE", kind: "call", publicArr: "0810", publicDep: "0811", platform: null },
    { crs: "WVH", kind: "call", publicArr: "0830", publicDep: null, platform: null },
  ],
};

describe("known stations (BR2.8, NFR1.4)", () => {
  it("the timetable set holds codes with a public call, not passes or 0000/0000 stops", async () => {
    const { sqlitePath } = await createSyntheticTimetable([svc]);
    const db = openReadOnly(sqlitePath);
    const codes = readTimetableCodes(db);
    db.close();
    assert.deepEqual([...codes].sort(), ["ALE", "BHM", "WVH"]);
  });

  it("a station whose only call is a 0000 origin departure or destination arrival is known", async () => {
    const { sqlitePath } = await createSyntheticTimetable([
      simpleService({ guid: "g-m", runDates: ["261214"], times: [{ crs: "AAA", arr: null, dep: "0000" }, { crs: "BBB", arr: "0000", dep: null }] }),
    ]);
    const db = openReadOnly(sqlitePath);
    const codes = readTimetableCodes(db);
    db.close();
    assert.deepEqual([...codes].sort(), ["AAA", "BBB"]);
  });

  it("a code is known when it is in the geo set or the timetable set", async () => {
    const { sqlitePath } = await createSyntheticTimetable([svc]);
    const registry = createKnownStationRegistry(new Set(["BHM", "SOL"]));
    const db = openReadOnly(sqlitePath);
    const known = registry.forFile(db, sqlitePath);
    db.close();
    assert.equal(known.has("SOL"), true); // geo only
    assert.equal(known.has("ALE"), true); // timetable only
    assert.equal(known.has("SMW"), false);
    assert.equal(known.has("ZZZ"), false);
    assert.equal(registry.inGeo("ALE"), false);
    assert.equal(registry.inGeo("SOL"), true);
  });

  it("reads the set once per generation and rebuilds it when the generation changes", async () => {
    const { sqlitePath, db: writable } = await createTempDb();
    insertGeneration(writable);
    const registry = createKnownStationRegistry(new Set());
    let reads = 0;
    const open = () => {
      const db = openReadOnly(sqlitePath);
      const prepare = db.prepare.bind(db);
      db.prepare = ((sql: string) => {
        if (sql.includes("SELECT DISTINCT cp.crs")) reads += 1;
        return prepare(sql);
      }) as typeof db.prepare;
      return db;
    };
    const askFirst = open();
    registry.forFile(askFirst, sqlitePath);
    registry.forFile(askFirst, sqlitePath);
    askFirst.close();
    assert.equal(reads, 1);

    insertGeneration(writable, { loadDay: "20261215", hdSequence: "992", loadedAt: "2026-12-15T03:00:00.000Z" });
    const askSecond = open();
    registry.forFile(askSecond, sqlitePath);
    askSecond.close();
    writable.close();
    assert.equal(reads, 2);
  });

  it("the set follows the generation: a new load with another station is picked up", async () => {
    const { sqlitePath, db: writable } = await createTempDb();
    insertGeneration(writable);
    const registry = createKnownStationRegistry(new Set());
    const first = openReadOnly(sqlitePath);
    assert.equal(registry.forFile(first, sqlitePath).has("ALE"), false);
    first.close();
    // a new load: another generation holding a service that calls at ALE
    writable.close();
    const { sqlitePath: second } = await createSyntheticTimetable([svc], {
      generation: { loadDay: "20261215", hdSequence: "992", loadedAt: "2026-12-15T03:00:00.000Z" },
    });
    const next = openReadOnly(second);
    assert.equal(registry.forFile(next, second).has("ALE"), true);
    assert.equal(readGeneration(next), "20261215|992|2026-12-15T03:00:00.000Z");
    next.close();
  });
});
