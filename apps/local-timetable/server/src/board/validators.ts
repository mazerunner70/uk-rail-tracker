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
const HHMM = /^([01][0-9]|2[0-3])[0-5][0-9]$/;
const LIMIT = /^[1-9][0-9]{0,8}$/;
const RUN_DATE = /^[0-9]{6}$/;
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

/** Checks the parameters of `/board` that need no database, and chooses the mode (BR2.1 to BR2.6). */
export function validateBoardParams(params: ParamSource, cutover: string): BoardValidation {
  const crs = trimmed(params.get("crs"));
  const toCrsRaw = trimmed(params.get("toCrs"));
  const toCrs = toCrsRaw === "" ? undefined : toCrsRaw;
  const serviceDay = SERVICE_DAY_PARAMS.some((name) => params.get(name) !== null);

  if (!serviceDay) {
    if (crs === "") return { ok: false, error: "crs required" };
    return { ok: true, params: toCrs === undefined ? { kind: "legacy", crs } : { kind: "legacy", crs, toCrs } };
  }

  if (!CRS.test(crs)) return { ok: false, error: "crs must be three upper-case letters" };
  if (toCrs !== undefined && (!CRS.test(toCrs) || toCrs === crs)) {
    return { ok: false, error: "toCrs must be a different three-letter station code" };
  }

  const modeRaw = params.get("mode");
  const mode = modeRaw === null ? undefined : asMode(modeRaw);
  if (modeRaw !== null && mode === undefined) {
    return { ok: false, error: "mode must be departures or arrivals" };
  }

  const afterRaw = params.get("after");
  const beforeRaw = params.get("before");
  if (afterRaw !== null && !HHMM.test(afterRaw)) return { ok: false, error: "after must be HHMM" };
  if (beforeRaw !== null && !HHMM.test(beforeRaw)) return { ok: false, error: "before must be HHMM" };
  if (afterRaw !== null && beforeRaw !== null) {
    const window = windowKeys(afterRaw, beforeRaw, cutover);
    if (window.end !== null && window.start > window.end) {
      return { ok: false, error: "after must not be later than before" };
    }
  }

  const limitRaw = params.get("limit");
  if (limitRaw !== null && !LIMIT.test(limitRaw)) {
    return { ok: false, error: "limit must be a whole number from 1" };
  }

  const out: BoardParams = { kind: "serviceDay", crs };
  if (toCrs !== undefined) out.toCrs = toCrs;
  if (mode !== undefined) out.mode = mode;
  if (afterRaw !== null) out.after = afterRaw;
  if (beforeRaw !== null) out.before = beforeRaw;
  if (limitRaw !== null) out.limit = Number(limitRaw);
  return { ok: true, params: out };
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
