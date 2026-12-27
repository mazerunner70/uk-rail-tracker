/**
 * The board pipeline (BR4.1 to BR4.15, BR3.6, BR3.7, BR6.1, BR6.2). Pure: it works on the rows the
 * statements returned and on the values handed to it. No clock, no database, no logging.
 *
 * Order of the filters (BR4.4): the calls of the service day, the strict mode, the calling-order
 * filter `toCrs`, the paging counts, the window, the order, then the limit and the ceiling.
 */
import type { EventTag } from "../eventTags.js";
import { pickStopTimeHhmm, reachedAndNextCrs, type StopRow } from "../stopTime.js";
import {
  checkLive,
  deactivatedOn,
  eventTagsFor,
  liveApplies,
  platformShows,
  serviceDelayMinutes,
  serviceStatus,
  type StatusLabel,
} from "./liveOverlay.js";
import { classifyStops, type PublicStop } from "./publicCall.js";
import {
  delayAtCall,
  effectiveKey,
  inServiceDay,
  inWindow,
  minutesOf,
  serviceDayKey,
  withPhysicalTimes,
  type KeyWindow,
} from "./serviceDay.js";
import type {
  CandidateData,
  CandidateStopRow,
  DayRecordRow,
  LiveStopRow,
  UpdateRow,
} from "./statements.js";

/** The hard maximum of rows in one service-day answer (BR4.10). */
export const ROW_CEILING = 200;
/** The number of entries in the calling hint (BR4.12). */
export const NEXT_CALLS_MAX = 3;

export type BoardMode = "departures" | "arrivals";

export type NextCall = { crs: string; time: string | null };

export type BoardStopTimes = {
  publicArr: string | null;
  publicDep: string | null;
  forecastArr: string | null;
  forecastDep: string | null;
  /** Forecast, else public. */
  arr: string | null;
  dep: string | null;
  platform: string | null;
  platformSuppressed: boolean;
  trainLength: number | null;
};

/** One row of `trains` in a service-day answer (C1) or a legacy answer (C2, without the two paging fields). */
export type BoardRow = {
  serviceGuid: string | null;
  trainUid: string;
  runDate: string;
  callIndex?: number;
  originCrs: string;
  destCrs: string;
  statusLabel: StatusLabel;
  problem: boolean;
  delayMinutes: number | null;
  reachedCrs: string | null;
  nextCrs: string | null;
  boardTime: string | null;
  board: BoardStopTimes;
  eventTags: EventTag[];
  cancellationLabel?: string;
  nextCalls?: NextCall[];
};

/** One public call at the requested station that survived the filters; becomes one row. */
export type SelectedCall = {
  /** The schedule. Always real; a cancelled row shows it as null on the wire. */
  serviceGuid: string;
  trainUid: string;
  runDate: string;
  cancelled: boolean;
  originCrs: string;
  destCrs: string;
  /** Position among the run's public calls at the station, counted before any filter (BR4.5). */
  callIndex: number;
  /** `seq` of the stored call. */
  seq: number;
  scheduledKey: number;
  delay: number;
  effectiveKey: number;
  /** The date-checked platform, used to order. */
  platform: string | null;
  /** The run's public calls, in stop order. */
  runStops: readonly PublicStop[];
  /** Index of this call in `runStops`. */
  position: number;
};

export type BoardQuery = {
  crs: string;
  toCrs?: string;
  mode?: BoardMode;
  window: KeyWindow;
  /** The requested limit, when there is one. */
  limit?: number;
  serviceDate: string;
  cutover: string;
  hasRunDateColumns: boolean;
};

export type BoardSelection = {
  /** The rows to answer, in selection order, at most the applied limit. */
  rows: SelectedCall[];
  earlierCount: number;
  hasMoreBefore: boolean;
  hasMoreAfter: boolean;
  appliedLimit: number;
  ceilingCut: boolean;
};

type Schedule = {
  stops: PublicStop[];
  /** The station's stored call rows by `seq`, with the live columns the statement returned. */
  atStation: Map<number, CandidateStopRow>;
};

