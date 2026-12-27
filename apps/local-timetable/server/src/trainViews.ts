import type BetterSqlite3 from "better-sqlite3";
import type { EventTag } from "./eventTags.js";
import type { LondonClock } from "./londonClock.js";
import { defaultLondonClock } from "./londonClock.js";
import {
  buildBoardRows,
  checkedPublicStops,
  rowKeysOf,
  selectBoardCalls,
  selectLegacyCalls,
  type BoardMode,
  type BoardQuery,
  type BoardRow,
  type CheckedStop,
} from "./board/boardPipeline.js";
import {
  deactivatedOn,
  eventTagsFor,
  parseEventTags,
  serviceDelayMinutes,
  serviceStatus,
} from "./board/liveOverlay.js";
import {
  DEFAULT_CUTOVER,
  runDatesOf,
  serviceDateOf,
  windowKeys,
} from "./board/serviceDay.js";
import {
  readBoardData,
  readLiveColumns,
  readSchemaFlags,
  readUpdates,
  type LiveStopRow,
  type UpdateRow,
} from "./board/statements.js";
import type { KnownStationRegistry } from "./board/knownStations.js";
import {
  openTimetableReader,
  type AccessFile,
  type OpenDatabase,
  type ReadFailureReason,
} from "./sqliteReader.js";
import {
  reachedAndNextCrs,
  scheduledHhmm,
  type StopRow,
} from "./stopTime.js";

export type FailureBody = { reason: ReadFailureReason };

export type StatusLabel = "cancelled" | "deactivated" | "delayed" | "on time";

export type NetworkStop = {
  crs?: string;
  arr: string | null;
  dep: string | null;
  platform?: string | null;
  platformSuppressed?: boolean;
  trainLength?: number | null;
};

export type ServiceDetailStop = {
  crs?: string;
  publicArr: string | null;
  publicDep: string | null;
  forecastArr: string | null;
  forecastDep: string | null;
  platform: string | null;
  platformSuppressed: boolean;
  trainLength: number | null;
};

export type ServiceUpdateRow = {
  id: number;
  updateType: string;
  eventTags: EventTag[];
  appliedAt: string;
};

export type ServiceDetailAnswer = {
  serviceGuid: string;
  originCrs: string;
  destCrs: string;
  reachedCrs: string | null;
  nextCrs: string | null;
  scheduledTime: string | null;
  problem: boolean;
  statusLabel: StatusLabel;
  delayMinutes: number | null;
  trainLength: number | null;
  stops: ServiceDetailStop[];
  updates: ServiceUpdateRow[];
  eventTags: EventTag[];
  /** Timestamp of the most recent live update for this service/runDate, or null if none. */
  lastUpdatedAt: string | null;
};

export type NetworkTrainRow = {
  serviceGuid: string;
  originCrs: string;
  destCrs: string;
  reachedCrs: string | null;
  nextCrs: string | null;
  scheduledTime: string | null;
  problem: boolean;
  statusLabel: StatusLabel;
  delayMinutes: number | null;
  stops: NetworkStop[];
  eventTags: EventTag[];
};

export type RemovedTrain = {
  serviceGuid: string;
  trainUid: string;
  eventTags: EventTag[];
};

export type NetworkAnswer = {
  calendarDate: string;
  trains: NetworkTrainRow[];
  generation: string;
  revision: number;
  full: boolean;
  removed: RemovedTrain[];
};

export type PairTrainRow = {
  serviceGuid: string | null;
  trainUid?: string;
  cancellationLabel?: string;
  status: string;
  reachedCrs: string | null;
  nextCrs: string | null;
  issue: boolean;
};

export type StationPairAnswer = {
  calendarDate: string;
  earlierCrs: string;
  laterCrs: string;
  trains: PairTrainRow[];
};

export type { BoardStopTimes, NextCall } from "./board/boardPipeline.js";

/** One element of `trains` in a service-day (C1) or legacy (C2) board answer. */
export type BoardTrainRow = BoardRow;

/** The legacy board answer (C2): one row per service, no paging fields. */
export type LegacyBoardAnswer = {
  calendarDate: string;
  serviceDate: string;
  cutover: string;
  crs: string;
  toCrs?: string;
  trains: BoardTrainRow[];
};

