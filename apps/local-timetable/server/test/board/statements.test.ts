import assert from "node:assert/strict";
import { describe, it } from "node:test";
import type BetterSqlite3 from "better-sqlite3";
import { detectColumns } from "../../src/board/runDateColumns.js";
import {
  readBoardData,
  readCandidates,
  readLiveColumns,
  readSchemaFlags,
  readUpdates,
  type SchemaFlags,
} from "../../src/board/statements.js";
import { sha256File, openReadOnly } from "./helpers.js";
import { createSyntheticTimetable, simpleService } from "./synthetic.js";
import type { SyntheticService } from "./synthetic.js";

const DAY = "261214";

function service(guid: string, dep: string, runDates = [DAY]): SyntheticService {
  return simpleService({
    guid,
    runDates,
    times: [
      { crs: "BHM", arr: null, dep },
      { crs: "SOL", arr: "0805", dep: "0806" },
      { crs: "WVH", arr: "0830", dep: null },
    ],
  });
}

function flagsOf(db: BetterSqlite3.Database): SchemaFlags {
  return readSchemaFlags(db, detectColumns(db));
}

/** Counts the statements prepared through it (the transaction's own BEGIN and COMMIT are not statements of the board). */
function counting(db: BetterSqlite3.Database): { db: BetterSqlite3.Database; count: () => number } {
  let n = 0;
  const proxy = new Proxy(db, {
    get(target, prop) {
      if (prop === "prepare") {
        return (sql: string) => {
          n += 1;
          return target.prepare(sql);
        };
      }
      const value = (target as unknown as Record<string | symbol, unknown>)[prop];
      return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
    },
  });
  return { db: proxy, count: () => n };
}

