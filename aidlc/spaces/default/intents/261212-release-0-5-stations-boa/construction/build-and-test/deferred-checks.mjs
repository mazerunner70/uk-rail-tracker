/**
 * One-off Build and Test checks left by U2: NFR10.1 body ratio, NFR10.4 doubling,
 * NFR1.8 /service timing on the current code. Not a product file.
 */
import { performance } from "node:perf_hooks";
import { createSyntheticTimetable } from "../../../../../../../apps/local-timetable/server/test/board/synthetic.ts";
import { startServer, fixedClock } from "../../../../../../../apps/local-timetable/server/test/board/serverHelper.ts";

const DAY = "261214";

function clock(minutes) {
  return `${String(Math.floor(minutes / 60)).padStart(2, "0")}${String(minutes % 60).padStart(2, "0")}`;
}

function servicesForStation(callCount, extraSchedules) {
  const services = [];
  for (let i = 0; i < callCount; i += 1) {
    const start = 6 * 60 + (i % 600);
    services.push({
      serviceGuid: `call-${i}`,
      trainUid: `C${String(i).padStart(5, "0")}`,
      runDates: [DAY],
      cancelledOn: [],
      deactivated: [],
      eventTags: [{ runDate: DAY, tag: "delayed" }],
      stops: [
        { crs: "AAA", kind: "call", publicArr: null, publicDep: clock(start), platform: null },
        { crs: "SOL", kind: "call", publicArr: clock(start + 10), publicDep: clock(start + 11), platform: "1" },
        { crs: "BBB", kind: "call", publicArr: clock(start + 20), publicDep: null, platform: null },
      ],
    });
  }
  for (let i = 0; i < extraSchedules; i += 1) {
    const start = 6 * 60 + (i % 600);
    services.push({
      serviceGuid: `other-${i}`,
      trainUid: `O${String(i).padStart(5, "0")}`,
      runDates: [DAY],
      cancelledOn: [],
      deactivated: [],
      eventTags: [{ runDate: DAY, tag: "arrived" }],
      stops: [
        { crs: "AAA", kind: "call", publicArr: null, publicDep: clock(start), platform: null },
        { crs: "BBB", kind: "call", publicArr: clock(start + 20), publicDep: null, platform: null },
      ],
    });
  }
  return services;
}

function percentile(sorted, fraction) {
  const index = Math.min(sorted.length - 1, Math.ceil(sorted.length * fraction) - 1);
  return sorted[Math.max(0, index)];
}

async function timePath(server, path, warm, timed) {
  for (let i = 0; i < warm; i += 1) {
    const reply = await server.get(path);
    if (reply.status !== 200) throw new Error(`${path} gave ${reply.status} ${reply.text}`);
  }
  const times = [];
  let last;
  for (let i = 0; i < timed; i += 1) {
    const started = performance.now();
    last = await server.get(path);
    times.push(performance.now() - started);
    if (last.status !== 200) throw new Error(`${path} gave ${last.status}`);
  }
  times.sort((a, b) => a - b);
  return { median: percentile(times, 0.5), p95: percentile(times, 0.95), last };
}

async function withServer(services, geo, fn) {
  const timetable = await createSyntheticTimetable(services);
  const server = await startServer({
    sqlitePath: timetable.sqlitePath,
    clock: fixedClock(DAY, "0700"),
    geoCodes: new Set(geo),
  });
  try {
    return await fn(server);
  } finally {
    await server.close();
    await timetable.cleanup?.();
  }
}

const nfr101 = await withServer(servicesForStation(300, 0), ["SOL"], async (server) => {
  const full = await server.get("/board?crs=SOL&mode=departures");
  const limited = await server.get("/board?crs=SOL&mode=departures&limit=10");
  const ratio = limited.text.length / full.text.length;
  return {
    fullBytes: full.text.length,
    limitedBytes: limited.text.length,
    fullRows: full.body.trains.length,
    limitedRows: limited.body.trains.length,
    ratio,
  };
});
console.log(`NFR10.1 fullBytes=${nfr101.fullBytes} limitedBytes=${nfr101.limitedBytes} fullRows=${nfr101.fullRows} limitedRows=${nfr101.limitedRows} ratio=${nfr101.ratio.toFixed(4)}`);
console.log(`NFR10.1 ${nfr101.ratio <= 0.2 ? "MET" : "MISSED"}`);

const baseExtra = 2000;
const doubled = await (async () => {
  const one = await withServer(servicesForStation(120, baseExtra), ["SOL"], async (server) =>
    timePath(server, "/board?crs=SOL&mode=departures", 5, 30),
  );
  const two = await withServer(servicesForStation(120, baseExtra * 2), ["SOL"], async (server) =>
    timePath(server, "/board?crs=SOL&mode=departures", 5, 30),
  );
  return { one, two };
})();
const change = Math.abs(doubled.two.median - doubled.one.median) / doubled.one.median;
console.log(`NFR10.4 base median=${doubled.one.median.toFixed(2)} doubled median=${doubled.two.median.toFixed(2)} change=${(change * 100).toFixed(1)}%`);
console.log(`NFR10.4 ${change <= 0.2 ? "MET" : "MISSED"}`);

const service = await withServer(servicesForStation(40, 200), ["SOL"], async (server) =>
  timePath(server, "/service?guid=call-0", 5, 30),
);
console.log(`NFR1.8 /service median=${service.median.toFixed(2)} p95=${service.p95.toFixed(2)} (current code; no old-code baseline in this helper)`);
