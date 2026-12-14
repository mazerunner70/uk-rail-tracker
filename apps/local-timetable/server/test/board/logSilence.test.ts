import assert from "node:assert/strict";
import { constants } from "node:fs";
import { describe, it } from "node:test";
import { fixedClock, startServer } from "./serverHelper.js";
import { createSyntheticTimetable, simpleService } from "./synthetic.js";

const DAY = "261214";
const METHODS = ["log", "info", "warn", "error", "debug", "trace"] as const;

/** Runs the body with every console method replaced, and returns what was written through them. */
async function captureConsole(body: () => Promise<void>): Promise<string[]> {
  const written: string[] = [];
  const originals = METHODS.map((name) => console[name]);
  for (const name of METHODS) {
    console[name] = (...args: unknown[]) => {
      written.push(`${name}: ${args.map(String).join(" ")}`);
    };
  }
  try {
    await body();
  } finally {
    METHODS.forEach((name, index) => {
      console[name] = originals[index] as (typeof console)[typeof name];
    });
  }
  return written;
}

describe("/board and /service write nothing to the log (NFR8.2)", () => {
  it("is silent on the 200, 400, 404, 503 and 500 paths", async () => {
    const timetable = await createSyntheticTimetable([
      simpleService({
        guid: "g-1",
        runDates: [DAY],
        times: [
          { crs: "BHM", arr: null, dep: "0800" },
          { crs: "SOL", arr: "0815", dep: "0816" },
        ],
      }),
    ]);
    const geoCodes = new Set(["BHM", "SOL"]);
    const normal = await startServer({ sqlitePath: timetable.sqlitePath, clock: fixedClock(DAY, "0700"), geoCodes });
    const locked = await startServer({
      sqlitePath: timetable.sqlitePath,
      clock: fixedClock(DAY, "0700"),
      geoCodes,
      accessFile: (_path, mode) => {
        if (mode !== constants.F_OK) throw Object.assign(new Error("locked"), { code: "EACCES" });
      },
    });
    const throwing = await startServer({
      sqlitePath: timetable.sqlitePath,
      clock: {
        calendarYyymmdd: () => {
          throw new Error("clock failed");
        },
        nowHhmm: () => "0700",
      },
      geoCodes,
    });
    const statuses: number[] = [];
    try {
      const written = await captureConsole(async () => {
        for (const path of ["/board?crs=SOL", "/board?crs=SOL&mode=departures", "/service?guid=g-1"]) {
          statuses.push((await normal.get(path)).status);
        }
        for (const path of ["/board?crs=SOL&mode=up", "/board?crs=ZZZ&mode=departures", "/service"]) {
          statuses.push((await normal.get(path)).status);
        }
        statuses.push((await normal.get("/service?guid=g-none")).status);
        statuses.push((await locked.get("/board?crs=SOL&mode=departures")).status);
        statuses.push((await locked.get("/service?guid=g-1")).status);
        statuses.push((await throwing.get("/board?crs=SOL&mode=departures")).status);
        statuses.push((await throwing.get("/service?guid=g-1")).status);
      });
      assert.deepEqual(written, []);
    } finally {
      await normal.close();
      await locked.close();
      await throwing.close();
    }
    for (const wanted of [200, 400, 404, 503, 500]) {
      assert.ok(statuses.includes(wanted), `the run covered a ${wanted} (got ${statuses.join(",")})`);
    }
  });
});
