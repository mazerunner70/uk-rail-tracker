/**
 * BR8.1: every server-scope case and golden response of the shared fixture folder
 * (`apps/local-timetable/contract/board/`) is asserted against the real route, one test each.
 * The fixture is read with U1's loader. The 503 reasons are simulated through the reader's seams.
 */
import assert from "node:assert/strict";
import { constants } from "node:fs";
import type { AddressInfo } from "node:net";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";
import { describe, it } from "node:test";
import {
  loadBoardFixture,
  type BoardCase,
  type BoardRequestSpec,
  type ClockNow,
  type GoldenResponse,
  type JsonObject,
  type StationSets,
  type SyntheticService,
} from "../../../contract/src/boardFixture.js";
import { createTimetableHttpServer } from "../../src/httpServer.js";
import type { AccessFile, OpenDatabase } from "../../src/sqliteReader.js";
import { sha256File } from "./helpers.js";
import { createSyntheticTimetable } from "./synthetic.js";

const require = createRequire(import.meta.url);
const BetterSqlite = require("better-sqlite3") as typeof import("better-sqlite3");

const BOARD_DIR = fileURLToPath(new URL("../../../contract/board", import.meta.url));

type World = {
  services: SyntheticService[];
  now: ClockNow;
  cutover: string;
  stations?: StationSets;
  simulate?: { unavailable: string };
  requests: BoardRequestSpec[];
};

type Answer = { status: number; body: JsonObject };

function errno(code: string): NodeJS.ErrnoException {
  return Object.assign(new Error(code), { code });
}

/** The reader seams that make the timetable unreadable for one of the shared reasons. */
function seamsFor(reason: string): { accessFile?: AccessFile; openDatabase?: OpenDatabase } {
  switch (reason) {
    case "missing":
      return {
        accessFile: () => {
          throw errno("ENOENT");
        },
      };
    case "deleted":
      return {
        accessFile: (_path, mode) => {
          if (mode !== constants.F_OK) throw errno("ENOENT");
        },
      };
    case "locked":
      return {
        accessFile: (_path, mode) => {
          if (mode !== constants.F_OK) throw errno("EACCES");
        },
      };
    case "older-schema":
      return { openDatabase: () => new BetterSqlite(":memory:") };
    default:
      throw new Error(`no simulation for reason ${reason}`);
  }
}

/** The geo set of a case: its `stations.geo`, else every code the case names (all are known). */
function geoCodesOf(world: World): Set<string> {
  if (world.stations) return new Set(world.stations.geo);
  const codes = new Set<string>();
  for (const service of world.services) for (const stop of service.stops) codes.add(stop.crs);
  for (const request of world.requests) {
    if (request.kind === "board") {
      codes.add(request.crs);
      if (request.toCrs) codes.add(request.toCrs);
    }
  }
  return codes;
}

function pathFor(request: BoardRequestSpec): string {
  const params = new URLSearchParams();
  if (request.kind === "board") {
    params.set("crs", request.crs);
    for (const name of ["toCrs", "mode", "after", "before", "limit"] as const) {
      const value = request[name];
      if (value !== undefined) params.set(name, value);
    }
    return `/board?${params.toString()}`;
  }
  params.set("guid", request.guid);
  if (request.runDate !== undefined) params.set("runDate", request.runDate);
  return `/service?${params.toString()}`;
}

async function answerAt(port: number, path: string): Promise<Answer> {
  const response = await fetch(`http://127.0.0.1:${port}${path}`);
  return { status: response.status, body: (await response.json()) as JsonObject };
}

/** Runs the world's requests through a real server on a throwaway file, and checks the file is unchanged. */
async function run(world: World, paths: string[]): Promise<Answer[]> {
  const timetable = await createSyntheticTimetable(world.services);
  const before = sha256File(timetable.sqlitePath);
  const seams = world.simulate ? seamsFor(world.simulate.unavailable) : {};
  const server = createTimetableHttpServer({
    sqlitePath: timetable.sqlitePath,
    clock: { calendarYyymmdd: () => world.now.date, nowHhmm: () => world.now.time },
    cutover: world.cutover,
    geoCodes: geoCodesOf(world),
    ...seams,
  });
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  try {
    const port = (server.address() as AddressInfo).port;
    const answers: Answer[] = [];
    for (const path of paths) answers.push(await answerAt(port, path));
    return answers;
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
    assert.equal(sha256File(timetable.sqlitePath), before, "a request must never change the timetable file");
  }
}

