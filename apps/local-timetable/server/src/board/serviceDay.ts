/**
 * The service day (BR3.1 to BR3.8, BR4.2, BR4.3). Pure: no clock, no database, no logging.
 * Terms follow KDD-008: a "key" is minutes since the cutover (0 to 1439), an "effective key" is
 * the key plus the delay at the call, a "physical time" is minutes since 00:00 of the run date with
 * one day added for each backward step of the scheduled times.
 */
import { formatYymmdd, parseYymmdd } from "../serviceDays.js";
import type { ClassifiedStop, PublicStop } from "./publicCall.js";

export const DEFAULT_CUTOVER = "0400";
const DAY = 1440;
const HHMM = /^([01][0-9]|2[0-3])[0-5][0-9]$/;
const HH_COLON_MM = /^([01][0-9]|2[0-3]):([0-5][0-9])$/;

/** True for a four-digit clock time, hour 00 to 23, minute 00 to 59. */
export function isHhmm(value: string): boolean {
  return HHMM.test(value);
}

/** Minutes since 00:00 of an `HHMM` clock time. */
export function minutesOf(hhmm: string): number {
  return Number(hhmm.slice(0, 2)) * 60 + Number(hhmm.slice(2, 4));
}

/**
 * Reads the `BOARD_CUTOVER` setting (BR3.1): `HH:MM` or `HHMM`, else `0400`. An unset value is
 * silent; a set but invalid value (including empty) calls `warn` once and falls back.
 */
export function parseCutover(raw: string | undefined, warn: (message: string) => void): string {
  if (raw === undefined) return DEFAULT_CUTOVER;
  const colon = HH_COLON_MM.exec(raw);
  if (colon) return `${raw.slice(0, 2)}${raw.slice(3, 5)}`;
  if (HHMM.test(raw)) return raw;
  warn(`BOARD_CUTOVER is not HH:MM or HHMM; using ${DEFAULT_CUTOVER}`);
  return DEFAULT_CUTOVER;
}

/** The date `days` after (or before, when negative) a `YYMMDD` date, by calendar arithmetic. */
export function addDays(yymmdd: string, days: number): string {
  const date = parseYymmdd(yymmdd);
  date.setUTCDate(date.getUTCDate() + days);
  return formatYymmdd(date);
}

/** Whole days since 1970-01-01 of a `YYMMDD` date. */
function dayNumber(yymmdd: string): number {
  return Math.round(parseYymmdd(yymmdd).getTime() / 86_400_000);
}

/** The service date: the calendar date, or the day before when now is before the cutover (BR3.2). */
export function serviceDateOf(calendarDate: string, nowHhmm: string, cutover: string): string {
  return minutesOf(nowHhmm) < minutesOf(cutover) ? addDays(calendarDate, -1) : calendarDate;
}

/** The run dates a service-day answer reads: S-1, S and S+1 (BR3.6, D-U2-2). */
export function runDatesOf(serviceDate: string): [string, string, string] {
  return [addDays(serviceDate, -1), serviceDate, addDays(serviceDate, 1)];
}

/** The service-day key of a clock time: minutes since the cutover, 0 to 1439 (BR3.3). */
export function serviceDayKey(hhmm: string, cutover: string): number {
  return (minutesOf(hhmm) - minutesOf(cutover) + DAY) % DAY;
}

export type KeyWindow = {
  /** Inclusive start key. */
  start: number;
  /** Exclusive end key, or null for no end. */
  end: number | null;
};

/** The window of a request on the effective key (BR3.4). */
export function windowKeys(
  after: string | undefined,
  before: string | undefined,
  cutover: string,
): KeyWindow {
  const start = after === undefined ? 0 : serviceDayKey(after, cutover);
  if (before === undefined) return { start, end: null };
  const end = before === cutover ? DAY : serviceDayKey(before, cutover);
  return { start, end };
}

/** True when the effective key lies in the window: start <= key and (no end or key < end). */
export function inWindow(effectiveKey: number, window: KeyWindow): boolean {
  return effectiveKey >= window.start && (window.end === null || effectiveKey < window.end);
}

/**
 * Gives each public call its physical times (BR3.5): the minutes since 00:00 of the run date, plus
 * 1440 for each time the scheduled times step backwards along the stop order. Only scheduled public
 * times are compared, arrival then departure of each call, so a forecast never makes a false day.
 */
export function withPhysicalTimes(calls: readonly ClassifiedStop[]): PublicStop[] {
  let offset = 0;
  let previous: number | null = null;
  const step = (hhmm: string | null): number | null => {
    if (hhmm === null) return null;
    const clock = minutesOf(hhmm);
    if (previous !== null && clock < previous) offset += DAY;
    previous = clock;
    return clock + offset;
  };
  return calls.map((call) => {
    const physicalArr = step(call.publicArr);
    const physicalDep = step(call.publicDep);
    return { ...call, physicalArr, physicalDep };
  });
}

/**
 * True when a call belongs to service day `serviceDate`: its physical time falls from that day at the
 * cutover up to, but not including, the next day at the cutover (BR3.6).
 */
export function inServiceDay(
  runDate: string,
  physicalMinutes: number,
  serviceDate: string,
  cutover: string,
): boolean {
  const absolute = dayNumber(runDate) * DAY + physicalMinutes;
  const start = dayNumber(serviceDate) * DAY + minutesOf(cutover);
  return absolute >= start && absolute < start + DAY;
}

/**
 * The delay at a call (BR4.2): expected minus scheduled, the short way round midnight, never below
 * zero; zero for a cancelled call or one with no date-checked forecast.
 */
export function delayAtCall(
  scheduledHhmm: string,
  expectedHhmm: string | null,
  cancelled: boolean,
): number {
  if (cancelled || expectedHhmm === null) return 0;
  let delta = minutesOf(expectedHhmm) - minutesOf(scheduledHhmm);
  if (delta > DAY / 2) delta -= DAY;
  if (delta < -DAY / 2) delta += DAY;
  return delta > 0 ? delta : 0;
}

/** The effective key of a call: the key of its scheduled time plus the delay at the call (BR4.3). */
export function effectiveKey(scheduledHhmm: string, delay: number, cutover: string): number {
  return serviceDayKey(scheduledHhmm, cutover) + delay;
}
