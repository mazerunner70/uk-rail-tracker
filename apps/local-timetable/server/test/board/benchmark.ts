/**
 * Board benchmark (NFR1.1 to NFR1.3, NFR8.5). Test-only: not part of `pnpm test`.
 * Run with `pnpm --dir apps/local-timetable/server bench:board`.
 *
 * It builds a synthetic timetable of the reference size (14,523 schedules, 213 stations, about 20
 * stops each, one station with 613 calls on the service day), then times real HTTP requests to the
 * board and counts the statements each request prepares.
 */
import { rm, stat } from "node:fs/promises";
import { basename, dirname } from "node:path";
import { performance } from "node:perf_hooks";
import { tmpdir } from "node:os";
import type BetterSqlite3 from "better-sqlite3";
import { openReadOnly } from "./helpers.js";
import { fixedClock, startServer } from "./serverHelper.js";
import { createSyntheticTimetable, type SyntheticService } from "./synthetic.js";

const SCHEDULES = 14_523;
const STATIONS = 213;
const STOPS_PER_SCHEDULE = 20;
const BUSIEST_CALLS = 613;
const TYPICAL_CALLS = 120;
const WARM_UP = 5;
const TIMED = 30;
const DAY = "261214";
const OTHER_DAYS = ["261213", "261215"];

const BUSIEST = "BUS";
const TYPICAL = "TYP";

/** A small fixed generator, so every run builds the same timetable. */
function lcg(seed: number): () => number {
  let state = seed;
  return () => {
    state = (state * 1_664_525 + 1_013_904_223) % 4_294_967_296;
    return state / 4_294_967_296;
  };
}

function stationCode(index: number): string {
  const letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  return `${letters[index % 26]}${letters[Math.floor(index / 26) % 26]}${letters[(index * 7) % 26]}`.replace(
    /^(BUS|TYP)$/,
    "QQQ",
  );
}

function clock(minutes: number): string {
  return `${String(Math.floor(minutes / 60)).padStart(2, "0")}${String(minutes % 60).padStart(2, "0")}`;
}

function buildServices(): SyntheticService[] {
  const random = lcg(20_261_214);
  const codes: string[] = [];
  for (let index = 0; codes.length < STATIONS - 2; index += 1) {
    const code = stationCode(index);
    if (!codes.includes(code) && code !== BUSIEST && code !== TYPICAL) codes.push(code);
  }
  const services: SyntheticService[] = [];
  for (let index = 0; index < SCHEDULES; index += 1) {
    const isTypical = index >= 1_000 && index < 1_000 + TYPICAL_CALLS;
    const onDay = index < BUSIEST_CALLS || isTypical || index % 3 === 0;
    const runDates = onDay ? [DAY] : [OTHER_DAYS[index % 2] as string];
    const picked = new Set<string>();
    while (picked.size < STOPS_PER_SCHEDULE - 2) {
      picked.add(codes[Math.floor(random() * codes.length)] as string);
    }
    const crsList = [...picked];
    if (index < BUSIEST_CALLS) crsList[Math.floor(STOPS_PER_SCHEDULE / 2)] = BUSIEST;
    if (isTypical) crsList[3] = TYPICAL;
    const start = 5 * 60 + Math.floor(random() * 14 * 60);
    services.push({
      serviceGuid: `bench-${index}`,
      trainUid: `B${String(index).padStart(5, "0")}`,
      runDates,
      cancelledOn: [],
      deactivated: [],
      eventTags: [],
      stops: crsList.map((crs, position) => {
        const arr = start + position * 4;
        return {
          crs,
          kind: "call" as const,
          publicArr: position === 0 ? null : clock(arr),
          publicDep: position === crsList.length - 1 ? null : clock(arr + 1),
          platform: null,
        };
      }),
    });
  }
  return services;
}

function percentile(sorted: number[], fraction: number): number {
  const index = Math.min(sorted.length - 1, Math.ceil(sorted.length * fraction) - 1);
  return sorted[Math.max(0, index)] as number;
}

type Row = { statement: string; station: string; median: number; p95: number; statements: number };

