import assert from "node:assert/strict";
import { constants, existsSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { sha256File } from "./helpers.js";
import { fixedClock, startServer } from "./serverHelper.js";
import { createSyntheticTimetable, type SyntheticService } from "./synthetic.js";

const DAY = "261214";
const clock = fixedClock(DAY, "0700");
const GEO = new Set(["BHM", "SOL", "WVH"]);

function service(
  guid: string,
  dep: string,
  options: {
    cancelled?: boolean;
    live?: SyntheticService["stops"][number]["live"];
    deactivated?: string[];
    eventTags?: SyntheticService["eventTags"];
  } = {},
): SyntheticService {
  const minutes = Number(dep.slice(0, 2)) * 60 + Number(dep.slice(2));
  const at = (offset: number): string => {
    const total = minutes + offset;
    return `${String(Math.floor(total / 60)).padStart(2, "0")}${String(total % 60).padStart(2, "0")}`;
  };
  return {
    serviceGuid: guid,
    trainUid: `U-${guid}`,
    runDates: [DAY],
    cancelledOn: options.cancelled ? [DAY] : [],
    deactivated: options.deactivated ?? [],
    eventTags: options.eventTags ?? [],
    stops: [
      { crs: "BHM", kind: "call", publicArr: null, publicDep: dep, platform: null },
      {
        crs: "SOL",
        kind: "call",
        publicArr: at(15),
        publicDep: at(16),
        platform: "1",
        ...(options.live ? { live: options.live } : {}),
      },
      { crs: "WVH", kind: "call", publicArr: at(40), publicDep: null, platform: null },
    ],
  };
}

const DATASET: SyntheticService[] = [
  service("g-1", "0750"),
  service("g-2", "0850", { live: { runDate: DAY, forecastArr: "0915", forecastDep: "0916", platform: "2", trainLength: 4 } }),
  service("g-3", "0950", { cancelled: true }),
];

describe("/board and /service routes", () => {
  it("answers 400 for an invalid parameter even when the timetable is unreadable (BR2.7)", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const server = await startServer({
      sqlitePath: timetable.sqlitePath,
      clock,
      geoCodes: GEO,
      accessFile: (_path, mode) => {
        if (mode !== constants.F_OK) throw Object.assign(new Error("locked"), { code: "EACCES" });
      },
    });
    try {
      assert.equal((await server.get("/board?crs=SOL&mode=sideways")).status, 400);
      assert.equal((await server.get("/board?crs=SOL&mode=departures")).status, 503);
      assert.equal((await server.get("/board?crs=sol&mode=departures")).status, 400);
      assert.equal((await server.get("/service")).status, 400);
      assert.equal((await server.get("/service?guid=g-1&runDate=12")).status, 400);
      assert.equal((await server.get("/service?guid=g-1")).status, 503);
    } finally {
      await server.close();
    }
  });

  it("checks known stations after the file opens: geo or timetable, else 400 (BR2.8)", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: new Set(["SOL"]) });
    try {
      // BHM is not in this geo set but has public calls in the timetable.
      assert.equal((await server.get("/board?crs=BHM&mode=departures")).status, 200);
      assert.equal((await server.get("/board?crs=ZZZ&mode=departures")).status, 400);
      assert.equal((await server.get("/board?crs=SOL&toCrs=ZZZ&mode=departures")).status, 400);
      assert.equal((await server.get("/board?crs=SOL&toCrs=WVH&mode=departures")).status, 200);
      // Legacy mode never checks the station: an unknown code is an empty 200.
      const legacy = await server.get("/board?crs=ZZZ");
      assert.equal(legacy.status, 200);
      assert.deepEqual((legacy.body as { trains: unknown[] }).trains, []);
    } finally {
      await server.close();
    }
  });

  it("uses the failure bodies: { error } for 400 and 404, { reason } for 503", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    const missing = await startServer({ sqlitePath: join(timetable.dir, "nope.sqlite"), clock, geoCodes: GEO });
    try {
      const bad = await server.get("/board?crs=SOL&limit=0");
      assert.deepEqual(Object.keys(bad.body as object), ["error"]);
      const notFound = await server.get("/service?guid=g-none");
      assert.equal(notFound.status, 404);
      assert.deepEqual(Object.keys(notFound.body as object), ["error"]);
      const down = await missing.get("/board?crs=SOL&mode=departures");
      assert.equal(down.status, 503);
      assert.deepEqual(down.body, { reason: "missing" });
      assert.equal(existsSync(join(timetable.dir, "nope.sqlite")), false, "a request never creates the file");
    } finally {
      await server.close();
      await missing.close();
    }
  });

  it("answers GET only: the board and service routes have no other method (BR2.9)", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const before = sha256File(timetable.sqlitePath);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    try {
      for (const path of ["/board?crs=SOL&mode=departures", "/service?guid=g-1"]) {
        for (const method of ["POST", "PUT", "PATCH", "DELETE"]) {
          const reply = await server.send(method, path);
          assert.ok(reply.status >= 400 && reply.status < 500, `${method} ${path} gave ${reply.status}`);
        }
      }
    } finally {
      await server.close();
    }
    assert.equal(sha256File(timetable.sqlitePath), before);
  });

  it("leaves the file byte for byte unchanged on every path, errors included (NFR5.2)", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const before = sha256File(timetable.sqlitePath);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    try {
      for (const path of [
        "/board?crs=SOL",
        "/board?crs=SOL&mode=arrivals&after=0700&before=1200&limit=1",
        "/board?crs=ZZZ&mode=departures",
        "/board?crs=SOL&mode=bad",
        "/service?guid=g-2&runDate=261214",
        "/service?guid=g-2",
        "/service?guid=none",
      ]) {
        await server.get(path);
      }
    } finally {
      await server.close();
    }
    assert.equal(sha256File(timetable.sqlitePath), before);
  });

  it("returns the legacy answer: today's fields plus serviceDate, cutover and runDate, no paging fields (BR6.3, BR6.4)", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    try {
      const reply = await server.get("/board?crs=SOL");
      assert.equal(reply.status, 200);
      const board = (r: { arr: string; dep: string; fa?: string | null; fd?: string | null; platform: string | null; len?: number | null }) => ({
        publicArr: r.arr,
        publicDep: r.dep,
        forecastArr: r.fa ?? null,
        forecastDep: r.fd ?? null,
        arr: r.fa ?? r.arr,
        dep: r.fd ?? r.dep,
        platform: r.platform,
        platformSuppressed: false,
        trainLength: r.len ?? null,
      });
      assert.deepEqual(reply.body, {
        calendarDate: DAY,
        serviceDate: DAY,
        cutover: "0400",
        crs: "SOL",
        trains: [
          {
            serviceGuid: "g-1",
            trainUid: "U-g-1",
            runDate: DAY,
            originCrs: "BHM",
            destCrs: "WVH",
            statusLabel: "on time",
            problem: false,
            delayMinutes: null,
            reachedCrs: null,
            nextCrs: "BHM",
            boardTime: "0806",
            board: board({ arr: "0805", dep: "0806", platform: "1" }),
            eventTags: [],
          },
          {
            serviceGuid: "g-2",
            trainUid: "U-g-2",
            runDate: DAY,
            originCrs: "BHM",
            destCrs: "WVH",
            statusLabel: "delayed",
            problem: true,
            delayMinutes: 10,
            reachedCrs: null,
            nextCrs: "BHM",
            boardTime: "0916",
            board: board({ arr: "0905", dep: "0906", fa: "0915", fd: "0916", platform: "2", len: 4 }),
            eventTags: [],
          },
          {
            serviceGuid: null,
            trainUid: "U-g-3",
            runDate: DAY,
            originCrs: "BHM",
            destCrs: "WVH",
            statusLabel: "cancelled",
            problem: true,
            delayMinutes: null,
            reachedCrs: null,
            nextCrs: null,
            boardTime: "1006",
            board: board({ arr: "1005", dep: "1006", platform: "1" }),
            eventTags: [],
            cancellationLabel: "cancelled",
          },
        ],
      });
    } finally {
      await server.close();
    }
  });

  it("uses the cutover it is started with, in the answer and in the service date (BR3.1, BR3.2)", async () => {
    const timetable = await createSyntheticTimetable(DATASET);
    const server = await startServer({
      sqlitePath: timetable.sqlitePath,
      clock: fixedClock("261215", "0530"),
      cutover: "0600",
      geoCodes: GEO,
    });
    try {
      const reply = await server.get("/board?crs=SOL&mode=departures");
      const body = reply.body as { cutover: string; serviceDate: string; calendarDate: string; trains: unknown[] };
      assert.equal(body.cutover, "0600");
      assert.equal(body.calendarDate, "261215");
      assert.equal(body.serviceDate, "261214");
      assert.equal(body.trains.length, 3, "the 261214 service day is still the one served at 05:30");
    } finally {
      await server.close();
    }
  });

  it("shows deactivation and tags only for the row's own run date (BR5.3, BR5.5)", async () => {
    const timetable = await createSyntheticTimetable([
      {
        ...service("g-d", "0800"),
        runDates: [DAY, "261215"],
        deactivated: [DAY],
        eventTags: [{ runDate: DAY, tag: "late_departure" }],
      },
    ]);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    try {
      const board = await server.get("/board?crs=SOL&mode=departures&before=0400");
      const row = (board.body as { trains: Array<Record<string, unknown>> }).trains[0];
      assert.equal(row?.statusLabel, "deactivated");
      assert.deepEqual(row?.eventTags, ["late_departure"]);
      const on = (await server.get("/service?guid=g-d&runDate=261214")).body as Record<string, unknown>;
      const off = (await server.get("/service?guid=g-d&runDate=261215")).body as Record<string, unknown>;
      assert.equal(on.statusLabel, "deactivated");
      assert.equal(off.statusLabel, "on time");
      assert.deepEqual(off.eventTags, []);
      assert.deepEqual(off.updates, []);
      assert.equal((on.updates as unknown[]).length, 2);
    } finally {
      await server.close();
    }
  });

  it("reads a file written before this release without error and shows scheduled values only (BR5.7)", async () => {
    const timetable = await createSyntheticTimetable(
      [service("g-2", "0850", { live: { runDate: DAY, forecastArr: "0915", forecastDep: "0916", platform: "2", trainLength: 4 } })],
      { oldSchema: true },
    );
    const before = sha256File(timetable.sqlitePath);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    try {
      const board = await server.get("/board?crs=SOL&mode=departures");
      assert.equal(board.status, 200);
      const row = (board.body as { trains: Array<{ statusLabel: string; delayMinutes: number | null; board: { forecastDep: string | null; platform: string | null; trainLength: number | null } }> }).trains[0];
      assert.equal(row?.statusLabel, "on time");
      assert.equal(row?.delayMinutes, null);
      assert.equal(row?.board.forecastDep, null);
      assert.equal(row?.board.platform, null);
      assert.equal(row?.board.trainLength, null);
      const legacy = await server.get("/board?crs=SOL");
      assert.equal(legacy.status, 200);
      const withDate = (await server.get("/service?guid=g-2&runDate=261214")).body as { stops: Array<{ forecastDep: string | null }> };
      assert.equal(withDate.stops[1]?.forecastDep, null);
      const noDate = (await server.get("/service?guid=g-2")).body as { stops: Array<{ forecastDep: string | null }>; delayMinutes: number | null };
      assert.equal(noDate.stops[1]?.forecastDep, "0916", "without a run date it shows what is stored");
      assert.equal(noDate.delayMinutes, 10);
    } finally {
      await server.close();
    }
    assert.equal(sha256File(timetable.sqlitePath), before);
  });

  it("gives /service public calls only, whether the pass is stored as a pass or as raw 0000 (BR7.4)", async () => {
    const withPass: SyntheticService = {
      ...service("g-p", "0800"),
      stops: [
        { crs: "BHM", kind: "call", publicArr: null, publicDep: "0800", platform: null },
        { crs: "XXX", kind: "call", publicArr: "0000", publicDep: "0000", platform: null },
        { crs: "SOL", kind: "call", publicArr: "0815", publicDep: "0816", platform: null },
        { crs: "WVH", kind: "call", publicArr: "0840", publicDep: null, platform: null },
      ],
    };
    const timetable = await createSyntheticTimetable([withPass]);
    const server = await startServer({ sqlitePath: timetable.sqlitePath, clock, geoCodes: GEO });
    try {
      const detail = (await server.get("/service?guid=g-p")).body as { stops: Array<{ crs?: string }>; nextCrs: string | null };
      assert.deepEqual(detail.stops.map((s) => s.crs), ["BHM", "SOL", "WVH"]);
    } finally {
      await server.close();
    }
  });
});
