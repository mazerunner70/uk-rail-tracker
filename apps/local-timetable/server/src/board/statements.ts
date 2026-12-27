/**
 * The board's database statements, S1 to S4 (performance-design.md, BR4.13).
 * Edge code: it reads the database and returns plain row objects. Every statement is constant SQL
 * text chosen from fixed fragments; request values only ever reach the database as bound parameters
 * (NFR7.1). Lists (run dates, schedule ids) are bound as one JSON text and read with `json_each`, so
 * the SQL text never depends on the size of the list.
 */
import type BetterSqlite3 from "better-sqlite3";

/** Which optional columns the file has. A file written before this release lacks some (BR5.7). */
export type SchemaFlags = {
  /** `calling_points.live_run_date` and `applied_updates.update_run_date` both exist. */
  hasRunDateColumns: boolean;
  /** `calling_points.platform`, `platform_suppressed` and `train_length` exist. */
  hasLiveFields: boolean;
  /** `calling_points.planned_platform` exists (SCRUM-37). */
  hasPlannedPlatform: boolean;
  /** `applied_updates.event_tags` exists. */
  hasEventTags: boolean;
};

/** One day record whose schedule has a call at the station (S1). */
export type DayRecordRow = {
  trainUid: string;
  /** YYMMDD, the run date. */
  runDate: string;
  cancelled: boolean;
  serviceGuid: string;
  originCrs: string;
  destCrs: string;
};

/** One stop of a candidate schedule (S2). Live columns are filled for stops at the requested station only. */
export type CandidateStopRow = {
  serviceGuid: string;
  seq: number;
  crs: string | null;
  publicArr: string | null;
  publicDep: string | null;
  forecastArr: string | null;
  forecastDep: string | null;
  platform: string | null;
  plannedPlatform?: string | null;
  liveRunDate: string | null;
};

/** One stop with every live column (S3). */
export type LiveStopRow = {
  serviceGuid: string;
  seq: number;
  crs: string | null;
  publicArr: string | null;
  publicDep: string | null;
  forecastArr: string | null;
  forecastDep: string | null;
  platform: string | null;
  plannedPlatform?: string | null;
  platformSuppressed: boolean;
  trainLength: number | null;
  liveRunDate: string | null;
};

/** One recorded update (S4). `eventTags` is the stored JSON text. */
export type UpdateRow = {
  serviceGuid: string;
  id: number;
  updateType: string;
  updateRunDate: string | null;
  eventTags: string | null;
  appliedAt: string;
};

export type CandidateData = {
  dayRecords: DayRecordRow[];
  stops: CandidateStopRow[];
};

export type RowKey = { serviceGuid: string; runDate: string };

export type BoardRequestData = {
  crs: string;
  /** The run dates to read (YYMMDD). Three for a service-day answer, one for the legacy answer. */
  runDates: readonly string[];
};

export type BoardData<T> = {
  value: T;
  live: LiveStopRow[];
  updates: UpdateRow[];
};

/** Reads which optional columns the file has. `hasRunDateColumns` comes from the reader's own check. */
export function readSchemaFlags(db: BetterSqlite3.Database, hasRunDateColumns: boolean): SchemaFlags {
  const calling = new Set(
    (db.pragma("table_info(calling_points)") as Array<{ name: string }>).map((col) => col.name),
  );
  const updates = new Set(
    (db.pragma("table_info(applied_updates)") as Array<{ name: string }>).map((col) => col.name),
  );
  return {
    hasRunDateColumns,
    hasLiveFields:
      calling.has("platform") && calling.has("platform_suppressed") && calling.has("train_length"),
    hasPlannedPlatform: calling.has("planned_platform"),
    hasEventTags: updates.has("event_tags"),
  };
}

const CANDIDATE_RUNS = `
  SELECT sd.train_uid AS train_uid, sd.calendar_date AS run_date, sd.cancelled AS cancelled,
         j.service_guid AS service_guid, j.origin_crs AS origin_crs, j.dest_crs AS dest_crs
  FROM service_day sd
  JOIN journeys j ON j.service_guid = sd.service_guid
  WHERE sd.calendar_date IN (SELECT value FROM json_each(@dates))
    AND j.toc = 'LM'
    AND sd.service_guid IN (
      SELECT cp.service_guid FROM calling_points cp
      WHERE cp.crs = @crs AND (cp.public_arr IS NOT NULL OR cp.public_dep IS NOT NULL))`;

