/**
 * The live overlay (BR5.4 to BR5.6): which stored live values a row may show, whether the row's run
 * date was deactivated, which event tags it carries, and the service-wide delay and status.
 * Pure: no clock, no database, no logging.
 *
 * `runDate` null means "no date filter": the stored values show whatever their run date (`/service`
 * without `runDate`, BR7.3).
 */
import type { EventTag } from "../eventTags.js";
import { minutesOf } from "./serviceDay.js";

export type StatusLabel = "cancelled" | "deactivated" | "delayed" | "on time";

/** The stored live columns of one stop, with the run date they were recorded for. */
export type StoredLive = {
  forecastArr: string | null;
  forecastDep: string | null;
  platform: string | null;
  plannedPlatform?: string | null;
  platformSuppressed: boolean;
  trainLength: number | null;
  liveRunDate: string | null;
};

/** The live values a row may show, after the run-date check. */
export type CheckedLive = {
  forecastArr: string | null;
  forecastDep: string | null;
  platform: string | null;
  plannedPlatform?: string | null;
  platformSuppressed: boolean;
  trainLength: number | null;
};

const NO_LIVE: CheckedLive = {
  forecastArr: null,
  forecastDep: null,
  platform: null,
  platformSuppressed: false,
  trainLength: null,
};

/**
 * True when a stop's recorded live values (forecasts, length, suppression) are for the row's run
 * date. A file without the run-date columns has no run dates, so nothing matches (BR5.7).
 */
export function liveApplies(liveRunDate: string | null, runDate: string | null): boolean {
  return runDate === null || liveRunDate === runDate;
}

/**
 * True when a stop's platform may show. The platform of a stop never updated is the schedule's own
 * (it has no run date and shows on every date); a platform recorded for another date is hidden.
 * A file without the run-date columns shows scheduled values only (BR5.7).
 */
export function platformShows(
  liveRunDate: string | null,
  runDate: string | null,
  hasRunDateColumns: boolean,
): boolean {
  if (runDate === null) return true;
  if (liveRunDate === runDate) return true;
  return liveRunDate === null && hasRunDateColumns;
}

/** Applies the run-date check to one stop's stored live values (BR5.4). */
export function checkLive(
  stored: StoredLive,
  runDate: string | null,
  hasRunDateColumns: boolean,
): CheckedLive {
  const applies = liveApplies(stored.liveRunDate, runDate);
  const platform = platformShows(stored.liveRunDate, runDate, hasRunDateColumns)
    ? stored.platform
    : (stored.plannedPlatform ?? null);
  if (!applies) return { ...NO_LIVE, platform };
  return {
    forecastArr: stored.forecastArr,
    forecastDep: stored.forecastDep,
    platform,
    platformSuppressed: stored.platformSuppressed,
    trainLength: stored.trainLength,
  };
}

function latenessMinutes(forecast: string, published: string): number {
  let late = minutesOf(forecast) - minutesOf(published);
  if (late < -720) late += 1440;
  if (late > 720) late -= 1440;
  return late;
}

/** The scheduled and forecast times of one public call. */
export type CallTimes = {
  publicArr: string | null;
  publicDep: string | null;
  forecastArr: string | null;
  forecastDep: string | null;
};

/**
 * The service's largest lateness over every call, of a date-checked forecast against the public time
 * of the same kind, the short way round midnight (BR5.6). Null when there is none; can be negative.
 * A forecast equal to its public time adds nothing.
 */
export function serviceDelayMinutes(calls: readonly CallTimes[]): number | null {
  let largest: number | null = null;
  for (const call of calls) {
    const pairs: Array<[string | null, string | null]> = [
      [call.forecastArr, call.publicArr],
      [call.forecastDep, call.publicDep],
    ];
    for (const [forecast, published] of pairs) {
      if (!forecast || !published || forecast === published) continue;
      const late = latenessMinutes(forecast, published);
      if (largest === null || late > largest) largest = late;
    }
  }
  return largest;
}

/** `statusLabel` and `problem` of a service (BR5.6). */
export function serviceStatus(
  cancelled: boolean,
  deactivated: boolean,
  delayMinutes: number | null,
): { statusLabel: StatusLabel; problem: boolean } {
  if (cancelled) return { statusLabel: "cancelled", problem: true };
  if (deactivated) return { statusLabel: "deactivated", problem: true };
  if (delayMinutes !== null) return { statusLabel: "delayed", problem: true };
  return { statusLabel: "on time", problem: false };
}

/** One recorded update, as far as the overlay reads it. */
export type RecordedUpdate = {
  updateType: string;
  updateRunDate: string | null;
  eventTags: string | null;
};

/** True when a deactivation was recorded for the row's own run date (BR5.5). */
export function deactivatedOn(updates: readonly RecordedUpdate[], runDate: string): boolean {
  return updates.some(
    (update) => update.updateType === "deactivated" && update.updateRunDate === runDate,
  );
}

/** The tags stored in one update's `event_tags` text; anything unreadable is no tags. */
export function parseEventTags(raw: string | null): EventTag[] {
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw) as unknown;
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((tag): tag is EventTag => typeof tag === "string");
  } catch {
    return [];
  }
}

/**
 * The event tags of a row: the tags of the updates recorded for its run date (all updates when
 * `runDate` is null), each once, in order of first appearance (BR5.3).
 */
export function eventTagsFor(
  updates: readonly RecordedUpdate[],
  runDate: string | null,
): EventTag[] {
  const seen = new Set<EventTag>();
  for (const update of updates) {
    if (runDate !== null && update.updateRunDate !== runDate) continue;
    for (const tag of parseEventTags(update.eventTags)) seen.add(tag);
  }
  return [...seen];
}
