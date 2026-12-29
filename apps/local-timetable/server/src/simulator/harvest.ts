import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import BetterSqlite3 from "better-sqlite3";
import { loadStationGeo, type GeoIndex } from "../stationGeo.js";
import type {
  BundleAppliedUpdateRow,
  BundleCallingPointRow,
  BundleJourneyRow,
  BundleServiceAliasRow,
  BundleServiceDayRow,
  SimulatorBundle,
} from "./bundleTypes.js";
import { buildTrapezoidalTrack, renderGpx } from "./trapezoidTrack.js";

const DEFAULT_COMPETING_WINDOW_MINUTES = 30;
const REPLAY_LEAD_MS = 5 * 60_000;

export function defaultBundlesDir(): string {
  return (
    process.env.SIMULATOR_BUNDLES_DIR ??
    resolve(dirname(fileURLToPath(import.meta.url)), "..", "..", "..", "bundles")
  );
}

/** Parse `YYMMDD` + `HHMM` (or `HH:MM`) into UTC epoch ms (assuming Europe/London day reference). */
export function parseRunDateTimeMs(
  runDateYyMmDd: string,
  hhmm: string | null,
  dayOffset = 0,
): number | null {
  if (!hhmm || !/^\d{6}$/.test(runDateYyMmDd)) return null;
  const compact = hhmm.replace(":", "");
  if (!/^\d{4}$/.test(compact)) return null;
  const year = 2000 + Number(runDateYyMmDd.slice(0, 2));
  const month = Number(runDateYyMmDd.slice(2, 4)) - 1;
  const day = Number(runDateYyMmDd.slice(4, 6)) + dayOffset;
  const hour = Number(compact.slice(0, 2));
  const minute = Number(compact.slice(2, 4));
  return Date.UTC(year, month, day, hour, minute, 0, 0);
}

function hhmmToMinutes(hhmm: string | null): number | null {
  if (!hhmm) return null;
  const compact = hhmm.replace(":", "");
  if (!/^\d{4}$/.test(compact)) return null;
  return Number(compact.slice(0, 2)) * 60 + Number(compact.slice(2, 4));
}

function minutesDiffWrapped(a: number, b: number): number {
  const diff = Math.abs(a - b);
  return Math.min(diff, 1440 - diff);
}

function sanitizeBundleId(serviceGuid: string, runDate: string): string {
  const cleanGuid = serviceGuid.replace(/[^a-zA-Z0-9_-]/g, "_");
  return `${runDate}_${cleanGuid}`;
}

export type HarvestOptions = {
  sqlitePath: string;
  serviceGuid: string;
  runDate: string;
  competingWindowMinutes?: number;
  geo?: GeoIndex;
  nowIso?: () => string;
};

/**
 * Stage 1 Harvest: extract target service + competing services within `±30 min`
 * of each public calling point, reconstruct a clean pre-Kafka base schedule,
 * export `applied_updates` rows, and generate a trapezoidal GPX track.
 */
