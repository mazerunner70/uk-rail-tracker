import { existsSync, mkdtempSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import BetterSqlite3 from "better-sqlite3";
import { londonHhmm, londonYyymmdd, type LondonClock } from "../londonClock.js";
import { planOverlayWrite } from "../overlayPlan.js";
import { applyOverlayWrite, openOverlayWriter } from "../overlayWriter.js";
import type { PushPortItem, UpdateType } from "../pushPort.js";
import { SCHEMA_SQL } from "../sqliteSchema.js";
import type { EmulatorDriver } from "./adbDriver.js";
import type { SimulatorBundle, TrackPoint } from "./bundleTypes.js";
import { defaultBundlesDir } from "./harvest.js";

export type SimulatorRate = 0 | 1 | 5 | 20;

export type SimulatorState = {
  active: boolean;
  playing: boolean;
  bundleId: string | null;
  availableBundles: string[];
  rate: SimulatorRate;
  simulatedNowMs: number | null;
  simulatedIso: string | null;
  appliedUpdateCount: number;
  totalUpdateCount: number;
  currentStopCrs: string | null;
  currentSpeedMps: number;
  currentMotion: "IN_VEHICLE" | "STILL";
  nextStopCrs: string | null;
  adbDevice: string | null;
  adbWarning: string | null;
  warnings: string[];
};

export type SimulatorCoordinator = {
  /** Simulated `LondonClock` bound to the coordinator's current `simulatedNowMs`. */
  clock: LondonClock;
  /** Returns the `X-Simulated-Clock` header value while replay is active, else `null`. */
  clockHeaderValue: () => string | null;
  /** Path to the isolated temp SQLite file, or `null` when no bundle is loaded. */
  getSqlitePath: () => string | null;
  /** Open a read-only handle to the isolated simulator DB, or `null` when idle. */
  getDatabase: () => BetterSqlite3.Database | null;
  /** Snapshot for `/sim/state`. */
  getState: () => SimulatorState;
  /** Refresh list of bundle IDs from `bundlesDir`. */
  listBundles: () => string[];
  /** Select and seed a bundle into a fresh isolated in-memory SQLite DB. */
  loadBundle: (bundleId: string) => SimulatorState;
  /** Start or resume playback at the given rate (defaults to current rate or `1`). */
  start: (rate?: SimulatorRate) => SimulatorState;
  /** Pause playback (`rate = 0`). Replay remains active so the clock header stays frozen. */
  pause: () => SimulatorState;
  /** Change playback speed multiplier (`1`, `5`, `20`). */
  setRate: (rate: SimulatorRate) => SimulatorState;
  /** Re-seed the fresh isolated DB from the currently loaded bundle and rewind to `origin - 5m`. */
  reset: () => SimulatorState;
  /** Stop replay entirely so `X-Simulated-Clock` is omitted and Android resets to real time. */
  stop: () => SimulatorState;
  /** Jump forward to the next stop's arrival/departure timestamp and apply intervening updates. */
  jumpToNextStop: () => SimulatorState;
  /** Advance simulated clock manually (primarily for deterministic unit tests). */
  advanceTo: (targetEpochMs: number) => SimulatorState;
  /** Tear down timers and DB handle. */
  dispose: () => void;
};

const TICK_INTERVAL_MS = 250;

function parseAppliedAtMs(iso: string): number {
  const parsed = Date.parse(iso);
  return Number.isFinite(parsed) ? parsed : 0;
}

export function createSimulatorCoordinator(options: {
  bundlesDir?: string;
  adb?: EmulatorDriver;
  realNowMs?: () => number;
  autoTick?: boolean;
} = {}): SimulatorCoordinator {
  const bundlesDir = options.bundlesDir ?? defaultBundlesDir();
  const adb = options.adb;
  const realNowMs = options.realNowMs ?? (() => Date.now());
  const autoTick = options.autoTick ?? true;

  let db: BetterSqlite3.Database | null = null;
  let tempDir: string | null = null;
  let tempSqlitePath: string | null = null;
  let bundle: SimulatorBundle | null = null;
  let simulatedNowMs: number | null = null;
  let rate: SimulatorRate = 1;
  let active = false;
  let playing = false;
  let nextUpdateIdx = 0;
  let lastTrackIdx = -1;
  let currentTrackPoint: TrackPoint | null = null;
  let lastRealTickMs = realNowMs();
  let timer: ReturnType<typeof setInterval> | null = null;

  const listBundles = (): string[] => {
    if (!existsSync(bundlesDir)) return [];
    return readdirSync(bundlesDir, { withFileTypes: true })
      .filter((entry) => entry.isDirectory())
      .map((entry) => entry.name)
      .filter((name) => existsSync(join(bundlesDir, name, "bundle.json")))
      .sort();
  };

  const applyUpdatesUpTo = (upToMs: number): void => {
    if (!db || !bundle) return;
    while (nextUpdateIdx < bundle.appliedUpdates.length) {
      const row = bundle.appliedUpdates[nextUpdateIdx];
      const appliedAtMs = parseAppliedAtMs(row.applied_at);
      if (appliedAtMs > upToMs) break;
      const item = JSON.parse(row.payload_json) as PushPortItem;
      const write = planOverlayWrite(
        row.update_type as UpdateType,
        item,
        row.service_guid,
      );
      applyOverlayWrite(db, write, row.source_offset ?? row.id, row.applied_at);
      nextUpdateIdx += 1;
    }
  };

  const syncTrackTo = (targetMs: number, emitAdb: boolean): void => {
    if (!bundle || bundle.track.length === 0) return;
    let idx = Math.max(0, lastTrackIdx);
    if (bundle.track[idx].epochMs > targetMs) {
      idx = 0;
    }
    while (
      idx + 1 < bundle.track.length &&
      bundle.track[idx + 1].epochMs <= targetMs
    ) {
      idx += 1;
    }
    currentTrackPoint = bundle.track[idx];
    if (emitAdb && idx !== lastTrackIdx) {
      adb?.sendGeoFix(currentTrackPoint);
      adb?.sendMotion(currentTrackPoint.motion);
    }
    lastTrackIdx = idx;
  };

  const cleanupTempDb = (): void => {
    if (db) {
      db.close();
      db = null;
    }
    if (tempDir) {
      rmSync(tempDir, { recursive: true, force: true });
      tempDir = null;
      tempSqlitePath = null;
    }
  };

  const seedFromBundle = (loaded: SimulatorBundle): void => {
    cleanupTempDb();
    tempDir = mkdtempSync(join(tmpdir(), "ukrt-sim-"));
    tempSqlitePath = join(tempDir, "timetable-sim.sqlite");
    const fresh = new BetterSqlite3(tempSqlitePath);
    fresh.exec(SCHEMA_SQL);
    openOverlayWriter(fresh);

    const insertJourney = fresh.prepare(`
      INSERT INTO journeys (
        service_guid, train_uid, run_date, date_runs_to, days_run,
        origin_crs, dest_crs, origin_std, toc, stp_indicator, status
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `);
    const insertCall = fresh.prepare(`
      INSERT INTO calling_points (
        service_guid, seq, tiploc, crs, public_arr, public_dep,
        forecast_arr, forecast_dep, platform, planned_platform,
        platform_suppressed, train_length, live_run_date, activity
      ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `);
    const insertDay = fresh.prepare(`
      INSERT INTO service_day (train_uid, calendar_date, service_guid, cancelled)
      VALUES (?, ?, ?, ?)
    `);
    const insertAlias = fresh.prepare(`
      INSERT INTO service_aliases (alias_type, alias_value, service_guid)
      VALUES (?, ?, ?)
    `);

    const seedTx = fresh.transaction(() => {
      for (const j of loaded.journeys) {
        insertJourney.run(
          j.service_guid,
          j.train_uid,
          j.run_date,
          j.date_runs_to,
          j.days_run,
          j.origin_crs,
          j.dest_crs,
          j.origin_std,
          j.toc,
          j.stp_indicator,
          "published",
        );
      }
      for (const cp of loaded.callingPoints) {
        insertCall.run(
          cp.service_guid,
          cp.seq,
          cp.tiploc,
          cp.crs,
          cp.public_arr,
          cp.public_dep,
          null,
          null,
          cp.planned_platform,
          cp.planned_platform,
          0,
          null,
          null,
          cp.activity,
        );
      }
      for (const sd of loaded.serviceDays) {
        insertDay.run(sd.train_uid, sd.calendar_date, sd.service_guid, 0);
      }
      for (const alias of loaded.serviceAliases) {
        insertAlias.run(alias.alias_type, alias.alias_value, alias.service_guid);
      }
    });
    seedTx();

    db = fresh;
    bundle = loaded;
    simulatedNowMs = loaded.target.replayStartEpochMs;
    nextUpdateIdx = 0;
    lastTrackIdx = -1;
    currentTrackPoint = null;
    active = true;
    playing = false;
    lastRealTickMs = realNowMs();

    // Pre-apply any updates that occurred at or before replay start (`origin - 5 min`).
    applyUpdatesUpTo(simulatedNowMs);
    syncTrackTo(simulatedNowMs, false);
  };

  const stopTimer = (): void => {
    if (timer) {
      clearInterval(timer);
      timer = null;
    }
  };

  const ensureTimer = (): void => {
    if (!autoTick || timer) return;
    lastRealTickMs = realNowMs();
    timer = setInterval(() => {
      if (!playing || !active || simulatedNowMs === null || rate === 0) {
        lastRealTickMs = realNowMs();
        return;
      }
      const nowReal = realNowMs();
      const elapsedReal = Math.max(0, nowReal - lastRealTickMs);
      lastRealTickMs = nowReal;
      const nextSim = simulatedNowMs + elapsedReal * rate;
      simulatedNowMs = nextSim;
      applyUpdatesUpTo(nextSim);
      syncTrackTo(nextSim, true);
    }, TICK_INTERVAL_MS);
    timer.unref?.();
  };

  const nextStopCrs = (): string | null => {
    if (!bundle || simulatedNowMs === null) return null;
    const stop = bundle.stops.find((s) => {
      const t = s.arrEpochMs ?? s.depEpochMs;
      return t !== null && t > simulatedNowMs!;
    });
    return stop?.crs ?? null;
  };

  const getState = (): SimulatorState => ({
    active,
    playing,
    bundleId: bundle?.bundleId ?? null,
    availableBundles: listBundles(),
    rate: playing ? rate : 0,
    simulatedNowMs,
    simulatedIso: simulatedNowMs !== null ? new Date(simulatedNowMs).toISOString() : null,
    appliedUpdateCount: nextUpdateIdx,
    totalUpdateCount: bundle?.appliedUpdates.length ?? 0,
    currentStopCrs: currentTrackPoint?.stopCrs ?? null,
    currentSpeedMps: currentTrackPoint?.speedMps ?? 0,
    currentMotion: currentTrackPoint?.motion ?? "STILL",
    nextStopCrs: nextStopCrs(),
    adbDevice: adb?.deviceSerial() ?? null,
    adbWarning: adb?.lastWarning() ?? null,
    warnings: bundle?.warnings ?? [],
  });

  const loadBundle = (bundleId: string): SimulatorState => {
    const filePath = join(bundlesDir, bundleId, "bundle.json");
    if (!existsSync(filePath)) {
      throw new Error(`Bundle not found: ${bundleId}`);
    }
    const parsed = JSON.parse(readFileSync(filePath, "utf8")) as SimulatorBundle;
    seedFromBundle(parsed);
    return getState();
  };

  const start = (requestedRate?: SimulatorRate): SimulatorState => {
    if (!bundle) {
      throw new Error("No bundle loaded");
    }
    if (requestedRate !== undefined) {
      rate = requestedRate === 0 ? 1 : requestedRate;
    } else if (rate === 0) {
      rate = 1;
    }
    active = true;
    playing = true;
    lastRealTickMs = realNowMs();
    if (currentTrackPoint) {
      adb?.sendGeoFix(currentTrackPoint);
      adb?.sendMotion(currentTrackPoint.motion);
    }
    ensureTimer();
    return getState();
  };

  const pause = (): SimulatorState => {
    playing = false;
    return getState();
  };

  const setRate = (nextRate: SimulatorRate): SimulatorState => {
    if (nextRate === 0) {
      playing = false;
      return getState();
    }
    rate = nextRate;
    lastRealTickMs = realNowMs();
    return getState();
  };

  const reset = (): SimulatorState => {
    if (!bundle) {
      throw new Error("No bundle loaded");
    }
    seedFromBundle(bundle);
    return getState();
  };

  const stop = (): SimulatorState => {
    playing = false;
    active = false;
    stopTimer();
    return getState();
  };

  const advanceTo = (targetEpochMs: number): SimulatorState => {
    if (!bundle) {
      throw new Error("No bundle loaded");
    }
    simulatedNowMs = targetEpochMs;
    applyUpdatesUpTo(targetEpochMs);
    syncTrackTo(targetEpochMs, true);
    return getState();
  };

  const jumpToNextStop = (): SimulatorState => {
    if (!bundle || simulatedNowMs === null) {
      throw new Error("No bundle loaded");
    }
    const next = bundle.stops.find((s) => {
      const t = s.arrEpochMs ?? s.depEpochMs;
      return t !== null && t > simulatedNowMs!;
    });
    if (!next) {
      return getState();
    }
    const targetMs = next.arrEpochMs ?? next.depEpochMs!;
    return advanceTo(targetMs);
  };

  const clock: LondonClock = {
    calendarYyymmdd: () =>
      londonYyymmdd(new Date(simulatedNowMs ?? realNowMs())),
    nowHhmm: () => londonHhmm(new Date(simulatedNowMs ?? realNowMs())),
  };

  const clockHeaderValue = (): string | null => {
    if (!active || simulatedNowMs === null) return null;
    const effectiveRate = playing ? rate : 0;
    return `${Math.round(simulatedNowMs)}; rate=${effectiveRate}`;
  };

  return {
    clock,
    clockHeaderValue,
    getSqlitePath: () => tempSqlitePath,
    getDatabase: () => db,
    getState,
    listBundles,
    loadBundle,
    start,
    pause,
    setRate,
    reset,
    stop,
    jumpToNextStop,
    advanceTo,
    dispose: () => {
      stopTimer();
      cleanupTempDb();
    },
  };
}