/** Groups the candidate stops by schedule and gives each its public calls with physical times (BR1.5, BR3.5). */
function buildSchedules(stops: readonly CandidateStopRow[], crs: string): Map<string, Schedule> {
  const byGuid = new Map<string, CandidateStopRow[]>();
  for (const stop of stops) {
    const list = byGuid.get(stop.serviceGuid);
    if (list) list.push(stop);
    else byGuid.set(stop.serviceGuid, [stop]);
  }
  const schedules = new Map<string, Schedule>();
  for (const [guid, rows] of byGuid) {
    const ordered = [...rows].sort((a, b) => a.seq - b.seq);
    const atStation = new Map<number, CandidateStopRow>();
    for (const row of ordered) {
      if (row.crs === crs) atStation.set(row.seq, row);
    }
    schedules.set(guid, { stops: withPhysicalTimes(classifyStops(ordered)), atStation });
  }
  return schedules;
}

type CallKind = "dep" | "arr";

/** The time a call is judged on (BR4.1, BR4.6), or null when the mode drops the call. */
function callKind(stop: PublicStop, mode: BoardMode | undefined): CallKind | null {
  if (mode === "departures") return stop.publicDep === null ? null : "dep";
  if (mode === "arrivals") return stop.publicArr === null ? null : "arr";
  if (stop.publicDep !== null) return "dep";
  return stop.publicArr === null ? null : "arr";
}

function kindTimes(
  stop: PublicStop,
  kind: CallKind,
): { scheduled: string; physical: number } {
  const scheduled = kind === "dep" ? stop.publicDep : stop.publicArr;
  const physical = kind === "dep" ? stop.physicalDep : stop.physicalArr;
  if (scheduled === null || physical === null) {
    throw new Error("a public call has no time of the kind it is judged on");
  }
  return { scheduled, physical };
}

function dateCheckedPlatform(
  row: CandidateStopRow | undefined,
  runDate: string,
  hasRunDateColumns: boolean,
): string | null {
  if (!row) return null;
  return platformShows(row.liveRunDate, runDate, hasRunDateColumns)
    ? row.platform
    : (row.plannedPlatform ?? null);
}

/** The identity used to order and to key a row: the schedule, else the train identity for a cancelled row. */
function identityOf(call: Pick<SelectedCall, "cancelled" | "serviceGuid" | "trainUid">): string {
  return call.cancelled ? call.trainUid : call.serviceGuid;
}

function compareText(a: string, b: string): number {
  if (a < b) return -1;
  return a > b ? 1 : 0;
}

/** The total order of BR4.9: effective key, scheduled key, destination, platform, identity, call index. */
export function compareCalls(a: SelectedCall, b: SelectedCall): number {
  if (a.effectiveKey !== b.effectiveKey) return a.effectiveKey - b.effectiveKey;
  if (a.scheduledKey !== b.scheduledKey) return a.scheduledKey - b.scheduledKey;
  const dest = compareText(a.destCrs, b.destCrs);
  if (dest !== 0) return dest;
  if (a.platform !== b.platform) {
    if (a.platform === null) return 1;
    if (b.platform === null) return -1;
    const platform = compareText(a.platform, b.platform);
    if (platform !== 0) return platform;
  }
  const identity = compareText(identityOf(a), identityOf(b));
  if (identity !== 0) return identity;
  return a.callIndex - b.callIndex;
}

/** The calling hint of one call (BR4.12): up to 3 public calls after it (before it in Arrivals). */
export function nextCallsOf(
  runStops: readonly PublicStop[],
  position: number,
  mode: BoardMode | undefined,
): NextCall[] {
  const toHint = (stop: PublicStop): NextCall | null =>
    stop.crs === null ? null : { crs: stop.crs, time: stop.publicArr ?? stop.publicDep };
  const hints = (mode === "arrivals" ? runStops.slice(0, position) : runStops.slice(position + 1))
    .map(toHint)
    .filter((hint): hint is NextCall => hint !== null);
  return mode === "arrivals" ? hints.slice(-NEXT_CALLS_MAX) : hints.slice(0, NEXT_CALLS_MAX);
}