/** S1: the day records of the run dates whose schedule has a call with a public time at the station. */
const S1_DAY_RECORDS = `${CANDIDATE_RUNS}
  ORDER BY sd.calendar_date, sd.train_uid`;

function s2Stops(flags: SchemaFlags): string {
  const live = (column: string, present: boolean): string =>
    present
      ? `CASE WHEN cp.crs = @crs THEN cp.${column} END`
      : "NULL";
  return `
  SELECT cp.service_guid AS service_guid, cp.seq AS seq, cp.crs AS crs,
         cp.public_arr AS public_arr, cp.public_dep AS public_dep,
         CASE WHEN cp.crs = @crs THEN cp.forecast_arr END AS forecast_arr,
         CASE WHEN cp.crs = @crs THEN cp.forecast_dep END AS forecast_dep,
         ${live("platform", flags.hasLiveFields)} AS platform,
         ${live("planned_platform", flags.hasPlannedPlatform)} AS planned_platform,
         ${live("live_run_date", flags.hasRunDateColumns)} AS live_run_date
  FROM calling_points cp
  WHERE cp.service_guid IN (SELECT service_guid FROM (${CANDIDATE_RUNS}))
  ORDER BY cp.service_guid, cp.seq`;
}

function s3Live(flags: SchemaFlags): string {
  const col = (name: string, present: boolean, fallback: string): string =>
    present ? `cp.${name}` : fallback;
  return `
  SELECT cp.service_guid AS service_guid, cp.seq AS seq, cp.crs AS crs,
         cp.public_arr AS public_arr, cp.public_dep AS public_dep,
         cp.forecast_arr AS forecast_arr, cp.forecast_dep AS forecast_dep,
         ${col("platform", flags.hasLiveFields, "NULL")} AS platform,
         ${col("planned_platform", flags.hasPlannedPlatform, "NULL")} AS planned_platform,
         ${col("platform_suppressed", flags.hasLiveFields, "0")} AS platform_suppressed,
         ${col("train_length", flags.hasLiveFields, "NULL")} AS train_length,
         ${col("live_run_date", flags.hasRunDateColumns, "NULL")} AS live_run_date
  FROM calling_points cp
  WHERE cp.service_guid IN (SELECT value FROM json_each(@guids))
  ORDER BY cp.service_guid, cp.seq`;
}

function s4Updates(flags: SchemaFlags): string {
  const runDate = flags.hasRunDateColumns ? "au.update_run_date" : "NULL";
  const tags = flags.hasEventTags ? "au.event_tags" : "NULL";
  const dateFilter = flags.hasRunDateColumns
    ? "AND (@dates IS NULL OR au.update_run_date IN (SELECT value FROM json_each(@dates)))"
    : "";
  return `
  SELECT au.service_guid AS service_guid, au.id AS id, au.update_type AS update_type,
         ${runDate} AS update_run_date, ${tags} AS event_tags, au.applied_at AS applied_at
  FROM applied_updates au
  WHERE au.service_guid IN (SELECT value FROM json_each(@guids))
  ${dateFilter}
  ORDER BY au.id`;
}

type Raw = Record<string, unknown>;

function text(value: unknown): string | null {
  return typeof value === "string" ? value : null;
}

function toDayRecord(raw: Raw): DayRecordRow {
  return {
    trainUid: String(raw.train_uid),
    runDate: String(raw.run_date),
    cancelled: raw.cancelled === 1,
    serviceGuid: String(raw.service_guid),
    originCrs: String(raw.origin_crs),
    destCrs: String(raw.dest_crs),
  };
}

function toCandidateStop(raw: Raw): CandidateStopRow {
  return {
    serviceGuid: String(raw.service_guid),
    seq: Number(raw.seq),
    crs: text(raw.crs),
    publicArr: text(raw.public_arr),
    publicDep: text(raw.public_dep),
    forecastArr: text(raw.forecast_arr),
    forecastDep: text(raw.forecast_dep),
    platform: text(raw.platform),
    plannedPlatform: text(raw.planned_platform),
    liveRunDate: text(raw.live_run_date),
  };
}