async function main(): Promise<void> {
  const timetable = await createSyntheticTimetable(buildServices());
  let prepared = 0;
  const server = await startServer({
    sqlitePath: timetable.sqlitePath,
    clock: fixedClock(DAY, "0700"),
    geoCodes: new Set([BUSIEST, TYPICAL]),
    openDatabase: (path) => {
      const db: BetterSqlite3.Database = openReadOnly(path);
      return new Proxy(db, {
        get(target, prop) {
          if (prop === "prepare") {
            return (sql: string) => {
              prepared += 1;
              return target.prepare(sql);
            };
          }
          const value = (target as unknown as Record<string | symbol, unknown>)[prop];
          return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
        },
      });
    },
  });
  const cases: Array<{ statement: string; station: string; path: string }> = [
    { statement: "departures, no limit", station: BUSIEST, path: `/board?crs=${BUSIEST}&mode=departures` },
    { statement: "departures, limit=10", station: BUSIEST, path: `/board?crs=${BUSIEST}&mode=departures&limit=10` },
    { statement: "departures, no limit", station: TYPICAL, path: `/board?crs=${TYPICAL}&mode=departures` },
    { statement: "legacy (crs only)", station: BUSIEST, path: `/board?crs=${BUSIEST}` },
  ];
  const rows: Row[] = [];
  try {
    for (const item of cases) {
      for (let i = 0; i < WARM_UP; i += 1) {
        const warm = await server.get(item.path);
        if (warm.status !== 200) throw new Error(`${item.path} gave ${warm.status}`);
      }
      const times: number[] = [];
      let statements = 0;
      for (let i = 0; i < TIMED; i += 1) {
        const before = prepared;
        const started = performance.now();
        const reply = await server.get(item.path);
        times.push(performance.now() - started);
        if (reply.status !== 200) throw new Error(`${item.path} gave ${reply.status}`);
        statements = prepared - before;
      }
      times.sort((a, b) => a - b);
      rows.push({
        statement: item.statement,
        station: item.station,
        median: percentile(times, 0.5),
        p95: percentile(times, 0.95),
        statements,
      });
    }
  } finally {
    await server.close();
  }
  const size = (await stat(timetable.sqlitePath)).size;
  const date = new Date().toISOString().slice(0, 10);
  const mb = `${(size / 1_048_576).toFixed(1)} MB`;
  console.log(
    `Synthetic timetable: ${SCHEDULES} schedules, ${STATIONS} stations, ${STOPS_PER_SCHEDULE} stops each; ${BUSIEST} has ${BUSIEST_CALLS} calls and ${TYPICAL} has ${TYPICAL_CALLS} calls on the service day. ${WARM_UP} warm-up and ${TIMED} timed requests per row; times in ms over real HTTP.`,
  );
  console.log("");
  console.log("| Statement | Station | Median (ms) | p95 (ms) | Statements run | Date | Database size |");
  console.log("|---|---|---|---|---|---|---|");
  for (const row of rows) {
    console.log(
      `| ${row.statement} | ${row.station} | ${row.median.toFixed(1)} | ${row.p95.toFixed(1)} | ${row.statements} | ${date} | ${mb} |`,
    );
  }
  const [busy, , typical] = rows;
  const verdicts: string[] = [];
  if (busy) {
    verdicts.push(
      `NFR1.1 (${BUSIEST}, no limit: median <= 60 ms, p95 <= 150 ms): ${busy.median <= 60 && busy.p95 <= 150 ? "MET" : "MISSED"}`,
    );
  }
  if (typical) {
    verdicts.push(`NFR1.2 (${TYPICAL}: p95 <= 30 ms): ${typical.p95 <= 30 ? "MET" : "MISSED"}`);
  }
  const counts = new Set(rows.slice(0, 3).map((row) => row.statements));
  verdicts.push(`NFR1.3 (statement count constant across stations): ${counts.size === 1 ? "MET" : "MISSED"}`);
  console.log("");
  for (const verdict of verdicts) console.log(verdict);
  if (dirname(timetable.dir) === tmpdir() && basename(timetable.dir).startsWith("board-")) {
    await rm(timetable.dir, { recursive: true, force: true });
  }
  if (verdicts.some((verdict) => verdict.endsWith("MISSED"))) process.exitCode = 1;
}

await main();
