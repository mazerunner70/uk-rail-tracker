import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  buildBoardRows,
  nextCallsOf,
  ROW_CEILING,
  selectBoardCalls,
  selectLegacyCalls,
  type BoardMode,
  type BoardQuery,
} from "../../src/board/boardPipeline.js";
import { windowKeys } from "../../src/board/serviceDay.js";
import type {
  CandidateData,
  CandidateStopRow,
  DayRecordRow,
  LiveStopRow,
  UpdateRow,
} from "../../src/board/statements.js";

type StopSpec = {
  crs: string;
  arr: string | null;
  dep: string | null;
  live?: { forecastArr?: string | null; forecastDep?: string | null; platform?: string | null; runDate: string | null };
  platform?: string | null;
};

type RunSpec = {
  guid: string;
  runDate: string;
  stops: StopSpec[];
  cancelled?: boolean;
  trainUid?: string;
};

const STATION = "SOL";
const DAY = "261214";

function candidates(runs: RunSpec[], station = STATION): CandidateData {
  const dayRecords: DayRecordRow[] = [];
  const stops: CandidateStopRow[] = [];
  const seenGuids = new Set<string>();
  for (const run of runs) {
    const first = run.stops[0];
    const last = run.stops[run.stops.length - 1];
    dayRecords.push({
      trainUid: run.trainUid ?? `U-${run.guid}`,
      runDate: run.runDate,
      cancelled: run.cancelled === true,
      serviceGuid: run.guid,
      originCrs: first?.crs ?? "AAA",
      destCrs: last?.crs ?? "ZZZ",
    });
    if (seenGuids.has(run.guid)) continue;
    seenGuids.add(run.guid);
    run.stops.forEach((stop, seq) => {
      const here = stop.crs === station;
      stops.push({
        serviceGuid: run.guid,
        seq,
        crs: stop.crs,
        publicArr: stop.arr,
        publicDep: stop.dep,
        forecastArr: here ? (stop.live?.forecastArr ?? null) : null,
        forecastDep: here ? (stop.live?.forecastDep ?? null) : null,
        platform: here ? (stop.live?.platform ?? stop.platform ?? null) : null,
        liveRunDate: here ? (stop.live?.runDate ?? null) : null,
      });
    });
  }
  return { dayRecords, stops };
}

function query(overrides: Partial<BoardQuery> = {}): BoardQuery {
  return {
    crs: STATION,
    window: { start: 0, end: null },
    serviceDate: DAY,
    cutover: "0400",
    hasRunDateColumns: true,
    ...overrides,
  };
}

function simple(guid: string, dep: string, extra: Partial<RunSpec> = {}, station: StopSpec = { crs: STATION, arr: dep, dep }): RunSpec {
  return {
    guid,
    runDate: DAY,
    stops: [
      { crs: "BHM", arr: null, dep: "0600" },
      station,
      { crs: "WVH", arr: "2300", dep: null },
    ],
    ...extra,
  };
}

function keys(data: CandidateData, q: BoardQuery): string[] {
  return selectBoardCalls(data, q).rows.map((row) => `${row.serviceGuid}:${row.callIndex}`);
}

