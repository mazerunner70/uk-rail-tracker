/**
 * NFR1.7 / NFR1.8: time the pre-U2 server and the current server on one synthetic file.
 */
import { createServer } from "node:http";
import { performance } from "node:perf_hooks";
import { createSyntheticTimetable } from "../../../../../../../apps/local-timetable/server/test/board/synthetic.ts";
import { startServer, fixedClock } from "../../../../../../../apps/local-timetable/server/test/board/serverHelper.ts";
import { createTimetableHttpServer as createOldServer } from "../../../../../../../.bt-u2-baseline/apps/local-timetable/server/src/httpServer.ts";

const DAY = "261214";

function clock(minutes) {
  return `${String(Math.floor(minutes / 60)).padStart(2, "0")}${String(minutes % 60).padStart(2, "0")}`;
}

function services() {
  const out = [];
  for (let i = 0; i < 613; i += 1) {
    const start = 6 * 60 + (i % 600);
    out.push({
      serviceGuid: `bus-${i}`,
      trainUid: `B${String(i).padStart(5, "0")}`,
      runDates: [DAY],
      cancelledOn: [],
      deactivated: [],
      eventTags: [{ runDate: DAY, tag: "delayed" }],
      stops: [
        { crs: "AAA", kind: "call", publicArr: null, publicDep: clock(start), platform: null },
        { crs: "BUS", kind: "call", publicArr: clock(start + 10), publicDep: clock(start + 11), platform: "1" },
        { crs: "BBB", kind: "call", publicArr: clock(start + 20), publicDep: null, platform: null },
      ],
    });
  }
  for (let i = 0; i < 2000; i += 1) {
    const start = 6 * 60 + (i % 600);
    out.push({
      serviceGuid: `oth-${i}`,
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
  return out;
}

function percentile(sorted, fraction) {
  const index = Math.min(sorted.length - 1, Math.ceil(sorted.length * fraction) - 1);
  return sorted[Math.max(0, index)];
}

async function timeGet(get, path) {
  for (let i = 0; i < 5; i += 1) {
    const reply = await get(path);
    if (reply.status !== 200) throw new Error(`${path} gave ${reply.status} ${reply.text ?? ""}`);
  }
  const times = [];
  for (let i = 0; i < 30; i += 1) {
    const started = performance.now();
    const reply = await get(path);
    times.push(performance.now() - started);
    if (reply.status !== 200) throw new Error(`${path} gave ${reply.status}`);
  }
  times.sort((a, b) => a - b);
  return { median: percentile(times, 0.5), p95: percentile(times, 0.95) };
}

async function startOld(sqlitePath) {
  const clock = {
    calendarYyymmdd: () => DAY,
    nowHhmm: () => "0700",
  };
  const server = createOldServer({ sqlitePath, clock });
  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const port = server.address().port;
  const get = async (path) => {
    const response = await fetch(`http://127.0.0.1:${port}${path}`);
    const text = await response.text();
    return { status: response.status, text };
  };
  return {
    get,
    close: () => new Promise((resolve) => server.close(() => resolve())),
  };
}

const timetable = await createSyntheticTimetable(services());
const oldServer = await startOld(timetable.sqlitePath);
const newServer = await startServer({
  sqlitePath: timetable.sqlitePath,
  clock: fixedClock(DAY, "0700"),
  geoCodes: new Set(["BUS"]),
});
try {
  const oldBoard = await timeGet(oldServer.get, "/board?crs=BUS");
  const newBoard = await timeGet(newServer.get, "/board?crs=BUS");
  const oldService = await timeGet(oldServer.get, "/service?guid=bus-0");
  const newService = await timeGet(newServer.get, "/service?guid=bus-0");
  const nfr17 = newBoard.median <= oldBoard.median && newBoard.p95 <= oldBoard.p95;
  const nfr18 = newService.median <= oldService.median && newService.p95 <= oldService.p95;
  console.log(`NFR1.7 old legacy median=${oldBoard.median.toFixed(2)} p95=${oldBoard.p95.toFixed(2)}`);
  console.log(`NFR1.7 new legacy median=${newBoard.median.toFixed(2)} p95=${newBoard.p95.toFixed(2)}`);
  console.log(`NFR1.7 ${nfr17 ? "MET" : "MISSED"}`);
  console.log(`NFR1.8 old /service median=${oldService.median.toFixed(2)} p95=${oldService.p95.toFixed(2)}`);
  console.log(`NFR1.8 new /service median=${newService.median.toFixed(2)} p95=${newService.p95.toFixed(2)}`);
  console.log(`NFR1.8 ${nfr18 ? "MET" : "MISSED"}`);
} finally {
  await oldServer.close();
  await newServer.close();
}