function toLiveStop(raw: Raw): LiveStopRow {
  return {
    serviceGuid: String(raw.service_guid),
    seq: Number(raw.seq),
    crs: text(raw.crs),
    publicArr: text(raw.public_arr),
    publicDep: text(raw.public_dep),
    forecastArr: text(raw.forecast_arr),
    forecastDep: text(raw.forecast_dep),
    platform: text(raw.platform),
    plannedPlatform: text(raw.planned_platform),
    platformSuppressed: raw.platform_suppressed === 1,
    trainLength: typeof raw.train_length === "number" ? raw.train_length : null,
    liveRunDate: text(raw.live_run_date),
  };
}

function toUpdate(raw: Raw): UpdateRow {
  return {
    serviceGuid: String(raw.service_guid),
    id: Number(raw.id),
    updateType: String(raw.update_type),
    updateRunDate: text(raw.update_run_date),
    eventTags: text(raw.event_tags),
    appliedAt: String(raw.applied_at),
  };
}

/** S1 and S2: the candidate schedules at one station, for the given run dates. */
export function readCandidates(
  db: BetterSqlite3.Database,
  flags: SchemaFlags,
  request: BoardRequestData,
): CandidateData {
  const bound = { dates: JSON.stringify(request.runDates), crs: request.crs };
  const dayRecords = (db.prepare(S1_DAY_RECORDS).all(bound) as Raw[]).map(toDayRecord);
  if (dayRecords.length === 0) {
    return { dayRecords, stops: [] };
  }
  const stops = (db.prepare(s2Stops(flags)).all(bound) as Raw[]).map(toCandidateStop);
  return { dayRecords, stops };
}

/** S3: every live column of every stop of the given schedules, in one statement. */
export function readLiveColumns(
  db: BetterSqlite3.Database,
  flags: SchemaFlags,
  serviceGuids: readonly string[],
): LiveStopRow[] {
  if (serviceGuids.length === 0) return [];
  const bound = { guids: JSON.stringify(serviceGuids) };
  return (db.prepare(s3Live(flags)).all(bound) as Raw[]).map(toLiveStop);
}

/**
 * S4: the recorded updates of the given schedules. `runDates` limits them to those recorded for
 * those run dates (null reads them all, as `/service` without a run date does).
 */
export function readUpdates(
  db: BetterSqlite3.Database,
  flags: SchemaFlags,
  serviceGuids: readonly string[],
  runDates: readonly string[] | null,
): UpdateRow[] {
  if (serviceGuids.length === 0) return [];
  const bound: Record<string, string | null> = {
    guids: JSON.stringify(serviceGuids),
  };
  if (flags.hasRunDateColumns) {
    bound.dates = runDates === null ? null : JSON.stringify(runDates);
  }
  return (db.prepare(s4Updates(flags)).all(bound) as Raw[]).map(toUpdate);
}

function distinct(values: readonly string[]): string[] {
  return [...new Set(values)];
}

/**
 * One read transaction for a whole board request: S1 and S2 for the candidates, then `choose` (pure)
 * names the rows to answer, then S3 and S4 for those rows only. At most four statements, whatever the
 * size of the station (NFR1.3).
 */
export function readBoardData<T>(
  db: BetterSqlite3.Database,
  flags: SchemaFlags,
  request: BoardRequestData,
  choose: (candidates: CandidateData) => { value: T; rows: readonly RowKey[] },
): BoardData<T> {
  const run = db.transaction((): BoardData<T> => {
    const candidates = readCandidates(db, flags, request);
    const chosen = choose(candidates);
    const guids = distinct(chosen.rows.map((row) => row.serviceGuid));
    const dates = distinct(chosen.rows.map((row) => row.runDate));
    const live = readLiveColumns(db, flags, guids);
    const updates = readUpdates(db, flags, guids, dates);
    return { value: chosen.value, live, updates };
  });
  return run();
}
