/**
 * Self-contained simulator bundle types (KDD-012 / SCRUM-114).
 * Stored under `apps/local-timetable/bundles/<bundleId>/` (gitignored).
 */

export type BundleJourneyRow = {
  service_guid: string;
  train_uid: string;
  run_date: string;
  date_runs_to: string;
  days_run: string;
  origin_crs: string;
  dest_crs: string;
  origin_std: string;
  toc: string;
  stp_indicator: string;
  /** Always reset to `'published'` in clean pre-Kafka base schedule. */
  status: string;
};

export type BundleCallingPointRow = {
  service_guid: string;
  seq: number;
  tiploc: string;
  crs: string | null;
  public_arr: string | null;
  public_dep: string | null;
  /** Always reset to `null` in clean pre-Kafka base schedule. */
  forecast_arr: string | null;
  /** Always reset to `null` in clean pre-Kafka base schedule. */
  forecast_dep: string | null;
  /** Always reset to `planned_platform` in clean pre-Kafka base schedule. */
  platform: string | null;
  planned_platform: string | null;
  /** Always reset to `0` in clean pre-Kafka base schedule. */
  platform_suppressed: number;
  /** Always reset to `null` in clean pre-Kafka base schedule. */
  train_length: number | null;
  live_run_date: string | null;
  activity: string;
};

export type BundleServiceDayRow = {
  train_uid: string;
  calendar_date: string;
  service_guid: string | null;
  /** Always reset to `0` in clean pre-Kafka base schedule. */
  cancelled: number;
};

export type BundleServiceAliasRow = {
  alias_type: string;
  alias_value: string;
  service_guid: string;
};

export type BundleAppliedUpdateRow = {
  id: number;
  service_guid: string;
  update_type: "TS" | "schedule" | "deactivated";
  rid: string | null;
  /** Unwrapped PushPort item JSON (no `uR`/`sR` envelope). */
  payload_json: string;
  /** ISO-8601 UTC timestamp when the update was applied in the snapshot. */
  applied_at: string;
  source_offset: number | null;
  event_tags: string;
  update_run_date: string | null;
};

export type TrackPoint = {
  /** Epoch milliseconds (UTC) along the simulated run. */
  epochMs: number;
  lat: number;
  lon: number;
  altM: number;
  /** Speed in metres per second (`m/s`). */
  speedMps: number;
  /** Motion state synced with departure/cruise vs station dwell. */
  motion: "IN_VEHICLE" | "STILL";
  /** Nearest / active CRS stop when dwelling or arriving. */
  stopCrs: string | null;
  /** Leg index (`-1` during pre-departure dwell). */
  legIndex: number;
};

export type BundleStopSummary = {
  seq: number;
  tiploc: string;
  crs: string | null;
  publicArr: string | null;
  publicDep: string | null;
  arrEpochMs: number | null;
  depEpochMs: number | null;
  lat: number | null;
  lon: number | null;
  skippedNoGeo: boolean;
};

export type SimulatorBundle = {
  version: 1;
  bundleId: string;
  harvestedAt: string;
  sourceSqlite: string;
  target: {
    serviceGuid: string;
    trainUid: string;
    runDate: string;
    originCrs: string;
    destCrs: string;
    originStd: string;
    originDepEpochMs: number;
    destArrEpochMs: number;
    /** Replay starts 5 minutes before target origin departure. */
    replayStartEpochMs: number;
  };
  competingWindowMinutes: number;
  competingServiceGuids: string[];
  journeys: BundleJourneyRow[];
  callingPoints: BundleCallingPointRow[];
  serviceDays: BundleServiceDayRow[];
  serviceAliases: BundleServiceAliasRow[];
  appliedUpdates: BundleAppliedUpdateRow[];
  stops: BundleStopSummary[];
  track: TrackPoint[];
  warnings: string[];
};