export function harvestBundle(options: HarvestOptions): SimulatorBundle {
  const competingWindowMinutes =
    options.competingWindowMinutes ?? DEFAULT_COMPETING_WINDOW_MINUTES;
  const geo = options.geo ?? loadStationGeo();
  const harvestedAt = (options.nowIso ?? (() => new Date().toISOString()))();

  const db = new BetterSqlite3(options.sqlitePath, { readonly: true });
  try {
    const targetJourney = db
      .prepare(
        `SELECT service_guid, train_uid, run_date, date_runs_to, days_run,
                origin_crs, dest_crs, origin_std, toc, stp_indicator, status
         FROM journeys
         WHERE service_guid = ?`,
      )
      .get(options.serviceGuid) as BundleJourneyRow | undefined;

    if (!targetJourney) {
      throw new Error(`Target service_guid not found: ${options.serviceGuid}`);
    }

    const targetCalls = db
      .prepare(
        `SELECT service_guid, seq, tiploc, crs, public_arr, public_dep,
                forecast_arr, forecast_dep, platform, planned_platform,
                platform_suppressed, train_length, live_run_date, activity
         FROM calling_points
         WHERE service_guid = ?
         ORDER BY seq ASC`,
      )
      .all(options.serviceGuid) as BundleCallingPointRow[];

    if (targetCalls.length === 0) {
      throw new Error(`No calling_points found for service_guid: ${options.serviceGuid}`);
    }

    // Find competing services calling at any target public CRS within ±window minutes.
    const competingSet = new Set<string>();
    const findAtCrs = db.prepare(
      `SELECT DISTINCT cp.service_guid, cp.public_arr, cp.public_dep
       FROM calling_points cp
       INNER JOIN service_day sd ON sd.service_guid = cp.service_guid
       WHERE cp.crs = ?
         AND sd.calendar_date = ?
         AND cp.service_guid != ?`,
    );

    for (const stop of targetCalls) {
      if (!stop.crs) continue;
      const targetMin = hhmmToMinutes(stop.public_dep ?? stop.public_arr);
      if (targetMin === null) continue;
      const rows = findAtCrs.all(
        stop.crs,
        options.runDate,
        options.serviceGuid,
      ) as Array<{ service_guid: string; public_arr: string | null; public_dep: string | null }>;
      for (const row of rows) {
        const otherMin = hhmmToMinutes(row.public_dep ?? row.public_arr);
        if (otherMin === null) continue;
        if (minutesDiffWrapped(targetMin, otherMin) <= competingWindowMinutes) {
          competingSet.add(row.service_guid);
        }
      }
    }

    const allGuids = [options.serviceGuid, ...Array.from(competingSet).sort((a, b) => a.localeCompare(b))];
    const placeholders = allGuids.map(() => "?").join(", ");

    // Reconstruct clean pre-Kafka base schedule.
    const journeys = (
      db
        .prepare(
          `SELECT service_guid, train_uid, run_date, date_runs_to, days_run,
                  origin_crs, dest_crs, origin_std, toc, stp_indicator, status
           FROM journeys
           WHERE service_guid IN (${placeholders})`,
        )
        .all(...allGuids) as BundleJourneyRow[]
    ).map((j) => ({ ...j, status: "published" }));

    const callingPoints = (
      db
        .prepare(
          `SELECT service_guid, seq, tiploc, crs, public_arr, public_dep,
                  forecast_arr, forecast_dep, platform, planned_platform,
                  platform_suppressed, train_length, live_run_date, activity
           FROM calling_points
           WHERE service_guid IN (${placeholders})
           ORDER BY service_guid ASC, seq ASC`,
        )
        .all(...allGuids) as BundleCallingPointRow[]
    ).map((cp) => ({
      ...cp,
      forecast_arr: null,
      forecast_dep: null,
      platform: cp.planned_platform,
      platform_suppressed: 0,
      train_length: null,
      live_run_date: null,
    }));

    const serviceDays = (
      db
        .prepare(
          `SELECT train_uid, calendar_date, service_guid, cancelled
           FROM service_day
           WHERE service_guid IN (${placeholders})
             AND calendar_date = ?`,
        )
        .all(...allGuids, options.runDate) as BundleServiceDayRow[]
    ).map((sd) => ({ ...sd, cancelled: 0 }));

    const serviceAliases = db
      .prepare(
        `SELECT alias_type, alias_value, service_guid
         FROM service_aliases
         WHERE service_guid IN (${placeholders})`,
      )
      .all(...allGuids) as BundleServiceAliasRow[];

    const appliedUpdates = db
      .prepare(
        `SELECT id, service_guid, update_type, rid, payload_json, applied_at,
                source_offset, event_tags, update_run_date
         FROM applied_updates
         WHERE service_guid IN (${placeholders})
           AND update_run_date = ?
         ORDER BY id ASC`,
      )
      .all(...allGuids, options.runDate) as BundleAppliedUpdateRow[];

    // Compute monotonically increasing epoch timestamps for target stops (handles midnight wrap).
    let dayOffset = 0;
    let prevMin: number | null = null;
    const stopInputs = targetCalls.map((cp) => {
      const arrMin = hhmmToMinutes(cp.public_arr);
      if (arrMin !== null && prevMin !== null && arrMin < prevMin) {
        dayOffset += 1;
      }
      if (arrMin !== null) prevMin = arrMin;
      const arrEpochMs = parseRunDateTimeMs(options.runDate, cp.public_arr, dayOffset);

      const depMin = hhmmToMinutes(cp.public_dep);
      if (depMin !== null && prevMin !== null && depMin < prevMin) {
        dayOffset += 1;
      }
      if (depMin !== null) prevMin = depMin;
      const depEpochMs = parseRunDateTimeMs(options.runDate, cp.public_dep, dayOffset);

      return {
        seq: cp.seq,
        tiploc: cp.tiploc,
        crs: cp.crs,
        publicArr: cp.public_arr,
        publicDep: cp.public_dep,
        arrEpochMs,
        depEpochMs,
      };
    });

    const firstStop = stopInputs[0];
    const lastStop = stopInputs[stopInputs.length - 1];
    const originDepEpochMs =
      firstStop?.depEpochMs ??
      firstStop?.arrEpochMs ??
      parseRunDateTimeMs(options.runDate, targetJourney.origin_std, 0);
    if (originDepEpochMs === null) {
      throw new Error(`Could not determine origin departure time for ${options.serviceGuid}`);
    }
    const destArrEpochMs =
      lastStop?.arrEpochMs ?? lastStop?.depEpochMs ?? originDepEpochMs;
    const replayStartEpochMs = originDepEpochMs - REPLAY_LEAD_MS;

    const { stops, track, warnings } = buildTrapezoidalTrack(stopInputs, geo, {
      replayStartEpochMs,
    });

    return {
      version: 1,
      bundleId: sanitizeBundleId(options.serviceGuid, options.runDate),
      harvestedAt,
      sourceSqlite: options.sqlitePath,
      target: {
        serviceGuid: options.serviceGuid,
        trainUid: targetJourney.train_uid,
        runDate: options.runDate,
        originCrs: targetJourney.origin_crs,
        destCrs: targetJourney.dest_crs,
        originStd: targetJourney.origin_std,
        originDepEpochMs,
        destArrEpochMs,
        replayStartEpochMs,
      },
      competingWindowMinutes,
      competingServiceGuids: Array.from(competingSet).sort((a, b) => a.localeCompare(b)),
      journeys,
      callingPoints,
      serviceDays,
      serviceAliases,
      appliedUpdates,
      stops,
      track,
      warnings,
    };
  } finally {
    db.close();
  }
}