/** The service-day board answer (C1). */
export type ServiceDayBoardAnswer = {
  calendarDate: string;
  serviceDate: string;
  cutover: string;
  crs: string;
  toCrs?: string;
  hasMoreBefore: boolean;
  hasMoreAfter: boolean;
  earlierCount: number;
  appliedLimit: number;
  ceilingCut: boolean;
  trains: BoardTrainRow[];
};

export type BoardAnswer = LegacyBoardAnswer | ServiceDayBoardAnswer;

/** A service-day request named a station that is not known (BR2.8); the route answers 400. */
export type UnknownStationBody = { unknownStation: true };

/** The parameters that choose service-day mode (BR2.1); present in the request means service-day. */
export type ServiceDayOptions = {
  mode?: BoardMode;
  after?: string;
  before?: string;
  /** The requested limit, before the ceiling is applied. */
  limit?: number;
};

type PointRow = {
  seq: number;
  crs: string | null;
  public_arr: string | null;
  public_dep: string | null;
  forecast_arr: string | null;
  forecast_dep: string | null;
  platform: string | null;
  platform_suppressed: number;
  train_length: number | null;
};

function trackedHhmm(forecast: string | null, published: string | null): string | null {
  return forecast ?? published;
}

function toTrackedStop(point: PointRow): NetworkStop {
  const stop: NetworkStop = {
    arr: trackedHhmm(point.forecast_arr, point.public_arr),
    dep: trackedHhmm(point.forecast_dep, point.public_dep),
    platform: point.platform,
    platformSuppressed: point.platform_suppressed === 1,
    trainLength: point.train_length,
  };
  if (point.crs) {
    return { ...stop, crs: point.crs };
  }
  return stop;
}

function toDetailStop(point: CheckedStop): ServiceDetailStop {
  const stop: ServiceDetailStop = {
    publicArr: point.publicArr,
    publicDep: point.publicDep,
    forecastArr: point.forecastArr,
    forecastDep: point.forecastDep,
    platform: point.platform,
    platformSuppressed: point.platformSuppressed,
    trainLength: point.trainLength,
  };
  if (point.crs) {
    return { ...stop, crs: point.crs };
  }
  return stop;
}

function runTrainLength(points: readonly CheckedStop[]): number | null {
  let latest: number | null = null;
  for (const point of points) {
    if (point.trainLength != null) {
      latest = point.trainLength;
    }
  }
  return latest;
}

function callingPointColumns(db: BetterSqlite3.Database): Set<string> {
  const info = db.pragma(`table_info(calling_points)`) as Array<{ name: string }>;
  return new Set(info.map((col) => col.name));
}

function mapStopRow(row: PointRow): StopRow {
  return {
    seq: row.seq,
    crs: row.crs,
    publicArr: row.public_arr,
    publicDep: row.public_dep,
    forecastArr: row.forecast_arr,
    forecastDep: row.forecast_dep,
  };
}

function minutes(hhmm: string): number {
  return Number(hhmm.slice(0, 2)) * 60 + Number(hhmm.slice(2, 4));
}

function latenessMinutes(forecast: string, published: string): number {
  let late = minutes(forecast) - minutes(published);
  if (late < -12 * 60) late += 24 * 60;
  if (late > 12 * 60) late -= 24 * 60;
  return late;
}

function delayMinutesFromPoints(points: PointRow[]): number | null {
  let maxLate: number | null = null;
  for (const point of points) {
    const pairs: Array<[string | null, string | null]> = [
      [point.forecast_arr, point.public_arr],
      [point.forecast_dep, point.public_dep],
    ];
    for (const [forecast, published] of pairs) {
      if (!forecast || !published || forecast === published) continue;
      const late = latenessMinutes(forecast, published);
      if (maxLate === null || late > maxLate) maxLate = late;
    }
  }
  return maxLate;
}

function hasForecastMismatch(points: PointRow[]): boolean {
  return delayMinutesFromPoints(points) !== null;
}

function journeyHasProblem(status: string, points: PointRow[]): boolean {
  return status === "deactivated" || hasForecastMismatch(points);
}

