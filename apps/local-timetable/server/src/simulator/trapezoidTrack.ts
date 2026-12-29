import type { GeoIndex } from "../stationGeo.js";
import type { BundleStopSummary, TrackPoint } from "./bundleTypes.js";

const EARTH_RADIUS_M = 6_371_000;
const RAMP_FRACTION = 0.15;
const CRUISE_FRACTION = 0.7;
const SAMPLE_INTERVAL_MS = 1_000;
const DEFAULT_ALT_M = 50;

export type LegInputStop = {
  seq: number;
  tiploc: string;
  crs: string | null;
  publicArr: string | null;
  publicDep: string | null;
  arrEpochMs: number | null;
  depEpochMs: number | null;
};

export type TrackBuildResult = {
  stops: BundleStopSummary[];
  track: TrackPoint[];
  warnings: string[];
};

function toRad(deg: number): number {
  return (deg * Math.PI) / 180;
}

export function haversineMeters(
  lat1: number,
  lon1: number,
  lat2: number,
  lon2: number,
): number {
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLon / 2) ** 2;
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return EARTH_RADIUS_M * c;
}

/**
 * Trapezoidal speed profile fraction `s(u)` in `[0, 1]` and normalised speed `v(u)`
 * for normalized leg progress `u` in `[0, 1]`.
 *
 * Uses `15%` linear acceleration ramp, `70%` constant cruise, `15%` linear deceleration ramp.
 * Total integral of speed over `[0, 1]` equals `1.0`, so `vCruise = 1 / 0.85`.
 */
export function trapezoidalProfile(u: number): { progress: number; speedFactor: number } {
  const clamped = Math.max(0, Math.min(1, u));
  const r = RAMP_FRACTION;
  const cEnd = r + CRUISE_FRACTION; // 0.85
  const vCruise = 1 / (r + CRUISE_FRACTION); // 1 / 0.85

  if (clamped <= r) {
    const progress = (0.5 * vCruise * clamped * clamped) / r;
    const speedFactor = (vCruise * clamped) / r;
    return { progress, speedFactor };
  }
  if (clamped <= cEnd) {
    const progress = 0.5 * vCruise * r + vCruise * (clamped - r);
    return { progress, speedFactor: vCruise };
  }
  const rem = 1 - clamped;
  const progress = 1 - (0.5 * vCruise * rem * rem) / r;
  const speedFactor = (vCruise * rem) / r;
  return { progress, speedFactor };
}

/**
 * Build a GPX-ready trapezoidal track from ordered calling points.
 * Stops without a CRS or missing from `station-geo.json` are skipped with a warning.
 */
