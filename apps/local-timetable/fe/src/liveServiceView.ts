/**
 * Pure TypeScript helpers for Release 0.7 Epic 3 (SCRUM-107):
 * - REST shareable URL parsing/building: `/service/:guid/:runDate` (SCRUM-109)
 * - Always-on 30s polling interval & freshness/staleness evaluation (SCRUM-110)
 * - Strictly read-only single-service state (SCRUM-108)
 */

export const SERVICE_POLL_INTERVAL_MS = 30_000;
export const FETCH_STALE_MS = SERVICE_POLL_INTERVAL_MS * 2; // 60s (2x poll interval)
export const FEED_STALE_MS = 5 * 60_000; // 5 min lastUpdatedAt threshold

export type ServiceRoute = {
  guid: string;
  runDate: string;
};

export type FreshnessReason = "none" | "fetch_timeout" | "feed_stale";

export type FreshnessState = {
  isStale: boolean;
  reason: FreshnessReason;
};

const SERVICE_PATH_RE = /^\/service\/([^/]+)\/([^/]+)\/?$/;

/**
 * Parses a REST shareable live service path `/service/:guid/:runDate`.
 */
export function parseServiceRoute(pathname: string): ServiceRoute | null {
  const match = SERVICE_PATH_RE.exec(pathname.trim());
  if (!match) return null;
  try {
    const guid = decodeURIComponent(match[1]).trim();
    const runDate = decodeURIComponent(match[2]).trim();
    if (!guid || !runDate) return null;
    return { guid, runDate };
  } catch {
    return null;
  }
}

/**
 * Builds the canonical REST shareable path `/service/:guid/:runDate`.
 */
export function buildServiceRoute(guid: string, runDate: string): string {
  return `/service/${encodeURIComponent(guid)}/${encodeURIComponent(runDate)}`;
}

/**
 * Evaluates whether the live service view should show a stale/offline badge:
 * - Stale if > 60s since the last successful fetch (2x poll interval), OR
 * - Stale if `lastUpdatedAt` is older than 5 min.
 */
export function evaluateFreshness(
  lastSuccessfulFetchMs: number | null,
  lastUpdatedAt: string | null,
  nowMs: number,
): FreshnessState {
  if (lastSuccessfulFetchMs === null || nowMs - lastSuccessfulFetchMs > FETCH_STALE_MS) {
    return { isStale: true, reason: "fetch_timeout" };
  }
  if (lastUpdatedAt !== null) {
    const updatedMs = Date.parse(lastUpdatedAt);
    if (Number.isFinite(updatedMs) && nowMs - updatedMs > FEED_STALE_MS) {
      return { isStale: true, reason: "feed_stale" };
    }
  }
  return { isStale: false, reason: "none" };
}