function callsLaterAt(runStops: readonly PublicStop[], position: number, toCrs: string): boolean {
  for (let i = position + 1; i < runStops.length; i++) {
    if (runStops[i]?.crs === toCrs) return true;
  }
  return false;
}

function assertUniqueIdentity(calls: readonly SelectedCall[]): void {
  const seen = new Set<string>();
  for (const call of calls) {
    const key = `${identityOf(call)}:${call.callIndex}`;
    if (seen.has(key)) throw new Error("duplicate board row identity");
    seen.add(key);
  }
}

/** Steps 1 to 3 of BR4.4 with the keys of BR4.2 and BR4.3 worked out for each surviving call. */
function matchCalls(data: CandidateData, query: BoardQuery): SelectedCall[] {
  const schedules = buildSchedules(data.stops, query.crs);
  const matched: SelectedCall[] = [];
  for (const record of data.dayRecords) {
    const schedule = schedules.get(record.serviceGuid);
    if (!schedule) continue;
    let callIndex = 0;
    schedule.stops.forEach((stop, position) => {
      if (stop.crs !== query.crs) return;
      const index = callIndex;
      callIndex += 1;
      const kind = callKind(stop, query.mode);
      if (kind === null) return;
      const { scheduled, physical } = kindTimes(stop, kind);
      if (!inServiceDay(record.runDate, physical, query.serviceDate, query.cutover)) return;
      if (query.toCrs !== undefined && !callsLaterAt(schedule.stops, position, query.toCrs)) return;
      matched.push(toSelectedCall({ record, schedule, stop, position, callIndex: index, kind, scheduled }, query));
    });
  }
  return matched;
}

/** Where a call sits: its day record, schedule, stop and position, and which side of it the board shows. */
type CallSite = {
  record: DayRecordRow;
  schedule: Schedule;
  stop: PublicStop;
  position: number;
  callIndex: number;
  kind: CallKind;
  scheduled: string;
};

function toSelectedCall(site: CallSite, query: BoardQuery): SelectedCall {
  const { record, schedule, stop, position, callIndex, kind, scheduled } = site;
  const live = schedule.atStation.get(stop.seq);
  const liveForDay = live && liveApplies(live.liveRunDate, record.runDate) ? live : undefined;
  const forecast = kind === "dep" ? liveForDay?.forecastDep : liveForDay?.forecastArr;
  const expected = forecast ?? null;
  const delay = delayAtCall(scheduled, expected, record.cancelled);
  return {
    serviceGuid: record.serviceGuid,
    trainUid: record.trainUid,
    runDate: record.runDate,
    cancelled: record.cancelled,
    originCrs: record.originCrs,
    destCrs: record.destCrs,
    callIndex,
    seq: stop.seq,
    scheduledKey: serviceDayKey(scheduled, query.cutover),
    delay,
    effectiveKey: effectiveKey(scheduled, delay, query.cutover),
    platform: dateCheckedPlatform(live, record.runDate, query.hasRunDateColumns),
    runStops: schedule.stops,
    position,
  };
}

/** The service-day selection: the calls to answer and the paging counts (BR3.6, BR4.4 to BR4.11). */
export function selectBoardCalls(data: CandidateData, query: BoardQuery): BoardSelection {
  const matched = matchCalls(data, query);
  assertUniqueIdentity(matched);
  const { window } = query;
  const earlierCount = matched.filter((call) => call.effectiveKey < window.start).length;
  const windowed = matched.filter((call) => inWindow(call.effectiveKey, window)).sort(compareCalls);
  const overCeiling = query.limit === undefined || query.limit > ROW_CEILING;
  const appliedLimit = overCeiling ? ROW_CEILING : (query.limit ?? ROW_CEILING);
  const rows = windowed.slice(0, appliedLimit);
  const last = rows.at(-1);
  const hasMoreAfter = last
    ? matched.some((call) => compareCalls(call, last) > 0)
    : matched.some((call) => call.effectiveKey >= window.start);
  return {
    rows,
    earlierCount,
    hasMoreBefore: earlierCount > 0,
    hasMoreAfter,
    appliedLimit,
    ceilingCut: windowed.length > rows.length && overCeiling,
  };
}