function journeyStatusLabel(status: string, points: PointRow[]): StatusLabel {
  if (status === "deactivated") {
    return "deactivated";
  }
  if (hasForecastMismatch(points)) {
    return "delayed";
  }
  return "on time";
}

function loadCallingPoints(
  db: BetterSqlite3.Database,
  serviceGuid: string,
): PointRow[] {
  const cols = callingPointColumns(db);
  const hasLive =
    cols.has("platform")
    && cols.has("platform_suppressed")
    && cols.has("train_length");
  if (!hasLive) {
    const legacy = db
      .prepare(
        `SELECT seq, crs, public_arr, public_dep, forecast_arr, forecast_dep
         FROM calling_points WHERE service_guid = ? ORDER BY seq ASC`,
      )
      .all(serviceGuid) as Array<{
        seq: number;
        crs: string | null;
        public_arr: string | null;
        public_dep: string | null;
        forecast_arr: string | null;
        forecast_dep: string | null;
      }>;
    return legacy.map((row) => ({
      ...row,
      platform: null,
      platform_suppressed: 0,
      train_length: null,
    }));
  }
  return db
    .prepare(
      `SELECT seq, crs, public_arr, public_dep, forecast_arr, forecast_dep,
              platform, platform_suppressed, train_length
       FROM calling_points WHERE service_guid = ? ORDER BY seq ASC`,
    )
    .all(serviceGuid) as PointRow[];
}

export function pairMatchesCallingPoints(
  points: Array<{ crs: string | null | undefined }>,
  earlierCrs: string,
  laterCrs: string,
): boolean {
  let earlierIndex = -1;
  for (let i = 0; i < points.length; i++) {
    if (points[i]?.crs === earlierCrs) {
      earlierIndex = i;
      break;
    }
  }
  if (earlierIndex === -1) {
    return false;
  }
  for (let j = earlierIndex + 1; j < points.length; j++) {
    if (points[j]?.crs === laterCrs) {
      return true;
    }
  }
  return false;
}

function readGeneration(db: BetterSqlite3.Database): string {
  const rows = db
    .prepare(
      `SELECT key, value FROM feed_meta
       WHERE key IN ('load_day', 'hd_sequence', 'loaded_at')`,
    )
    .all() as Array<{ key: string; value: string }>;
  const map = new Map(rows.map((row) => [row.key, row.value]));
  return `${map.get("load_day") ?? ""}|${map.get("hd_sequence") ?? ""}|${map.get("loaded_at") ?? ""}`;
}

function readRevision(db: BetterSqlite3.Database): number {
  const row = db
    .prepare(`SELECT MAX(id) AS max_id FROM applied_updates`)
    .get() as { max_id: number | null };
  return row.max_id ?? 0;
}

function parseEventTagsJson(raw: string | null): EventTag[] {
  if (!raw) {
    return [];
  }
  try {
    const parsed = JSON.parse(raw) as unknown;
    if (!Array.isArray(parsed)) {
      return [];
    }
    return parsed.filter((tag): tag is EventTag => typeof tag === "string");
  } catch {
    return [];
  }
}

function loadEventTagsByGuid(db: BetterSqlite3.Database): Map<string, EventTag[]> {
  const info = db.pragma(`table_info(applied_updates)`) as Array<{ name: string }>;
  if (!info.some((col) => col.name === "event_tags")) {
    return new Map();
  }
  const rows = db
    .prepare(
      `SELECT service_guid, event_tags FROM applied_updates
       WHERE service_guid IS NOT NULL`,
    )
    .all() as Array<{ service_guid: string; event_tags: string | null }>;
  const byGuid = new Map<string, Set<EventTag>>();
  for (const row of rows) {
    let set = byGuid.get(row.service_guid);
    if (!set) {
      set = new Set();
      byGuid.set(row.service_guid, set);
    }
    for (const tag of parseEventTagsJson(row.event_tags)) {
      set.add(tag);
    }
  }
  const out = new Map<string, EventTag[]>();
  for (const [guid, set] of byGuid) {
    out.set(guid, [...set]);
  }
  return out;
}

