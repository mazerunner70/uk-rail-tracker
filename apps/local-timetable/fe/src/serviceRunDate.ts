import type { ApiClient } from "./apiClient.js";
import type { AskResult, ServiceDetail } from "./types.js";

const NIGHT_ENDS_HOUR = 4;

/**
 * Details of a service for the day it is running now. One schedule runs on many days, and without a
 * date the server mixes them: a train that finished yesterday reads as deactivated today.
 *
 * The run date is the day the train sets off, so in the small hours a train that crosses midnight
 * is yesterday's. The Android app has the same rule in `ServiceRunDate.kt`.
 */
export async function getCurrentService(
  api: Pick<ApiClient, "getService">,
  serviceGuid: string,
  now = new Date(),
): Promise<AskResult<ServiceDetail>> {
  const london = londonDay(now);
  const today = await api.getService(serviceGuid, runDate(london, 0));
  if (london.hour >= NIGHT_ENDS_HOUR) return today;
  if (!today.ok || !crossesMidnight(today.data)) return today;
  return api.getService(serviceGuid, runDate(london, -1));
}

type LondonDay = { year: number; month: number; day: number; hour: number };

function londonDay(now: Date): LondonDay {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Europe/London",
    year: "numeric",
    month: "numeric",
    day: "numeric",
    hour: "numeric",
    hourCycle: "h23",
  }).formatToParts(now);
  const read = (type: Intl.DateTimeFormatPartTypes) =>
    Number(parts.find((part) => part.type === type)?.value);
  return { year: read("year"), month: read("month"), day: read("day"), hour: read("hour") };
}

/** YYMMDD, moved by whole calendar days. */
function runDate(london: LondonDay, addDays: number): string {
  const day = new Date(Date.UTC(london.year, london.month - 1, london.day + addDays));
  return day.toISOString().slice(2, 10).replaceAll("-", "");
}

function crossesMidnight(detail: ServiceDetail): boolean {
  // 0000 means "no public time" here, not midnight. Four-digit times compare correctly as text.
  const times = detail.stops
    .map((stop) =>
      [stop.publicDep, stop.publicArr].find((time) => time && time !== "0000"),
    )
    .filter((time) => time !== undefined && time !== null);
  return times.length > 1 && times[0]! > times.at(-1)!;
}
