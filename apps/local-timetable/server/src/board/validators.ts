/**
 * Request validation for `/board` and `/service` (BR2.1 to BR2.6, BR7.1, NFR7.2 to NFR7.5).
 * Pure: it reads parameter values handed to it and touches no database, clock or log. Error text is
 * fixed wording and never repeats the request's own text.
 */
import { windowKeys } from "./serviceDay.js";
import type { BoardMode } from "./boardPipeline.js";

/** Anything that returns the first value of a query parameter, or null when it is absent. */
export type ParamSource = { get(name: string): string | null };

export type ErrorBody = { error: string };

export type BoardParams =
  | { kind: "legacy"; crs: string; toCrs?: string }
  | {
      kind: "serviceDay";
      crs: string;
      toCrs?: string;
      mode?: BoardMode;
      after?: string;
      before?: string;
      /** The requested limit as a number (not yet clamped to the ceiling). */
      limit?: number;
    };

export type BoardValidation =
  | { ok: true; params: BoardParams }
  | { ok: false; error: string };

export type ServiceParams = { guid: string; runDate?: string };

export type ServiceValidation =
  | { ok: true; params: ServiceParams }
  | { ok: false; error: string };

const CRS = /^[A-Z]{3}$/;
const HHMM = /^([01]\d|2[0-3])[0-5]\d$/;
const LIMIT = /^[1-9]\d{0,8}$/;
const RUN_DATE = /^\d{6}$/;
const SERVICE_DAY_PARAMS = ["mode", "after", "before", "limit"] as const;

/** The failure body of a 400, 404 or 500 (BR2.10). */
export function toErrorBody(error: string): ErrorBody {
  return { error };
}

function asMode(value: string): BoardMode | undefined {
  if (value === "departures" || value === "arrivals") return value;
  return undefined;
}

function trimmed(value: string | null): string {
  return value?.trim() ?? "";
}

function fail(error: string): { ok: false; error: string } {
  return { ok: false, error };
}

/** The parameters of a legacy `/board` request: a station and an optional destination filter. */
function legacyParams(crs: string, toCrs: string | undefined): BoardParams {
  return toCrs === undefined ? { kind: "legacy", crs } : { kind: "legacy", crs, toCrs };
}

/** The error for a bad `crs` or `toCrs` in a service-day request, or null when both are fine. */
function stationsError(crs: string, toCrs: string | undefined): string | null {
  if (!CRS.test(crs)) return "crs must be three upper-case letters";
  if (toCrs !== undefined && (!CRS.test(toCrs) || toCrs === crs)) {
    return "toCrs must be a different three-letter station code";
  }
  return null;
}

/** The error for a bad `after` or `before`, or for a window that runs backwards, or null. */
function windowError(afterRaw: string | null, beforeRaw: string | null, cutover: string): string | null {
  if (afterRaw !== null && !HHMM.test(afterRaw)) return "after must be HHMM";
  if (beforeRaw !== null && !HHMM.test(beforeRaw)) return "before must be HHMM";
  if (afterRaw === null || beforeRaw === null) return null;
  const window = windowKeys(afterRaw, beforeRaw, cutover);
  return window.end !== null && window.start > window.end ? "after must not be later than before" : null;
}

type ServiceDayInput = {
  crs: string;
  toCrs: string | undefined;
  mode: BoardMode | undefined;
  afterRaw: string | null;
  beforeRaw: string | null;
  limitRaw: string | null;
};

/** The validated service-day parameters; only the ones the request carried are present. */
function serviceDayParams(input: ServiceDayInput): BoardParams {
  const out: BoardParams = { kind: "serviceDay", crs: input.crs };
  if (input.toCrs !== undefined) out.toCrs = input.toCrs;
  if (input.mode !== undefined) out.mode = input.mode;
  if (input.afterRaw !== null) out.after = input.afterRaw;
  if (input.beforeRaw !== null) out.before = input.beforeRaw;
  if (input.limitRaw !== null) out.limit = Number(input.limitRaw);
  return out;
}

/** Checks the parameters of `/board` that need no database, and chooses the mode (BR2.1 to BR2.6). */
export function validateBoardParams(params: ParamSource, cutover: string): BoardValidation {
  const crs = trimmed(params.get("crs"));
  const toCrsRaw = trimmed(params.get("toCrs"));
  const toCrs = toCrsRaw === "" ? undefined : toCrsRaw;
  const serviceDay = SERVICE_DAY_PARAMS.some((name) => params.get(name) !== null);

  if (!serviceDay) {
    if (crs === "") return fail("crs required");
    return { ok: true, params: legacyParams(crs, toCrs) };
  }

  const stationProblem = stationsError(crs, toCrs);
  if (stationProblem !== null) return fail(stationProblem);

  const modeRaw = params.get("mode");
  const mode = modeRaw === null ? undefined : asMode(modeRaw);
  if (modeRaw !== null && mode === undefined) return fail("mode must be departures or arrivals");

  const afterRaw = params.get("after");
  const beforeRaw = params.get("before");
  const windowProblem = windowError(afterRaw, beforeRaw, cutover);
  if (windowProblem !== null) return fail(windowProblem);

  const limitRaw = params.get("limit");
  if (limitRaw !== null && !LIMIT.test(limitRaw)) return fail("limit must be a whole number from 1");

  return { ok: true, params: serviceDayParams({ crs, toCrs, mode, afterRaw, beforeRaw, limitRaw }) };
}

/** Checks the parameters of `/service` (BR7.1). */
export function validateServiceParams(params: ParamSource): ServiceValidation {
  const guid = trimmed(params.get("guid"));
  if (guid === "") return { ok: false, error: "guid required" };
  const runDate = params.get("runDate");
  if (runDate === null) return { ok: true, params: { guid } };
  if (!RUN_DATE.test(runDate)) return { ok: false, error: "runDate must be six digits" };
  return { ok: true, params: { guid, runDate } };
}