function toTrackedStopFromChecked(stop: CheckedStop): NetworkStop {
  const out: NetworkStop = {
    arr: trackedHhmm(stop.forecastArr, stop.publicArr),
    dep: trackedHhmm(stop.forecastDep, stop.publicDep),
    platform: stop.platform,
    platformSuppressed: stop.platformSuppressed,
    trainLength: stop.trainLength,
  };
  if (stop.crs) {
    return { ...out, crs: stop.crs };
  }
  return out;
}

function toNetworkTrain(
  db: BetterSqlite3.Database,
  row: {
    service_guid: string;
    status: string;
    origin_crs: string;
    dest_crs: string;
  },
  nowHhmm: string,
  calendarDate: string,
  flags: ReturnType<typeof readSchemaFlags>,
  eventTagsByGuid: Map<string, EventTag[]>,
): NetworkTrainRow {
  if (flags.hasRunDateColumns) {
    const stored = readLiveColumns(db, flags, [row.service_guid]);
    const updates = readUpdates(db, flags, [row.service_guid], null).filter(
      (update) => update.updateRunDate === calendarDate,
    );
    const stops = checkedPublicStops(stored, calendarDate, true);
    const { reachedCrs, nextCrs } = reachedAndNextCrs(stops, nowHhmm);
    const deactivated = deactivatedOn(updates, calendarDate);
    const delayMinutes = serviceDelayMinutes(stops);
    const { statusLabel, problem } = serviceStatus(false, deactivated, delayMinutes);
    return {
      serviceGuid: row.service_guid,
      originCrs: row.origin_crs,
      destCrs: row.dest_crs,
      reachedCrs,
      nextCrs,
      scheduledTime: scheduledHhmm(stops, nowHhmm),
      problem,
      statusLabel,
      delayMinutes,
      stops: stops.map(toTrackedStopFromChecked),
      eventTags: eventTagsFor(updates, calendarDate),
    };
  }
  const points = loadCallingPoints(db, row.service_guid);
  const stops = points.map(mapStopRow);
  const { reachedCrs, nextCrs } = reachedAndNextCrs(stops, nowHhmm);
  const problem = journeyHasProblem(row.status, points);
  return {
    serviceGuid: row.service_guid,
    originCrs: row.origin_crs,
    destCrs: row.dest_crs,
    reachedCrs,
    nextCrs,
    scheduledTime: scheduledHhmm(stops, nowHhmm),
    problem,
    statusLabel: journeyStatusLabel(row.status, points),
    delayMinutes: delayMinutesFromPoints(points),
    stops: points.map(toTrackedStop),
    eventTags: eventTagsByGuid.get(row.service_guid) ?? [],
  };
}

export type TrainViewDeps = {
  sqlitePath: string;
  clock?: LondonClock;
  openDatabase?: OpenDatabase;
  /** Test seam: replaces the file-access check of the reader. */
  accessFile?: AccessFile;
  /** The board cutover as `HHMM` (BR3.1). Default `0400`. */
  cutover?: string;
  since?: number;
  generation?: string;
};