export type LegacyQuery = {
  crs: string;
  toCrs?: string;
  calendarDate: string;
  cutover: string;
  hasRunDateColumns: boolean;
};

function boardMinutes(boardTime: string | null): number {
  return boardTime === null ? Number.POSITIVE_INFINITY : minutesOf(boardTime);
}

type LegacyPick = { call: SelectedCall; boardTime: string | null };

/** The first public call at the station for one day record, or null when the record is left out. */
function pickLegacyCall(
  record: DayRecordRow,
  schedules: ReadonlyMap<string, Schedule>,
  query: LegacyQuery,
): LegacyPick | null {
  if (record.runDate !== query.calendarDate) return null;
  const schedule = schedules.get(record.serviceGuid);
  if (!schedule) return null;
  const position = schedule.stops.findIndex((stop) => stop.crs === query.crs);
  const stop = schedule.stops[position];
  if (!stop) return null;
  if (query.toCrs !== undefined && !callsLaterAt(schedule.stops, position, query.toCrs)) return null;
  const live = schedule.atStation.get(stop.seq);
  const applies = live ? liveApplies(live.liveRunDate, record.runDate) : false;
  const boardTime = pickStopTimeHhmm({
    publicArr: stop.publicArr,
    publicDep: stop.publicDep,
    forecastArr: applies ? (live?.forecastArr ?? null) : null,
    forecastDep: applies ? (live?.forecastDep ?? null) : null,
  });
  const kind = callKind(stop, undefined);
  const scheduled = kind === null ? "0000" : kindTimes(stop, kind).scheduled;
  const site: CallSite = { record, schedule, stop, position, callIndex: 0, kind: kind ?? "dep", scheduled };
  const call = toSelectedCall(site, {
    crs: query.crs,
    window: { start: 0, end: null },
    serviceDate: query.calendarDate,
    cutover: query.cutover,
    hasRunDateColumns: query.hasRunDateColumns,
  });
  return { boardTime, call };
}

/**
 * The legacy selection (BR6.1, BR6.2): one row per schedule for its first public call at the
 * station, ordered by board time in minutes with a fixed tie-break.
 */
export function selectLegacyCalls(data: CandidateData, query: LegacyQuery): SelectedCall[] {
  const schedules = buildSchedules(data.stops, query.crs);
  const picked: LegacyPick[] = [];
  for (const record of data.dayRecords) {
    const pick = pickLegacyCall(record, schedules, query);
    if (pick !== null) picked.push(pick);
  }
  picked.sort((a, b) => {
    const byTime = boardMinutes(a.boardTime) - boardMinutes(b.boardTime);
    if (byTime !== 0 && !Number.isNaN(byTime)) return byTime;
    return compareText(identityOf(a.call), identityOf(b.call));
  });
  return picked.map((entry) => entry.call);
}

// ---------------------------------------------------------------------------------------------
// Rows

export type RowInputs = {
  /** London time now, `HHMM`, for the reached and next stations. */
  nowHhmm: string;
  hasRunDateColumns: boolean;
  /** Every stop of every schedule of the calls, from statement S3. */
  liveStops: readonly LiveStopRow[];
  /** The recorded updates of those schedules, from statement S4. */
  updates: readonly UpdateRow[];
};

export type RowShape = "serviceDay" | "legacy";

/** A public call with its date-checked live values (BR1.5, BR5.4). */
export type CheckedStop = StopRow & {
  platform: string | null;
  platformSuppressed: boolean;
  trainLength: number | null;
};

function groupBy<T>(items: readonly T[], keyOf: (item: T) => string): Map<string, T[]> {
  const groups = new Map<string, T[]>();
  for (const item of items) {
    const key = keyOf(item);
    const list = groups.get(key);
    if (list) list.push(item);
    else groups.set(key, [item]);
  }
  return groups;
}

