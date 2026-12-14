import type BetterSqlite3 from "better-sqlite3";
import type { SyntheticService } from "../../../contract/src/boardFixture.js";
import { createTempDb, OLD_SCHEMA_SQL, type TempDb } from "./helpers.js";

export type { SyntheticService };

export type BuildOptions = {
  /** Build the file as the code before this release wrote it: no run-date columns. */
  oldSchema?: boolean;
  /** The `feed_meta` generation parts. */
  generation?: { loadDay: string; hdSequence: string; loadedAt: string };
};

const DEFAULT_GENERATION = { loadDay: "20261214", hdSequence: "991", loadedAt: "2026-12-14T03:00:00.000Z" };

function minRunDate(service: SyntheticService): string {
  return [...service.runDates, ...service.cancelledOn].sort()[0] ?? "261214";
}

function maxRunDate(service: SyntheticService): string {
  return [...service.runDates, ...service.cancelledOn].sort().at(-1) ?? "261214";
}

/**
 * Writes synthetic services into an open timetable database, the way the fixture's `rows.services`
 * describe them. A stop's `platform` is stored as the stop's platform; a stop's `live` values are
 * stored with their run date, and a live platform replaces the stop's own platform.
 */
export function insertServices(
  db: BetterSqlite3.Database,
  services: readonly SyntheticService[],
  options: BuildOptions = {},
): void {
  const withRunDates = options.oldSchema !== true;
  const insertJourney = db.prepare(
    `INSERT INTO journeys (service_guid, train_uid, run_date, date_runs_to, days_run,
       origin_crs, dest_crs, origin_std, toc, stp_indicator, status)
     VALUES (?, ?, ?, ?, '1111111', ?, ?, ?, 'LM', 'P', ?)`,
  );
  const insertStop = withRunDates
    ? db.prepare(
        `INSERT INTO calling_points (service_guid, seq, tiploc, crs, public_arr, public_dep,
           forecast_arr, forecast_dep, platform, platform_suppressed, train_length, live_run_date, activity)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?)`,
      )
    : db.prepare(
        `INSERT INTO calling_points (service_guid, seq, tiploc, crs, public_arr, public_dep,
           forecast_arr, forecast_dep, platform, platform_suppressed, train_length, activity)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)`,
      );
  const insertDay = db.prepare(
    `INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled) VALUES (?, ?, ?, ?)`,
  );
  const insertUpdate = withRunDates
    ? db.prepare(
        `INSERT INTO applied_updates (service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags, update_run_date)
         VALUES (?, ?, NULL, '{}', ?, 0, ?, ?)`,
      )
    : db.prepare(
        `INSERT INTO applied_updates (service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags)
         VALUES (?, ?, NULL, '{}', ?, 0, ?)`,
      );

  const write = db.transaction(() => {
    for (const service of services) {
      const first = service.stops[0];
      const last = service.stops[service.stops.length - 1];
      insertJourney.run(
        service.serviceGuid,
        service.trainUid,
        minRunDate(service),
        maxRunDate(service),
        first?.crs ?? "AAA",
        last?.crs ?? "ZZZ",
        first?.publicDep ?? "0000",
        service.deactivated.length > 0 ? "deactivated" : "published",
      );
      service.stops.forEach((stop, seq) => {
        const live = stop.live;
        const times = stop.kind === "pass" ? [null, null] : [stop.publicArr, stop.publicDep];
        const common = [
          service.serviceGuid,
          seq,
          `TIP${seq}${stop.crs}`,
          stop.crs,
          times[0],
          times[1],
          live?.forecastArr ?? null,
          live?.forecastDep ?? null,
          live?.platform ?? stop.platform,
          live?.trainLength ?? null,
        ];
        const activity = stop.kind === "pass" ? "pass" : "call";
        if (withRunDates) insertStop.run(...common, live?.runDate ?? null, activity);
        else insertStop.run(...common, activity);
      });
      for (const runDate of new Set([...service.runDates, ...service.cancelledOn])) {
        insertDay.run(
          service.trainUid,
          runDate,
          service.serviceGuid,
          service.cancelledOn.includes(runDate) ? 1 : 0,
        );
      }
      for (const runDate of service.deactivated) {
        const args = [service.serviceGuid, "deactivated", "2026-12-14T00:00:00.000Z", "[]"];
        if (withRunDates) insertUpdate.run(...args, runDate);
        else insertUpdate.run(...args);
      }
      for (const { runDate, tag } of service.eventTags) {
        const args = [service.serviceGuid, "TS", "2026-12-14T00:00:01.000Z", JSON.stringify([tag])];
        if (withRunDates) insertUpdate.run(...args, runDate);
        else insertUpdate.run(...args);
      }
    }
  });
  write();
}

export function insertGeneration(
  db: BetterSqlite3.Database,
  generation = DEFAULT_GENERATION,
): void {
  db.prepare(`INSERT OR REPLACE INTO feed_meta (key, value) VALUES ('load_day', ?)`).run(generation.loadDay);
  db.prepare(`INSERT OR REPLACE INTO feed_meta (key, value) VALUES ('hd_sequence', ?)`).run(generation.hdSequence);
  db.prepare(`INSERT OR REPLACE INTO feed_meta (key, value) VALUES ('loaded_at', ?)`).run(generation.loadedAt);
}

/** A throwaway timetable file holding the services, closed and ready to be opened by the reader. */
export async function createSyntheticTimetable(
  services: readonly SyntheticService[],
  options: BuildOptions = {},
): Promise<TempDb> {
  const temp = await createTempDb(options.oldSchema === true ? OLD_SCHEMA_SQL : undefined);
  insertGeneration(temp.db, options.generation ?? DEFAULT_GENERATION);
  insertServices(temp.db, services, options);
  temp.db.close();
  return temp;
}

/** A small service: a straight run through the given stops, all public calls. */
export function simpleService(options: {
  guid: string;
  runDates: string[];
  times: ReadonlyArray<{ crs: string; arr: string | null; dep: string | null }>;
  cancelledOn?: string[];
}): SyntheticService {
  return {
    serviceGuid: options.guid,
    trainUid: `U-${options.guid}`,
    runDates: options.runDates,
    cancelledOn: options.cancelledOn ?? [],
    deactivated: [],
    eventTags: [],
    stops: options.times.map((t) => ({
      crs: t.crs,
      kind: "call" as const,
      publicArr: t.arr,
      publicDep: t.dep,
      platform: null,
    })),
  };
}