export function buildNetworkAnswer(deps: TrainViewDeps): NetworkAnswer | FailureBody {
  const clock = deps.clock ?? defaultLondonClock();
  const calendarDate = clock.calendarYyymmdd();
  const opened = openTimetableReader(deps.sqlitePath, {
    openDatabase: deps.openDatabase,
  });
  if (!opened.ok) {
    return { reason: opened.reason };
  }
  const db = opened.db;
  try {
    const flags = readSchemaFlags(db, opened.hasRunDateColumns);
    const generation = readGeneration(db);
    const revision = readRevision(db);
    const nowHhmm = clock.nowHhmm();
    const eventTagsByGuid = loadEventTagsByGuid(db);
    const wantFull =
      deps.since === undefined ||
      deps.generation === undefined ||
      deps.generation !== generation;

    if (wantFull) {
      const rows = db
        .prepare(
          `SELECT j.service_guid, j.status, j.origin_crs, j.dest_crs
           FROM service_day sd
           JOIN journeys j ON j.service_guid = sd.service_guid
           WHERE sd.calendar_date = ? AND sd.cancelled = 0 AND j.toc = 'LM'`,
        )
        .all(calendarDate) as Array<{
          service_guid: string;
          status: string;
          origin_crs: string;
          dest_crs: string;
        }>;
      return {
        calendarDate,
        trains: rows.map((row) =>
          toNetworkTrain(db, row, nowHhmm, calendarDate, flags, eventTagsByGuid),
        ),
        generation,
        revision,
        full: true,
        removed: [],
      };
    }

    const since = deps.since ?? 0;
    const guids = db
      .prepare(
        `SELECT DISTINCT service_guid FROM applied_updates
         WHERE id > ? AND service_guid IS NOT NULL`,
      )
      .all(since) as Array<{ service_guid: string }>;

    const trains: NetworkTrainRow[] = [];
    const removed: RemovedTrain[] = [];

    for (const { service_guid } of guids) {
      const journey = db
        .prepare(
          `SELECT service_guid, train_uid, status, origin_crs, dest_crs
           FROM journeys WHERE service_guid = ? AND toc = 'LM'`,
        )
        .get(service_guid) as
        | {
            service_guid: string;
            train_uid: string;
            status: string;
            origin_crs: string;
            dest_crs: string;
          }
        | undefined;
      if (!journey) {
        continue;
      }
      const day = db
        .prepare(
          `SELECT cancelled FROM service_day
           WHERE train_uid = ? AND calendar_date = ? AND service_guid = ?`,
        )
        .get(journey.train_uid, calendarDate, journey.service_guid) as
        | { cancelled: number }
        | undefined;
      if (day?.cancelled === 1) {
        removed.push({
          serviceGuid: journey.service_guid,
          trainUid: journey.train_uid,
          eventTags: eventTagsByGuid.get(journey.service_guid) ?? [],
        });
        continue;
      }
      trains.push(
        toNetworkTrain(db, journey, nowHhmm, calendarDate, flags, eventTagsByGuid),
      );
    }

    return {
      calendarDate,
      trains,
      generation,
      revision: revision === 0 ? since : revision,
      full: false,
      removed,
    };
  } finally {
    db.close();
  }
}

export function buildStationPairAnswer(
  deps: TrainViewDeps & { earlierCrs: string; laterCrs: string },
): StationPairAnswer | FailureBody {
  const clock = deps.clock ?? defaultLondonClock();
  const calendarDate = clock.calendarYyymmdd();
  const { earlierCrs, laterCrs } = deps;
  const opened = openTimetableReader(deps.sqlitePath, {
    openDatabase: deps.openDatabase,
  });
  if (!opened.ok) {
    return { reason: opened.reason };
  }
  const db = opened.db;
  try {
    const journeys = db
      .prepare(`SELECT service_guid, train_uid, status FROM journeys WHERE toc = 'LM'`)
      .all() as { service_guid: string; train_uid: string; status: string }[];

    const nowHhmm = clock.nowHhmm();
    const trains: PairTrainRow[] = [];

    for (const journey of journeys) {
      const points = loadCallingPoints(db, journey.service_guid);
      if (!pairMatchesCallingPoints(points, earlierCrs, laterCrs)) {
        continue;
      }
      const day = db
        .prepare(
          `SELECT cancelled FROM service_day
           WHERE train_uid = ? AND calendar_date = ? AND service_guid = ?`,
        )
        .get(journey.train_uid, calendarDate, journey.service_guid) as
        | { cancelled: number }
        | undefined;
      if (!day || day.cancelled === 1) {
        continue;
      }
      const { reachedCrs, nextCrs } = reachedAndNextCrs(
        points.map(mapStopRow),
        nowHhmm,
      );
      const problem = journeyHasProblem(journey.status, points);
      trains.push({
        serviceGuid: journey.service_guid,
        status: journeyStatusLabel(journey.status, points),
        reachedCrs,
        nextCrs,
        issue: problem,
      });
    }

    const cancelledRows = db
      .prepare(
        `SELECT train_uid, service_guid FROM service_day
         WHERE calendar_date = ? AND cancelled = 1`,
      )
      .all(calendarDate) as { train_uid: string; service_guid: string | null }[];

    for (const row of cancelledRows) {
      const journey = journeys.find((j) => j.train_uid === row.train_uid);
      if (!journey) {
        continue;
      }
      const points = loadCallingPoints(db, journey.service_guid);
      if (!pairMatchesCallingPoints(points, earlierCrs, laterCrs)) {
        continue;
      }
      trains.push({
        serviceGuid: null,
        trainUid: journey.train_uid,
        cancellationLabel: "cancelled",
        status: "cancelled",
        reachedCrs: null,
        nextCrs: null,
        issue: true,
      });
    }

    return { calendarDate, earlierCrs, laterCrs, trains };
  } finally {
    db.close();
  }
}