export function buildTrapezoidalTrack(
  rawStops: readonly LegInputStop[],
  geo: GeoIndex,
  options: {
    replayStartEpochMs?: number;
    sampleIntervalMs?: number;
    altM?: number;
  } = {},
): TrackBuildResult {
  const warnings: string[] = [];
  const sampleIntervalMs = options.sampleIntervalMs ?? SAMPLE_INTERVAL_MS;
  const altM = options.altM ?? DEFAULT_ALT_M;

  const stops: BundleStopSummary[] = rawStops.map((s) => {
    const crs = s.crs?.trim().toUpperCase() || null;
    const coords = crs ? geo.get(crs) : undefined;
    if (!crs) {
      warnings.push(`Skipped stop seq=${s.seq} tiploc=${s.tiploc}: missing CRS`);
    } else if (!coords) {
      warnings.push(`Skipped stop seq=${s.seq} crs=${crs} tiploc=${s.tiploc}: missing geo in station-geo.json`);
    }
    return {
      seq: s.seq,
      tiploc: s.tiploc,
      crs,
      publicArr: s.publicArr,
      publicDep: s.publicDep,
      arrEpochMs: s.arrEpochMs,
      depEpochMs: s.depEpochMs,
      lat: coords?.lat ?? null,
      lon: coords?.lon ?? null,
      skippedNoGeo: !coords,
    };
  });

  const geoStops = stops.filter(
    (s): s is BundleStopSummary & { lat: number; lon: number } =>
      !s.skippedNoGeo && s.lat !== null && s.lon !== null,
  );
  const track: TrackPoint[] = [];
  if (geoStops.length === 0) {
    warnings.push("No stops with coordinates found; generated empty GPX track.");
    return { stops, track, warnings };
  }

  // Pre-departure dwell at origin from replayStartEpochMs to first departure.
  const first = geoStops[0];
  const firstDep = first.depEpochMs ?? first.arrEpochMs ?? 0;
  const replayStart = options.replayStartEpochMs ?? firstDep - 5 * 60_000;
  if (firstDep > replayStart) {
    for (let t = replayStart; t < firstDep; t += sampleIntervalMs) {
      track.push({
        epochMs: t,
        lat: first.lat,
        lon: first.lon,
        altM,
        speedMps: 0,
        motion: "STILL",
        stopCrs: first.crs,
        legIndex: -1,
      });
    }
  }

  for (let i = 0; i < geoStops.length - 1; i++) {
    const from = geoStops[i];
    const to = geoStops[i + 1];
    const depMs = from.depEpochMs ?? from.arrEpochMs;
    const arrMs = to.arrEpochMs ?? to.depEpochMs;
    if (depMs === null || arrMs === null || arrMs <= depMs) {
      warnings.push(
        `Skipped leg ${from.crs ?? from.tiploc} -> ${to.crs ?? to.tiploc}: invalid timing (${depMs} -> ${arrMs})`,
      );
      continue;
    }

    const durationMs = arrMs - depMs;
    const durationSec = durationMs / 1000;
    const distM = haversineMeters(from.lat, from.lon, to.lat, to.lon);
    const avgSpeedMps = distM / durationSec;

    for (let t = depMs; t <= arrMs; t += sampleIntervalMs) {
      const u = (t - depMs) / durationMs;
      const { progress, speedFactor } = trapezoidalProfile(u);
      const lat = from.lat + (to.lat - from.lat) * progress;
      const lon = from.lon + (to.lon - from.lon) * progress;
      const speedMps = avgSpeedMps * speedFactor;
      const isEndpoint = t === depMs || t === arrMs;
      track.push({
        epochMs: t,
        lat,
        lon,
        altM,
        speedMps: isEndpoint ? 0 : speedMps,
        motion: isEndpoint ? "STILL" : "IN_VEHICLE",
        stopCrs: t === depMs ? from.crs : t === arrMs ? to.crs : null,
        legIndex: i,
      });
    }

    // Station dwell between arrival and next departure.
    const nextDepMs = to.depEpochMs;
    if (nextDepMs !== null && nextDepMs > arrMs) {
      for (let t = arrMs + sampleIntervalMs; t < nextDepMs; t += sampleIntervalMs) {
        track.push({
          epochMs: t,
          lat: to.lat,
          lon: to.lon,
          altM,
          speedMps: 0,
          motion: "STILL",
          stopCrs: to.crs,
          legIndex: i,
        });
      }
    }
  }

  return { stops, track, warnings };
}

function escapeXml(value: string): string {
  return value
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

/** Render track points to GPX 1.1 XML including `<speed>` extensions. */
export function renderGpx(name: string, track: readonly TrackPoint[]): string {
  const lines: string[] = [
    `<?xml version="1.0" encoding="UTF-8"?>`,
    `<gpx version="1.1" creator="uk-rail-tracker-simulator" xmlns="http://www.topografix.com/GPX/1/1">`,
    `  <trk>`,
    `    <name>${escapeXml(name)}</name>`,
    `    <trkseg>`,
  ];
  for (const pt of track) {
    const iso = new Date(pt.epochMs).toISOString();
    lines.push(
      `      <trkpt lat="${pt.lat.toFixed(6)}" lon="${pt.lon.toFixed(6)}"><ele>${pt.altM.toFixed(1)}</ele><time>${iso}</time><extensions><speed>${pt.speedMps.toFixed(2)}</speed><motion>${pt.motion}</motion></extensions></trkpt>`,
    );
  }
  lines.push(`    </trkseg>`, `  </trk>`, `</gpx>`, ``);
  return lines.join("\n");
}