export function writeBundleToDisk(
  bundle: SimulatorBundle,
  bundlesDir = defaultBundlesDir(),
): { bundleDir: string; bundleJsonPath: string; gpxPath: string } {
  const bundleDir = join(bundlesDir, bundle.bundleId);
  mkdirSync(bundleDir, { recursive: true });
  const bundleJsonPath = join(bundleDir, "bundle.json");
  const gpxPath = join(bundleDir, "track.gpx");
  writeFileSync(bundleJsonPath, JSON.stringify(bundle, null, 2), "utf8");
  writeFileSync(
    gpxPath,
    renderGpx(
      `${bundle.target.originCrs}-${bundle.target.destCrs} (${bundle.target.runDate})`,
      bundle.track,
    ),
    "utf8",
  );
  return { bundleDir, bundleJsonPath, gpxPath };
}

function parseArg(args: readonly string[], name: string): string | undefined {
  const idx = args.indexOf(name);
  if (idx === -1 || idx + 1 >= args.length) return undefined;
  return args[idx + 1];
}

function runCli(args: readonly string[]): void {
  const sqlitePath = parseArg(args, "--sqlite");
  const serviceGuid = parseArg(args, "--service-guid") ?? parseArg(args, "--guid");
  const runDate = parseArg(args, "--run-date");
  const outDir = parseArg(args, "--out") ?? defaultBundlesDir();
  const windowRaw = parseArg(args, "--window");
  const competingWindowMinutes = windowRaw ? Number(windowRaw) : DEFAULT_COMPETING_WINDOW_MINUTES;

  if (!sqlitePath || !serviceGuid || !runDate) {
    console.error(
      "Usage: harvest --sqlite <path> --service-guid <guid> --run-date <YYMMDD> [--window 30] [--out <dir>]",
    );
    process.exit(1);
  }

  const bundle = harvestBundle({
    sqlitePath,
    serviceGuid,
    runDate,
    competingWindowMinutes,
  });
  const written = writeBundleToDisk(bundle, outDir);
  console.log(`Harvested bundle: ${bundle.bundleId}`);
  console.log(`  Output: ${written.bundleDir}`);
  console.log(`  Competing services (±${competingWindowMinutes}m): ${bundle.competingServiceGuids.length}`);
  console.log(`  Applied updates: ${bundle.appliedUpdates.length}`);
  console.log(`  Track points: ${bundle.track.length}`);
  for (const warning of bundle.warnings) {
    console.warn(`  [warn] ${warning}`);
  }
}

const isDirectEntry =
  process.argv[1] !== undefined &&
  resolve(process.argv[1]) === resolve(fileURLToPath(import.meta.url));
if (isDirectEntry) {
  runCli(process.argv.slice(2));
}