describe("calls of the service day (BR3.6, BR4.5)", () => {
  it("keeps a crossing train's 00:20 call on its own run date and a next-date 00:30 call", () => {
    const data = candidates([
      {
        guid: "g-c1",
        runDate: "261214",
        stops: [{ crs: "BHM", arr: null, dep: "2350" }, { crs: STATION, arr: "0020", dep: "0020" }, { crs: "WVH", arr: "0045", dep: null }],
      },
      {
        guid: "g-c2",
        runDate: "261215",
        stops: [{ crs: "BHM", arr: null, dep: "0010" }, { crs: STATION, arr: "0030", dep: "0030" }, { crs: "WVH", arr: "0050", dep: null }],
      },
      {
        guid: "g-c3",
        runDate: "261215",
        stops: [{ crs: "BHM", arr: null, dep: "2300" }, { crs: STATION, arr: "2345", dep: "2345" }, { crs: "WVH", arr: "2359", dep: null }],
      },
    ]);
    const selection = selectBoardCalls(data, query({ mode: "departures" }));
    assert.deepEqual(selection.rows.map((r) => [r.serviceGuid, r.runDate]), [
      ["g-c1", "261214"],
      ["g-c2", "261215"],
    ]);
  });

  it("reads the run of the evening before for a call after the cutover (D-U2-2)", () => {
    const data = candidates([
      {
        guid: "g-night",
        runDate: "261213",
        stops: [{ crs: "BHM", arr: null, dep: "2300" }, { crs: STATION, arr: "0430", dep: "0431" }, { crs: "WVH", arr: "0500", dep: null }],
      },
    ]);
    // 0430 on 261214 is after 0400 on the service date, so the run of 261213 belongs to 261214.
    assert.deepEqual(keys(data, query()), ["g-night:0"]);
  });

  it("does not let a pass change the call index or appear as a row (BR1.7)", () => {
    const data = candidates([
      { guid: "g-pass", runDate: DAY, stops: [{ crs: "BHM", arr: null, dep: "0700" }, { crs: STATION, arr: "0000", dep: "0000" }, { crs: "WVH", arr: "0800", dep: null }] },
      simple("g-stop", "0710"),
    ]);
    assert.deepEqual(keys(data, query()), ["g-stop:0"]);
  });

  it("numbers a loop's two calls 0 and 1 before any filter", () => {
    const data = candidates([
      {
        guid: "g-loop",
        runDate: DAY,
        stops: [
          { crs: "BHM", arr: null, dep: "0700" },
          { crs: STATION, arr: "0710", dep: "0711" },
          { crs: "XXX", arr: "0720", dep: "0721" },
          { crs: STATION, arr: "0730", dep: "0731" },
          { crs: "WVH", arr: "0800", dep: null },
        ],
      },
    ]);
    assert.deepEqual(keys(data, query()), ["g-loop:0", "g-loop:1"]);
    const filtered = selectBoardCalls(data, query({ toCrs: "XXX" }));
    assert.deepEqual(filtered.rows.map((r) => r.callIndex), [0], "the second visit has no XXX after it");
    const toLast = selectBoardCalls(data, query({ toCrs: "WVH" }));
    assert.deepEqual(toLast.rows.map((r) => r.callIndex), [0, 1]);
  });
});

describe("strict modes (BR4.6)", () => {
  const data = candidates([
    { guid: "g-origin", runDate: DAY, stops: [{ crs: STATION, arr: null, dep: "0700" }, { crs: "WVH", arr: "0800", dep: null }] },
    { guid: "g-dest", runDate: DAY, stops: [{ crs: "BHM", arr: null, dep: "0600" }, { crs: STATION, arr: "0710", dep: null }] },
    simple("g-mid", "0720"),
  ]);
  const idsFor = (mode: BoardMode | undefined) => keys(data, query({ mode }));

  it("departures drops a terminating call", () => {
    assert.deepEqual(idsFor("departures"), ["g-origin:0", "g-mid:0"]);
  });
  it("arrivals drops an origin", () => {
    assert.deepEqual(idsFor("arrivals"), ["g-dest:0", "g-mid:0"]);
  });
  it("no mode keeps every public call", () => {
    assert.deepEqual(idsFor(undefined), ["g-origin:0", "g-dest:0", "g-mid:0"]);
  });
});