/**
 * The public calls of one run with their date-checked live values (BR1.5, BR5.4). A null `runDate`
 * applies no date filter (`/service` without `runDate`).
 */
export function checkedPublicStops(
  stored: readonly LiveStopRow[],
  runDate: string | null,
  hasRunDateColumns: boolean,
): CheckedStop[] {
  const ordered = [...stored].sort((a, b) => a.seq - b.seq);
  const bySeq = new Map(ordered.map((row) => [row.seq, row]));
  return classifyStops(ordered).map((stop) => {
    const row = bySeq.get(stop.seq);
    const live = row
      ? checkLive(row, runDate, hasRunDateColumns)
      : checkLive(
          {
            forecastArr: null,
            forecastDep: null,
            platform: null,
            platformSuppressed: false,
            trainLength: null,
            liveRunDate: null,
          },
          runDate,
          hasRunDateColumns,
        );
    return { ...stop, ...live };
  });
}

function toBoardStopTimes(stop: CheckedStop): BoardStopTimes {
  return {
    publicArr: stop.publicArr,
    publicDep: stop.publicDep,
    forecastArr: stop.forecastArr,
    forecastDep: stop.forecastDep,
    arr: stop.forecastArr ?? stop.publicArr,
    dep: stop.forecastDep ?? stop.publicDep,
    platform: stop.platform,
    platformSuppressed: stop.platformSuppressed,
    trainLength: stop.trainLength,
  };
}

/** Builds the rows of the selected calls: date-checked values, status, reached and next, hint (BR4.14, BR4.15, BR5.4 to BR5.6). */
export function buildBoardRows(
  calls: readonly SelectedCall[],
  inputs: RowInputs,
  shape: RowShape,
  mode?: BoardMode,
): BoardRow[] {
  const stopsByGuid = groupBy(inputs.liveStops, (row) => row.serviceGuid);
  const updatesByGuid = groupBy(inputs.updates, (row) => row.serviceGuid);
  return calls.map((call) => {
    const stops = checkedPublicStops(
      stopsByGuid.get(call.serviceGuid) ?? [],
      call.runDate,
      inputs.hasRunDateColumns,
    );
    const here = stops.find((stop) => stop.seq === call.seq);
    if (!here) throw new Error("a selected call has no stop in the live read");
    const updates = updatesByGuid.get(call.serviceGuid) ?? [];
    const deactivated = !call.cancelled && deactivatedOn(updates, call.runDate);
    const delayMinutes = call.cancelled ? null : serviceDelayMinutes(stops);
    const { statusLabel, problem } = serviceStatus(call.cancelled, deactivated, delayMinutes);
    const position = call.cancelled
      ? { reachedCrs: null, nextCrs: null }
      : reachedAndNextCrs(stops, inputs.nowHhmm);
    const row: BoardRow = {
      serviceGuid: call.cancelled ? null : call.serviceGuid,
      trainUid: call.trainUid,
      runDate: call.runDate,
      originCrs: call.originCrs,
      destCrs: call.destCrs,
      statusLabel,
      problem,
      delayMinutes,
      reachedCrs: position.reachedCrs,
      nextCrs: position.nextCrs,
      boardTime: pickStopTimeHhmm(here),
      board: toBoardStopTimes(here),
      eventTags: eventTagsFor(updates, call.runDate),
    };
    if (call.cancelled) row.cancellationLabel = "cancelled";
    if (shape === "serviceDay") {
      row.callIndex = call.callIndex;
      row.nextCalls = nextCallsOf(call.runStops, call.position, mode);
    }
    return row;
  });
}

/** The schedule and run date of each selected call, for the second and third statements. */
export function rowKeysOf(calls: readonly SelectedCall[]): Array<{ serviceGuid: string; runDate: string }> {
  return calls.map((call) => ({ serviceGuid: call.serviceGuid, runDate: call.runDate }));
}