/**
 * The `/board` answer (C1 and C2). With `serviceDay` it is the service-day answer: the calls of the
 * service day, filtered, windowed, ordered and limited (BR4.4). Without it, the legacy answer: one row
 * per service for today's calendar date (BR6.1). Both read the file through the board statements in one
 * read transaction and work the rest out in pure code.
 */
export function buildBoardAnswer(
  deps: TrainViewDeps & {
    crs: string;
    toCrs?: string;
    serviceDay?: ServiceDayOptions;
    /** When given, a service-day request is checked against it after the file opens (BR2.7, BR2.8). */
    knownStations?: KnownStationRegistry;
  },
): BoardAnswer | FailureBody | UnknownStationBody {
  const clock = deps.clock ?? defaultLondonClock();
  const calendarDate = clock.calendarYyymmdd();
  const nowHhmm = clock.nowHhmm();
  const cutover = deps.cutover ?? DEFAULT_CUTOVER;
  const { crs, toCrs } = deps;
  const opened = openTimetableReader(deps.sqlitePath, {
    openDatabase: deps.openDatabase,
    accessFile: deps.accessFile,
  });
  if (!opened.ok) {
    return { reason: opened.reason };
  }
  const db = opened.db;
  try {
    const flags = readSchemaFlags(db, opened.hasRunDateColumns);
    const rowInputs = (data: { live: LiveStopRow[]; updates: UpdateRow[] }) => ({
      nowHhmm,
      hasRunDateColumns: flags.hasRunDateColumns,
      liveStops: data.live,
      updates: data.updates,
    });

    if (deps.serviceDay === undefined) {
      const data = readBoardData(db, flags, { crs, runDates: [calendarDate] }, (candidates) => {
        const calls = selectLegacyCalls(candidates, {
          crs,
          toCrs,
          calendarDate,
          cutover,
          hasRunDateColumns: flags.hasRunDateColumns,
        });
        return { value: calls, rows: rowKeysOf(calls) };
      });
      const legacy: LegacyBoardAnswer = {
        calendarDate,
        serviceDate: calendarDate,
        cutover,
        crs,
        trains: buildBoardRows(data.value, rowInputs(data), "legacy"),
      };
      if (toCrs !== undefined) {
        legacy.toCrs = toCrs;
      }
      return legacy;
    }

    const { mode, after, before, limit } = deps.serviceDay;
    if (deps.knownStations) {
      const known = deps.knownStations.forFile(db, deps.sqlitePath);
      if (!known.has(crs) || (toCrs !== undefined && !known.has(toCrs))) {
        return { unknownStation: true };
      }
    }
    const serviceDate = serviceDateOf(calendarDate, nowHhmm, cutover);
    const query: BoardQuery = {
      crs,
      toCrs,
      mode,
      window: windowKeys(after, before, cutover),
      limit,
      serviceDate,
      cutover,
      hasRunDateColumns: flags.hasRunDateColumns,
    };
    const data = readBoardData(
      db,
      flags,
      { crs, runDates: runDatesOf(serviceDate) },
      (candidates) => {
        const selection = selectBoardCalls(candidates, query);
        return { value: selection, rows: rowKeysOf(selection.rows) };
      },
    );
    const selection = data.value;
    const answer: ServiceDayBoardAnswer = {
      calendarDate,
      serviceDate,
      cutover,
      crs,
      hasMoreBefore: selection.hasMoreBefore,
      hasMoreAfter: selection.hasMoreAfter,
      earlierCount: selection.earlierCount,
      appliedLimit: selection.appliedLimit,
      ceilingCut: selection.ceilingCut,
      trains: buildBoardRows(selection.rows, rowInputs(data), "serviceDay", mode),
    };
    if (toCrs !== undefined) {
      answer.toCrs = toCrs;
    }
    return answer;
  } finally {
    db.close();
  }
}