describe("keys, order and tie-break (BR4.2, BR4.3, BR4.9)", () => {
  it("orders by effective key, then scheduled key, destination, platform, identity, call index", () => {
    const sameTime = (guid: string, dest: string, platform: string | null): RunSpec => ({
      guid,
      runDate: DAY,
      stops: [{ crs: STATION, arr: null, dep: "0800", platform }, { crs: dest, arr: "0900", dep: null }],
    });
    const data = candidates([
      sameTime("g-3", "WVH", null),
      sameTime("g-2", "WVH", "2"),
      sameTime("g-1", "WVH", "1"),
      sameTime("g-0", "BHM", "9"),
      {
        guid: "g-late",
        runDate: DAY,
        stops: [{ crs: STATION, arr: null, dep: "0755", live: { forecastDep: "0800", runDate: DAY } }, { crs: "WVH", arr: "0900", dep: null }],
      },
    ]);
    // g-late is 0755 expected 0800: the same effective key as the others, but an earlier scheduled key.
    assert.deepEqual(keys(data, query({ mode: "departures" })), [
      "g-late:0",
      "g-0:0",
      "g-1:0",
      "g-2:0",
      "g-3:0",
    ]);
  });

  it("uses the scheduled key for an early train and never a negative delay (D14)", () => {
    const data = candidates([
      { guid: "g-early", runDate: DAY, stops: [{ crs: STATION, arr: null, dep: "0800", live: { forecastDep: "0750", runDate: DAY } }, { crs: "WVH", arr: "0900", dep: null }] },
    ]);
    const [row] = selectBoardCalls(data, query()).rows;
    assert.equal(row?.delay, 0);
    assert.equal(row?.effectiveKey, 240);
  });

  it("ignores a forecast recorded for another run date", () => {
    const data = candidates([
      { guid: "g-other", runDate: DAY, stops: [{ crs: STATION, arr: null, dep: "0800", live: { forecastDep: "0830", runDate: "261215" } }, { crs: "WVH", arr: "0900", dep: null }] },
    ]);
    assert.equal(selectBoardCalls(data, query()).rows[0]?.delay, 0);
  });

  it("gives a cancelled call a delay of 0", () => {
    const data = candidates([
      { ...simple("g-x", "0800", { cancelled: true }, { crs: STATION, arr: null, dep: "0800", live: { forecastDep: "0830", runDate: DAY } }) },
    ]);
    assert.equal(selectBoardCalls(data, query()).rows[0]?.delay, 0);
  });
});

describe("window, paging counts and the ceiling (BR4.8, BR4.10, BR4.11)", () => {
  const data = candidates([
    simple("g-a", "0700"),
    simple("g-b", "0800"),
    simple("g-c", "0900"),
    simple("g-d", "1000"),
  ]);

  it("returns the whole day with no window and counts nothing earlier", () => {
    const selection = selectBoardCalls(data, query());
    assert.equal(selection.rows.length, 4);
    assert.equal(selection.earlierCount, 0);
    assert.equal(selection.hasMoreBefore, false);
    assert.equal(selection.hasMoreAfter, false);
    assert.equal(selection.ceilingCut, false);
    assert.equal(selection.appliedLimit, ROW_CEILING);
  });

  it("counts earlier calls and keeps after inclusive and before exclusive", () => {
    const selection = selectBoardCalls(data, query({ window: windowKeys("0800", "0900", "0400") }));
    assert.deepEqual(selection.rows.map((r) => r.serviceGuid), ["g-b"]);
    assert.equal(selection.earlierCount, 1);
    assert.equal(selection.hasMoreBefore, true);
    assert.equal(selection.hasMoreAfter, true, "g-c and g-d lie after the last row");
  });

  it("applies the limit after the window and reports more after the last row", () => {
    const selection = selectBoardCalls(data, query({ limit: 2, window: windowKeys("0800", undefined, "0400") }));
    assert.deepEqual(selection.rows.map((r) => r.serviceGuid), ["g-b", "g-c"]);
    assert.equal(selection.appliedLimit, 2);
    assert.equal(selection.ceilingCut, false);
    assert.equal(selection.hasMoreAfter, true);
  });

  it("reports an empty window with calls at or after its start", () => {
    const selection = selectBoardCalls(data, query({ window: windowKeys("0800", "0800", "0400") }));
    assert.equal(selection.rows.length, 0);
    assert.equal(selection.hasMoreAfter, true);
    assert.equal(selection.earlierCount, 1);
  });

  it("reports an empty answer after the last call with nothing more", () => {
    const selection = selectBoardCalls(data, query({ window: windowKeys("2000", undefined, "0400") }));
    assert.equal(selection.rows.length, 0);
    assert.equal(selection.hasMoreAfter, false);
    assert.equal(selection.earlierCount, 4);
  });

  it("drops a delayed call whose effective key reaches before, and shows it in the next window", () => {
    const delayed = candidates([
      { guid: "g-slow", runDate: DAY, stops: [{ crs: STATION, arr: null, dep: "0755", live: { forecastDep: "0805", runDate: DAY } }, { crs: "WVH", arr: "0900", dep: null }] },
    ]);
    const first = selectBoardCalls(delayed, query({ window: windowKeys("0700", "0800", "0400") }));
    const second = selectBoardCalls(delayed, query({ window: windowKeys("0800", "0900", "0400") }));
    assert.equal(first.rows.length, 0);
    assert.deepEqual(second.rows.map((r) => r.serviceGuid), ["g-slow"]);
  });

  it("clamps a limit above the ceiling and sets ceilingCut when rows are lost to it", () => {
    const many = candidates(
      Array.from({ length: 205 }, (_, i) => simple(`g-${String(i).padStart(3, "0")}`, `0${7 + Math.floor(i / 60)}${String(i % 60).padStart(2, "0")}`)),
    );
    const noLimit = selectBoardCalls(many, query());
    assert.equal(noLimit.rows.length, 200);
    assert.equal(noLimit.ceilingCut, true);
    assert.equal(noLimit.hasMoreAfter, true);
    const big = selectBoardCalls(many, query({ limit: 500 }));
    assert.equal(big.appliedLimit, 200);
    assert.equal(big.ceilingCut, true);
    const exact = selectBoardCalls(many, query({ limit: 200 }));
    assert.equal(exact.ceilingCut, false, "a limit of 200 is the only reason rows are missing");
    assert.equal(exact.hasMoreAfter, true);
  });

  it("returns a superset for a larger limit", () => {
    const small = keys(data, query({ limit: 2 }));
    const large = keys(data, query({ limit: 3 }));
    assert.deepEqual(large.slice(0, small.length), small);
  });

  it("gives an empty answer for a known station with no calls", () => {
    const selection = selectBoardCalls(data, query({ crs: "NOP" }));
    assert.deepEqual(selection.rows, []);
    assert.equal(selection.hasMoreAfter, false);
    assert.equal(selection.earlierCount, 0);
  });

  it("refuses a duplicate row identity (BR3.7)", () => {
    const twin = simple("g-twin", "0800");
    const dup = candidates([twin, { ...twin, trainUid: "U-other" }]);
    assert.throws(() => selectBoardCalls(dup, query()), /duplicate board row identity/);
  });
});