describe("board statements S1 to S4", () => {
  it("S1 and S2 find the schedules that call at the station on the given run dates", async () => {
    const { sqlitePath } = await createSyntheticTimetable([
      service("g-1", "0750"),
      service("g-2", "0755", ["261215"]),
      simpleService({ guid: "g-other", runDates: [DAY], times: [{ crs: "AAA", arr: null, dep: "0800" }, { crs: "BBB", arr: "0830", dep: null }] }),
    ]);
    const db = openReadOnly(sqlitePath);
    const data = readCandidates(db, flagsOf(db), { crs: "SOL", runDates: [DAY] });
    db.close();
    assert.deepEqual(data.dayRecords.map((d) => [d.serviceGuid, d.runDate, d.cancelled]), [["g-1", DAY, false]]);
    assert.equal(data.stops.length, 3);
    assert.deepEqual(data.stops.map((s) => s.seq), [0, 1, 2]);
  });

  it("S2 returns live columns only for the stops at the requested station", async () => {
    const svc = service("g-1", "0750");
    const withLive: SyntheticService = {
      ...svc,
      stops: svc.stops.map((stop) => ({
        ...stop,
        live: { runDate: DAY, forecastArr: "0900", forecastDep: "0901", platform: "7", trainLength: 4 },
      })),
    };
    const { sqlitePath } = await createSyntheticTimetable([withLive]);
    const db = openReadOnly(sqlitePath);
    const data = readCandidates(db, flagsOf(db), { crs: "SOL", runDates: [DAY] });
    db.close();
    const at = (crs: string) => data.stops.find((s) => s.crs === crs);
    assert.equal(at("SOL")?.forecastArr, "0900");
    assert.equal(at("SOL")?.platform, "7");
    assert.equal(at("SOL")?.liveRunDate, DAY);
    assert.equal(at("BHM")?.forecastArr, null);
    assert.equal(at("BHM")?.platform, null);
    assert.equal(at("BHM")?.liveRunDate, null);
  });

  it("S3 reads every live column and S4 reads the updates of only the schedules asked for", async () => {
    const tagged: SyntheticService = {
      ...service("g-1", "0750"),
      deactivated: [DAY],
      eventTags: [{ runDate: DAY, tag: "cancelled" }],
    };
    const { sqlitePath } = await createSyntheticTimetable([tagged, service("g-2", "0800")]);
    const db = openReadOnly(sqlitePath);
    const flags = flagsOf(db);
    const live = readLiveColumns(db, flags, ["g-1"]);
    const updates = readUpdates(db, flags, ["g-1"], [DAY]);
    const none = readUpdates(db, flags, ["g-1"], ["261299"]);
    const all = readUpdates(db, flags, ["g-1", "g-2"], null);
    db.close();
    assert.equal(live.length, 3);
    assert.ok(live.every((row) => row.serviceGuid === "g-1"));
    assert.deepEqual(updates.map((u) => [u.updateType, u.updateRunDate]), [["deactivated", DAY], ["TS", DAY]]);
    assert.equal(none.length, 0);
    assert.equal(all.length, 2);
  });

  it("binds parameters: hostile text finds nothing and changes nothing", async () => {
    const { sqlitePath } = await createSyntheticTimetable([service("g-1", "0750")]);
    const before = sha256File(sqlitePath);
    const db = openReadOnly(sqlitePath);
    const flags = flagsOf(db);
    const hostile = "SOL'; DROP TABLE journeys; --";
    const data = readCandidates(db, flags, { crs: hostile, runDates: [hostile, DAY] });
    const live = readLiveColumns(db, flags, [hostile]);
    const updates = readUpdates(db, flags, [hostile], [hostile]);
    const intact = db.prepare("SELECT COUNT(*) AS n FROM journeys").get() as { n: number };
    db.close();
    assert.equal(data.dayRecords.length, 0);
    assert.equal(live.length, 0);
    assert.equal(updates.length, 0);
    assert.equal(intact.n, 1);
    assert.equal(sha256File(sqlitePath), before);
  });

  it("one board request runs at most four statements, whatever the size of the station", async () => {
    const services = Array.from({ length: 150 }, (_, i) =>
      service(`g-${String(i).padStart(3, "0")}`, "0750"),
    );
    const { sqlitePath } = await createSyntheticTimetable(services);
    const raw = openReadOnly(sqlitePath);
    const flags = flagsOf(raw);
    const counted = counting(raw);
    const result = readBoardData(counted.db, flags, { crs: "SOL", runDates: [DAY] }, (candidates) => ({
      value: candidates.dayRecords.length,
      rows: candidates.dayRecords.slice(0, 10).map((d) => ({ serviceGuid: d.serviceGuid, runDate: d.runDate })),
    }));
    raw.close();
    assert.equal(result.value, 150);
    assert.ok(counted.count() <= 4, `ran ${counted.count()} statements`);
    assert.equal(new Set(result.live.map((l) => l.serviceGuid)).size, 10);
  });

  it("an old-schema file answers with scheduled values and no run dates", async () => {
    const svc = service("g-1", "0750");
    const live: SyntheticService = {
      ...svc,
      stops: svc.stops.map((stop) => ({
        ...stop,
        live: { runDate: DAY, forecastArr: "0900", forecastDep: "0901", platform: "7", trainLength: 4 },
      })),
    };
    const { sqlitePath } = await createSyntheticTimetable([{ ...live, deactivated: [DAY] }], { oldSchema: true });
    const db = openReadOnly(sqlitePath);
    const flags = flagsOf(db);
    assert.equal(flags.hasRunDateColumns, false);
    const data = readCandidates(db, flags, { crs: "SOL", runDates: [DAY] });
    const rows = readLiveColumns(db, flags, ["g-1"]);
    const updates = readUpdates(db, flags, ["g-1"], [DAY]);
    db.close();
    assert.equal(data.stops.find((s) => s.crs === "SOL")?.liveRunDate, null);
    assert.ok(rows.every((row) => row.liveRunDate === null));
    assert.equal(updates.length, 1);
    assert.equal(updates[0]?.updateRunDate, null);
  });
});
