import assert from "node:assert/strict";
import { describe, it } from "node:test";
import type BetterSqlite3 from "better-sqlite3";
import { openReadOnly, sha256File } from "./helpers.js";
import { fixedClock, startServer } from "./serverHelper.js";
import { createSyntheticTimetable, simpleService } from "./synthetic.js";

const DAY = "261214";

/** Opens the file read-only and records the text of every statement prepared. */
function spyingOpener(log: string[]): (path: string) => BetterSqlite3.Database {
  return (path) => {
    const db = openReadOnly(path);
    return new Proxy(db, {
      get(target, prop) {
        if (prop === "prepare") {
          return (sql: string) => {
            log.push(sql);
            return target.prepare(sql);
          };
        }
        const value = (target as unknown as Record<string | symbol, unknown>)[prop];
        return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
      },
    });
  };
}

const HOSTILE_VALUES = [
  "SOL'; DROP TABLE journeys; --",
  "%27%20OR%201%3D1%20--",
  "A".repeat(5000),
  "%00%0d%0a",
  "../../etc/passwd",
  "SOL%2CBHM",
  "\u202e\u0000",
  "1e999",
  "-1",
  "0x10",
];

describe("hostile input on /board and /service (NFR5.1, NFR5.3)", () => {
  it("never reaches the statement text, never gives a 500, never changes the file", async () => {
    const timetable = await createSyntheticTimetable([
      simpleService({
        guid: "g-1",
        runDates: [DAY],
        times: [
          { crs: "BHM", arr: null, dep: "0800" },
          { crs: "SOL", arr: "0815", dep: "0816" },
          { crs: "WVH", arr: "0840", dep: null },
        ],
      }),
    ]);
    const before = sha256File(timetable.sqlitePath);
    const statements: string[] = [];
    const server = await startServer({
      sqlitePath: timetable.sqlitePath,
      clock: fixedClock(DAY, "0700"),
      geoCodes: new Set(["BHM", "SOL", "WVH"]),
      openDatabase: spyingOpener(statements),
    });
    const names = ["crs", "toCrs", "mode", "after", "before", "limit", "guid", "runDate"];
    try {
      for (const value of HOSTILE_VALUES) {
        for (const name of names) {
          const board = await server.get(`/board?crs=SOL&mode=departures&${name}=${value}`);
          assert.ok(board.status !== 500, `board ${name}=${value.slice(0, 20)} gave 500`);
          const service = await server.get(`/service?guid=g-1&${name}=${value}`);
          assert.ok(service.status !== 500, `service ${name}=${value.slice(0, 20)} gave 500`);
        }
        // The value as the only parameter, and in every position of a legacy request.
        for (const path of [
          `/board?crs=${value}`,
          `/board?crs=SOL&toCrs=${value}`,
          `/service?guid=${value}`,
          `/service?guid=g-1&runDate=${value}`,
        ]) {
          const reply = await server.get(path);
          assert.ok(reply.status === 200 || reply.status === 400 || reply.status === 404, `${path.slice(0, 40)} gave ${reply.status}`);
        }
      }
      // A repeated parameter uses its first value (contract), whatever the later ones hold.
      const pairs: Array<[string, string]> = [
        ["/board?crs=SOL&crs=BHM&mode=departures", "/board?crs=SOL&mode=departures"],
        ["/board?crs=SOL&mode=departures&mode=arrivals", "/board?crs=SOL&mode=departures"],
        ["/board?crs=SOL&mode=departures&limit=1&limit=2", "/board?crs=SOL&mode=departures&limit=1"],
        ["/board?crs=SOL&mode=departures&limit=1&limit=%27%3B--", "/board?crs=SOL&mode=departures&limit=1"],
        ["/service?guid=g-1&guid=g-2", "/service?guid=g-1"],
      ];
      for (const [repeated, single] of pairs) {
        const a = await server.get(repeated);
        const b = await server.get(single);
        assert.equal(a.status, b.status, repeated);
        assert.equal(a.text, b.text, repeated);
      }
    } finally {
      await server.close();
    }
    assert.ok(statements.length > 0, "the spy saw the real statements");
    for (const sql of statements) {
      assert.ok(!sql.includes("DROP"), "no input text in a statement");
      assert.ok(!sql.includes("passwd"), "no input text in a statement");
      assert.ok(!sql.includes("AAAAAAAA"), "no input text in a statement");
      assert.ok(!/['"]SOL['"]/.test(sql), "the station code is bound, not written in");
      assert.ok(!sql.includes("g-1"), "the guid is bound, not written in");
    }
    assert.equal(sha256File(timetable.sqlitePath), before);
  });

  it("answers an over-long query string within the same bounds, not with a 500", async () => {
    const timetable = await createSyntheticTimetable([
      simpleService({ guid: "g-1", runDates: [DAY], times: [{ crs: "SOL", arr: null, dep: "0800" }] }),
    ]);
    const server = await startServer({
      sqlitePath: timetable.sqlitePath,
      clock: fixedClock(DAY, "0700"),
      geoCodes: new Set(["SOL"]),
    });
    try {
      const long = `/board?crs=SOL&mode=departures&x=${"y".repeat(60000)}`;
      const reply = await server.get(long);
      assert.ok([200, 400, 414, 431].includes(reply.status), `gave ${reply.status}`);
    } finally {
      await server.close();
    }
  });
});