describe("calling hint (BR4.12)", () => {
  const run = candidates([
    {
      guid: "g-h",
      runDate: DAY,
      stops: [
        { crs: "AAA", arr: null, dep: "0700" },
        { crs: "BBB", arr: "0710", dep: "0711" },
        { crs: STATION, arr: "0720", dep: "0721" },
        { crs: "CCC", arr: "0730", dep: "0731" },
        { crs: "DDD", arr: "0740", dep: "0741" },
        { crs: "EEE", arr: "0750", dep: "0751" },
        { crs: "FFF", arr: "0800", dep: null },
      ],
    },
  ]);
  const [call] = selectBoardCalls(run, query()).rows;

  it("holds the next three after the call", () => {
    assert.deepEqual(nextCallsOf(call!.runStops, call!.position, undefined), [
      { crs: "CCC", time: "0730" },
      { crs: "DDD", time: "0740" },
      { crs: "EEE", time: "0750" },
    ]);
  });
  it("holds the last two before the call in Arrivals, in calling order", () => {
    assert.deepEqual(nextCallsOf(call!.runStops, call!.position, "arrivals"), [
      { crs: "AAA", time: "0700" },
      { crs: "BBB", time: "0710" },
    ]);
  });
  it("is empty at the end of the run", () => {
    assert.deepEqual(nextCallsOf(call!.runStops, call!.runStops.length - 1, undefined), []);
  });
});