/**
 * The `/service` answer (C3). Stops are the schedule's public calls only (BR7.4). With `runDate` the
 * live values, tags, deactivation and updates show only when recorded for that run date (BR7.2);
 * without it nothing is filtered by date and the schedule's own status decides "deactivated" (BR7.3).
 */
export function buildServiceDetailAnswer(
  deps: TrainViewDeps & { serviceGuid: string; runDate?: string },
): ServiceDetailAnswer | FailureBody | { missing: true } {
  const clock = deps.clock ?? defaultLondonClock();
  const opened = openTimetableReader(deps.sqlitePath, {
    openDatabase: deps.openDatabase,
    accessFile: deps.accessFile,
  });
  if (!opened.ok) {
    return { reason: opened.reason };
  }
  const db = opened.db;
  try {
    const flags = readSchemaFlags(db, opened.hasRunDateColumns);
    const runDate = deps.runDate ?? null;
    const read = db.transaction(() => {
      const journey = db
        .prepare(
          `SELECT service_guid, status, origin_crs, dest_crs
           FROM journeys WHERE service_guid = ?`,
        )
        .get(deps.serviceGuid) as
        | {
            service_guid: string;
            status: string;
            origin_crs: string;
            dest_crs: string;
          }
        | undefined;
      if (!journey) {
        return null;
      }
      const stored = readLiveColumns(db, flags, [journey.service_guid]);
      const updates = readUpdates(db, flags, [journey.service_guid], null).filter(
        (update) => runDate === null || update.updateRunDate === runDate,
      );
      const dayRow =
        runDate === null
          ? undefined
          : (db
              .prepare(
                `SELECT cancelled FROM service_day WHERE service_guid = ? AND calendar_date = ? LIMIT 1`,
              )
              .get(journey.service_guid, runDate) as { cancelled: number } | undefined);
      const cancelled = dayRow?.cancelled === 1;
      return { journey, stored, updates, cancelled };
    });
    const found = read();
    if (found === null) {
      return { missing: true };
    }
    const { journey, stored, updates, cancelled } = found;
    const nowHhmm = clock.nowHhmm();
    const stops = checkedPublicStops(stored, runDate, flags.hasRunDateColumns);
    const { reachedCrs, nextCrs } = reachedAndNextCrs(stops, nowHhmm);
    const deactivated =
      runDate === null ? journey.status === "deactivated" : deactivatedOn(updates, runDate);
    const delayMinutes = serviceDelayMinutes(stops);
    const { statusLabel, problem } = serviceStatus(cancelled, deactivated, delayMinutes);
    const lastUpdatedAt =
      updates.length === 0
        ? null
        : updates.reduce<string>(
            (latest, update) => (update.appliedAt > latest ? update.appliedAt : latest),
            updates[0].appliedAt,
          );
    return {
      serviceGuid: journey.service_guid,
      originCrs: journey.origin_crs,
      destCrs: journey.dest_crs,
      reachedCrs,
      nextCrs,
      scheduledTime: scheduledHhmm(stops, nowHhmm),
      problem,
      statusLabel,
      delayMinutes,
      trainLength: runTrainLength(stops),
      stops: stops.map(toDetailStop),
      updates: updates.map((update) => ({
        id: update.id,
        updateType: update.updateType,
        eventTags: parseEventTags(update.eventTags),
        appliedAt: update.appliedAt,
      })),
      eventTags: eventTagsFor(updates, runDate),
      lastUpdatedAt,
    };
  } finally {
    db.close();
  }
}

export function isFailureBody(
  body:
    | NetworkAnswer
    | StationPairAnswer
    | BoardAnswer
    | ServiceDetailAnswer
    | FailureBody
    | UnknownStationBody
    | { missing: true },
): body is FailureBody {
  return "reason" in body;
}

/** Read-only check: no writes; used in tests for NFR3. */
export function readOnlyTrainAsk(
  deps: TrainViewDeps & { earlierCrs?: string; laterCrs?: string },
): void {
  if (deps.earlierCrs && deps.laterCrs) {
    buildStationPairAnswer({
      ...deps,
      earlierCrs: deps.earlierCrs,
      laterCrs: deps.laterCrs,
    });
  } else {
    buildNetworkAnswer(deps);
  }
}