function assertAnswer(actual: Answer, expected: Answer, label: string): void {
  assert.equal(actual.status, expected.status, `${label}: status`);
  if (expected.status === 400 || expected.status === 404 || expected.status === 500) {
    assert.deepEqual(Object.keys(actual.body), ["error"], `${label}: failure body keys`);
    assert.equal(typeof actual.body.error, "string", `${label}: error text`);
    return;
  }
  assert.deepEqual(actual.body, expected.body, `${label}: body`);
}

const fixture = loadBoardFixture(BOARD_DIR);

describe("shared board fixture (BR8.1)", () => {
  it("loads without errors", () => {
    assert.equal(fixture.ok, true, fixture.ok ? "" : fixture.errors.join("\n"));
  });
  if (!fixture.ok) return;

  const cases = new Map(fixture.cases.map((c) => [c.caseId, c]));

  describe("cases", () => {
    const serverCases = fixture.cases.filter(
      (c): c is BoardCase & { rows: { services: SyntheticService[] } } =>
        c.scope.includes("server") && "services" in c.rows,
    );
    it("has server cases", () => assert.ok(serverCases.length > 0));
    for (const c of serverCases) {
      it(c.caseId, async () => {
        const expected = c.expected.server ?? [];
        const world: World = {
          services: c.rows.services,
          now: c.now,
          cutover: c.cutover,
          stations: c.stations,
          simulate: c.simulate,
          requests: c.requests,
        };
        const actual = await run(world, c.requests.map(pathFor));
        assert.equal(actual.length, expected.length);
        actual.forEach((answer, i) => {
          const want = expected[i];
          assert.ok(want, `${c.caseId}: request ${i} has an expected answer`);
          assertAnswer(answer, want, `${c.caseId}[${i}]`);
        });
      });
    }
  });

  describe("golden responses", () => {
    const worldOf = (g: GoldenResponse): World => {
      const request: BoardRequestSpec =
        g.request.path === "/board"
          ? { kind: "board", crs: g.request.query.crs ?? "" }
          : { kind: "service", guid: g.request.query.guid ?? "" };
      if (typeof g.case === "string") {
        const base = cases.get(g.case);
        assert.ok(base, `golden ${g.name} names a case that exists`);
        const services = "services" in base.rows ? base.rows.services : [];
        return {
          services,
          now: base.now,
          cutover: base.cutover,
          stations: base.stations,
          simulate: g.simulate,
          requests: [request],
        };
      }
      return {
        services: g.case.rows?.services ?? [],
        now: g.case.now,
        cutover: g.case.cutover,
        simulate: g.simulate,
        requests: [request],
      };
    };
    for (const g of fixture.golden) {
      it(g.name, async () => {
        const query = new URLSearchParams(g.request.query).toString();
        const [actual] = await run(worldOf(g), [`${g.request.path}?${query}`]);
        assert.ok(actual);
        assertAnswer(actual, { status: g.status, body: g.body }, g.name);
      });
    }
  });

  describe("reasons.json", () => {
    for (const reason of fixture.reasons) {
      it(`${reason} is produced by the route when the timetable is unreadable that way`, async () => {
        const world: World = {
          services: [],
          now: { date: "261214", time: "0700" },
          cutover: "0400",
          simulate: { unavailable: reason },
          stations: { geo: ["SOL"], timetable: [] },
          requests: [],
        };
        const [board, service] = await run(world, ["/board?crs=SOL&mode=departures", "/service?guid=g"]);
        assert.deepEqual(board?.body, { reason });
        assert.equal(board?.status, 503);
        assert.deepEqual(service?.body, { reason });
        assert.equal(service?.status, 503);
      });
    }
  });
});