describe("rows (BR4.14, BR4.15, BR5.4 to BR5.6)", () => {
  function liveRow(guid: string, seq: number, crs: string, arr: string | null, dep: string | null, extra: Partial<LiveStopRow> = {}): LiveStopRow {
    return {
      serviceGuid: guid,
      seq,
      crs,
      publicArr: arr,
      publicDep: dep,
      forecastArr: null,
      forecastDep: null,
      platform: null,
      platformSuppressed: false,
      trainLength: null,
      liveRunDate: null,
      ...extra,
    };
  }
  const update = (guid: string, id: number, updateType: string, updateRunDate: string | null, tags: string[] = []): UpdateRow => ({
    serviceGuid: guid,
    id,
    updateType,
    updateRunDate,
    eventTags: JSON.stringify(tags),
    appliedAt: "2026-12-14T00:00:00.000Z",
  });

  it("builds a delayed row from date-checked values, with the service-wide delay and the tags of its date", () => {
    const run = simple("g-1", "0800", {}, { crs: STATION, arr: "0800", dep: "0801", live: { forecastArr: "0805", forecastDep: "0806", platform: "2", runDate: DAY } });
    const selection = selectBoardCalls(candidates([run]), query({ mode: "departures" }));
    const rows = buildBoardRows(
      selection.rows,
      {
        nowHhmm: "0500",
        hasRunDateColumns: true,
        liveStops: [
          liveRow("g-1", 0, "BHM", null, "0600"),
          liveRow("g-1", 1, STATION, "0800", "0801", { forecastArr: "0805", forecastDep: "0806", platform: "2", platformSuppressed: false, trainLength: 4, liveRunDate: DAY }),
          liveRow("g-1", 2, "WVH", "2300", null),
        ],
        updates: [update("g-1", 1, "TS", DAY, ["late-departure"]), update("g-1", 2, "TS", "261215", ["other-day"])],
      },
      "serviceDay",
      "departures",
    );
    const row = rows[0];
    assert.equal(row?.statusLabel, "delayed");
    assert.equal(row?.problem, true);
    assert.equal(row?.delayMinutes, 5);
    assert.equal(row?.boardTime, "0806");
    assert.deepEqual(row?.board, {
      publicArr: "0800",
      publicDep: "0801",
      forecastArr: "0805",
      forecastDep: "0806",
      arr: "0805",
      dep: "0806",
      platform: "2",
      platformSuppressed: false,
      trainLength: 4,
    });
    assert.deepEqual(row?.eventTags, ["late-departure"]);
    assert.equal(row?.callIndex, 0);
    assert.deepEqual(row?.nextCalls, [{ crs: "WVH", time: "2300" }]);
    assert.equal(row?.nextCrs, "BHM");
    assert.equal(row?.reachedCrs, null);
  });

  it("shows scheduled values and 'on time' when live values are for another date", () => {
    const selection = selectBoardCalls(candidates([simple("g-1", "0800")]), query());
    const [row] = buildBoardRows(
      selection.rows,
      {
        nowHhmm: "0700",
        hasRunDateColumns: true,
        liveStops: [
          liveRow("g-1", 0, "BHM", null, "0600"),
          liveRow("g-1", 1, STATION, "0800", "0800", { forecastDep: "0830", platform: "9", trainLength: 3, liveRunDate: "261215" }),
          liveRow("g-1", 2, "WVH", "2300", null),
        ],
        updates: [update("g-1", 1, "deactivated", "261215")],
      },
      "serviceDay",
    );
    assert.equal(row?.statusLabel, "on time");
    assert.equal(row?.problem, false);
    assert.equal(row?.delayMinutes, null);
    assert.equal(row?.board.forecastDep, null);
    assert.equal(row?.board.platform, null);
    assert.equal(row?.board.trainLength, null);
  });

  it("deactivates only the run date recorded", () => {
    const selection = selectBoardCalls(candidates([simple("g-1", "0800")]), query());
    const inputs = {
      nowHhmm: "0700",
      hasRunDateColumns: true,
      liveStops: [liveRow("g-1", 0, "BHM", null, "0600"), liveRow("g-1", 1, STATION, "0800", "0800"), liveRow("g-1", 2, "WVH", "2300", null)],
    };
    const on = buildBoardRows(selection.rows, { ...inputs, updates: [update("g-1", 1, "deactivated", DAY)] }, "serviceDay")[0];
    const off = buildBoardRows(selection.rows, { ...inputs, updates: [update("g-1", 1, "deactivated", "261215")] }, "serviceDay")[0];
    assert.equal(on?.statusLabel, "deactivated");
    assert.equal(on?.problem, true);
    assert.equal(off?.statusLabel, "on time");
  });

  it("builds a cancelled row with a null service identity and no position", () => {
    const selection = selectBoardCalls(candidates([simple("g-1", "0800", { cancelled: true })]), query());
    const [row] = buildBoardRows(
      selection.rows,
      {
        nowHhmm: "0900",
        hasRunDateColumns: true,
        liveStops: [liveRow("g-1", 0, "BHM", null, "0600"), liveRow("g-1", 1, STATION, "0800", "0800", { platform: "1" }), liveRow("g-1", 2, "WVH", "2300", null)],
        updates: [],
      },
      "serviceDay",
    );
    assert.equal(row?.serviceGuid, null);
    assert.equal(row?.trainUid, "U-g-1");
    assert.equal(row?.statusLabel, "cancelled");
    assert.equal(row?.problem, true);
    assert.equal(row?.delayMinutes, null);
    assert.equal(row?.reachedCrs, null);
    assert.equal(row?.nextCrs, null);
    assert.equal(row?.cancellationLabel, "cancelled");
    assert.equal(row?.board.platform, "1");
  });

  it("leaves a pass stored as raw 0000/0000 out of the reached and next stations (BR1.5)", () => {
    const run: RunSpec = {
      guid: "g-p",
      runDate: DAY,
      stops: [{ crs: "BHM", arr: null, dep: "0600" }, { crs: STATION, arr: "0800", dep: "0801" }, { crs: "WVH", arr: "0900", dep: null }],
    };
    const selection = selectBoardCalls(candidates([run]), query());
    const [row] = buildBoardRows(
      selection.rows,
      {
        nowHhmm: "0610",
        hasRunDateColumns: true,
        liveStops: [
          liveRow("g-p", 0, "BHM", null, "0600"),
          liveRow("g-p", 1, STATION, "0800", "0801"),
          liveRow("g-p", 2, "WVH", "0900", null),
        ].flatMap((stop, i) => (i === 1 ? [liveRow("g-p", 5, "PAS", "0000", "0000"), stop] : [stop])),
        updates: [],
      },
      "serviceDay",
    );
    assert.equal(row?.reachedCrs, "BHM");
    assert.equal(row?.nextCrs, STATION, "the pass is not the next station");
  });

  it("builds a legacy row without the paging fields", () => {
    const calls = selectLegacyCalls(candidates([simple("g-1", "0800")]), {
      crs: STATION,
      calendarDate: DAY,
      cutover: "0400",
      hasRunDateColumns: true,
    });
    const [row] = buildBoardRows(
      calls,
      {
        nowHhmm: "0700",
        hasRunDateColumns: true,
        liveStops: [liveRow("g-1", 0, "BHM", null, "0600"), liveRow("g-1", 1, STATION, "0800", "0800"), liveRow("g-1", 2, "WVH", "2300", null)],
        updates: [],
      },
      "legacy",
    );
    assert.equal(row?.runDate, DAY);
    assert.equal("callIndex" in (row ?? {}), false);
    assert.equal("nextCalls" in (row ?? {}), false);
  });
});

describe("legacy selection (BR6.1, BR6.2)", () => {
  const legacy = (data: CandidateData, toCrs?: string) =>
    selectLegacyCalls(data, { crs: STATION, toCrs, calendarDate: DAY, cutover: "0400", hasRunDateColumns: true }).map((c) => c.serviceGuid);

  it("gives one row per service for its first public call, ordered by board time in minutes", () => {
    const data = candidates([
      simple("g-b", "0900"),
      simple("g-a", "0705"),
      {
        guid: "g-loop",
        runDate: DAY,
        stops: [{ crs: STATION, arr: null, dep: "0800" }, { crs: "XXX", arr: "0810", dep: "0811" }, { crs: STATION, arr: "0820", dep: null }],
      },
    ]);
    assert.deepEqual(legacy(data), ["g-a", "g-loop", "g-b"]);
  });

  it("drops a service whose only call here is a pass", () => {
    const data = candidates([
      { guid: "g-pass", runDate: DAY, stops: [{ crs: "BHM", arr: null, dep: "0700" }, { crs: STATION, arr: "0000", dep: "0000" }, { crs: "WVH", arr: "0800", dep: null }] },
    ]);
    assert.deepEqual(legacy(data), []);
  });

  it("applies toCrs as 'a public call later in stop order' on the first call", () => {
    const data = candidates([simple("g-1", "0800"), { guid: "g-2", runDate: DAY, stops: [{ crs: "WVH", arr: null, dep: "0700" }, { crs: STATION, arr: "0800", dep: "0801" }] }]);
    assert.deepEqual(legacy(data, "WVH"), ["g-1"]);
  });

  it("uses the date-checked forecast for the board time and breaks ties by identity", () => {
    const data = candidates([
      simple("g-z", "0800"),
      simple("g-y", "0800"),
      { guid: "g-live", runDate: DAY, stops: [{ crs: STATION, arr: null, dep: "0750", live: { forecastDep: "0810", runDate: DAY } }, { crs: "WVH", arr: "0900", dep: null }] },
    ]);
    assert.deepEqual(legacy(data), ["g-y", "g-z", "g-live"]);
  });
});
