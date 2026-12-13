// Shared board fixture loader (contract C4).
// Reads `board/reasons.json`, `board/cases/*.json` and `board/golden/*.json`, checks the shape
// written in docs/kdd/008-board-contract.md, and returns the result as data. A failed load is
// `{ ok: false, errors }`; the loader never throws for a bad fixture.

import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import path from "node:path";

export type Json = null | boolean | number | string | Json[] | { [key: string]: Json };
export type JsonObject = { [key: string]: Json };

export const SCOPES = ["server", "android", "web", "explore"] as const;
export type Scope = (typeof SCOPES)[number];

export type ClockNow = { date: string; time: string };

export type LiveValues = {
  runDate: string;
  forecastArr: string | null;
  forecastDep: string | null;
  platform: string | null;
  trainLength: number | null;
};

export type SyntheticStop = {
  crs: string;
  kind: "call" | "pass";
  publicArr: string | null;
  publicDep: string | null;
  platform: string | null;
  live?: LiveValues;
};

export type SyntheticService = {
  serviceGuid: string;
  trainUid: string;
  runDates: string[];
  cancelledOn: string[];
  deactivated: string[];
  eventTags: { runDate: string; tag: string }[];
  stops: SyntheticStop[];
};

export type StationSets = { geo: string[]; timetable: string[] };

export type BoardRequestSpec =
  | {
      kind: "board";
      crs: string;
      mode?: string;
      after?: string;
      before?: string;
      limit?: string;
      toCrs?: string;
    }
  | { kind: "service"; guid: string; runDate?: string };

export type ServerExpectedAnswer = { status: number; body: JsonObject };

export type AndroidExpectedRow = {
  key: string;
  scheduledHhmm: string | null;
  expectedHhmm: string | null;
  effectiveKey: number;
  cancelled: boolean;
  upcoming: boolean;
  section: "upcoming" | "earlier";
};

export type WebExpectedRow = {
  key: string;
  boardTime: string | null;
  cancelled: boolean;
  upcoming: boolean;
};

export type ExploreExpectedRow = { key: string; hhmm: string };

export type CaseExpected = {
  server?: ServerExpectedAnswer[];
  android?: {
    rows: AndroidExpectedRow[];
    emptyState?: string;
    plan?: JsonObject[];
    merged?: string[];
  };
  web?: { rows: WebExpectedRow[] };
  explore?: { rows: ExploreExpectedRow[] };
};

export type BoardCase = {
  caseId: string;
  description: string;
  scope: Scope[];
  now: ClockNow;
  cutover: string;
  rows: { services: SyntheticService[] } | { answer: JsonObject };
  stations?: StationSets;
  simulate?: { unavailable: string };
  requests: BoardRequestSpec[];
  expected: CaseExpected;
};

export const GOLDEN_STATUS_KINDS = ["ok", "empty", "bad-request", "not-found", "unavailable"] as const;
export type GoldenStatusKind = (typeof GOLDEN_STATUS_KINDS)[number];

export type GoldenInlineCase = {
  now: ClockNow;
  cutover: string;
  rows?: { services: SyntheticService[] };
};

export type GoldenResponse = {
  name: string;
  case: string | GoldenInlineCase;
  simulate?: { unavailable: string };
  request: { path: "/board" | "/service"; query: Record<string, string> };
  status: 200 | 400 | 404 | 503;
  statusKind: GoldenStatusKind;
  body: JsonObject;
};

export type FixtureLoadResult =
  | { ok: true; reasons: string[]; cases: BoardCase[]; golden: GoldenResponse[] }
  | { ok: false; errors: string[] };

export type ReasonsLoadResult =
  | { ok: true; reasons: string[] }
  | { ok: false; errors: string[] };

const CASE_ID = /^[a-z0-9]+(-[a-z0-9]+)*$/;
const YYMMDD = /^[0-9]{6}$/;
const HHMM = /^([01][0-9]|2[0-3])[0-5][0-9]$/;
const CRS = /^[A-Z]{3}$/;
const STATUS_BY_KIND: Record<GoldenStatusKind, number> = {
  ok: 200,
  empty: 200,
  "bad-request": 400,
  "not-found": 404,
  unavailable: 503,
};

function isRecord(v: unknown): v is Record<string, unknown> {
  return typeof v === "object" && v !== null && !Array.isArray(v);
}

function isStringOrNull(v: unknown): v is string | null {
  return v === null || typeof v === "string";
}

function isHhmmOrNull(v: unknown): boolean {
  return v === null || (typeof v === "string" && HHMM.test(v));
}

function isStringList(v: unknown): v is string[] {
  return Array.isArray(v) && v.every((x) => typeof x === "string");
}

function isRunDateList(v: unknown): v is string[] {
  return Array.isArray(v) && v.every((x) => typeof x === "string" && YYMMDD.test(x));
}

function isScope(v: unknown): v is Scope {
  return typeof v === "string" && (SCOPES as readonly string[]).includes(v);
}

function checkNow(v: unknown, at: string, errors: string[]): void {
  if (!isRecord(v) || typeof v["date"] !== "string" || !YYMMDD.test(v["date"])) {
    errors.push(`${at}: now.date must be YYMMDD`);
  }
  if (!isRecord(v) || typeof v["time"] !== "string" || !HHMM.test(v["time"])) {
    errors.push(`${at}: now.time must be HHMM`);
  }
}

function checkLive(v: unknown, at: string, errors: string[]): void {
  if (
    !isRecord(v) ||
    typeof v["runDate"] !== "string" ||
    !YYMMDD.test(v["runDate"]) ||
    !isHhmmOrNull(v["forecastArr"]) ||
    !isHhmmOrNull(v["forecastDep"]) ||
    !isStringOrNull(v["platform"]) ||
    !(v["trainLength"] === null || typeof v["trainLength"] === "number")
  ) {
    errors.push(`${at}: live must be { runDate, forecastArr, forecastDep, platform, trainLength }`);
  }
}

function checkStop(v: unknown, at: string, errors: string[]): void {
  if (
    !isRecord(v) ||
    typeof v["crs"] !== "string" ||
    !CRS.test(v["crs"]) ||
    (v["kind"] !== "call" && v["kind"] !== "pass") ||
    !isHhmmOrNull(v["publicArr"]) ||
    !isHhmmOrNull(v["publicDep"]) ||
    !isStringOrNull(v["platform"])
  ) {
    errors.push(`${at}: stop must be { crs, kind: call | pass, publicArr, publicDep, platform }`);
    return;
  }
  if (v["live"] !== undefined) checkLive(v["live"], `${at}.live`, errors);
}

function checkService(v: unknown, at: string, errors: string[]): void {
  if (
    !isRecord(v) ||
    typeof v["serviceGuid"] !== "string" ||
    typeof v["trainUid"] !== "string" ||
    !isRunDateList(v["runDates"]) ||
    !isRunDateList(v["cancelledOn"]) ||
    !isRunDateList(v["deactivated"]) ||
    !Array.isArray(v["eventTags"]) ||
    !Array.isArray(v["stops"])
  ) {
    errors.push(
      `${at}: service must be { serviceGuid, trainUid, runDates, cancelledOn, deactivated, eventTags, stops }`,
    );
    return;
  }
  for (const [i, tag] of v["eventTags"].entries()) {
    if (!isRecord(tag) || typeof tag["runDate"] !== "string" || !YYMMDD.test(tag["runDate"]) || typeof tag["tag"] !== "string") {
      errors.push(`${at}.eventTags[${i}]: must be { runDate, tag }`);
    }
  }
  for (const [i, stop] of v["stops"].entries()) checkStop(stop, `${at}.stops[${i}]`, errors);
}

function checkRequest(v: unknown, at: string, errors: string[]): void {
  if (!isRecord(v)) {
    errors.push(`${at}: request must be an object`);
    return;
  }
  if (v["kind"] === "board") {
    if (typeof v["crs"] !== "string") errors.push(`${at}: a board request needs crs`);
    for (const key of ["mode", "after", "before", "limit", "toCrs"]) {
      if (v[key] !== undefined && typeof v[key] !== "string") errors.push(`${at}: ${key} must be a string`);
    }
  } else if (v["kind"] === "service") {
    if (typeof v["guid"] !== "string") errors.push(`${at}: a service request needs guid`);
    if (v["runDate"] !== undefined && typeof v["runDate"] !== "string") errors.push(`${at}: runDate must be a string`);
  } else {
    errors.push(`${at}: request kind must be board or service`);
  }
}

function checkExpected(v: unknown, scope: readonly Scope[], requestCount: number, at: string, errors: string[]): void {
  if (!isRecord(v)) {
    errors.push(`${at}: expected must be an object`);
    return;
  }
  for (const key of Object.keys(v)) {
    if (!isScope(key)) errors.push(`${at}: expected.${key} is not a known scope`);
  }
  for (const s of scope) {
    if (v[s] === undefined) errors.push(`${at}: expected.${s} is missing for scope ${s}`);
  }
  const server = v["server"];
  if (server !== undefined) {
    if (!Array.isArray(server) || server.length !== requestCount) {
      errors.push(`${at}: expected.server must hold one { status, body } per request (${requestCount})`);
    } else {
      for (const [i, a] of server.entries()) {
        if (!isRecord(a) || typeof a["status"] !== "number" || !isRecord(a["body"])) {
          errors.push(`${at}: expected.server[${i}] must be { status, body }`);
        }
      }
    }
  }
  checkClientExpected(v, "android", at, errors, (row, rat) => {
    if (
      typeof row["key"] !== "string" ||
      !isHhmmOrNull(row["scheduledHhmm"]) ||
      !isHhmmOrNull(row["expectedHhmm"]) ||
      typeof row["effectiveKey"] !== "number" ||
      typeof row["cancelled"] !== "boolean" ||
      typeof row["upcoming"] !== "boolean" ||
      (row["section"] !== "upcoming" && row["section"] !== "earlier")
    ) {
      errors.push(`${rat}: android row must be { key, scheduledHhmm, expectedHhmm, effectiveKey, cancelled, upcoming, section }`);
    }
  });
  checkClientExpected(v, "web", at, errors, (row, rat) => {
    if (
      typeof row["key"] !== "string" ||
      !isHhmmOrNull(row["boardTime"]) ||
      typeof row["cancelled"] !== "boolean" ||
      typeof row["upcoming"] !== "boolean"
    ) {
      errors.push(`${rat}: web row must be { key, boardTime, cancelled, upcoming }`);
    }
  });
  checkClientExpected(v, "explore", at, errors, (row, rat) => {
    if (typeof row["key"] !== "string" || typeof row["hhmm"] !== "string" || !HHMM.test(row["hhmm"])) {
      errors.push(`${rat}: explore row must be { key, hhmm }`);
    }
  });
}

function checkClientExpected(
  expected: Record<string, unknown>,
  scope: "android" | "web" | "explore",
  at: string,
  errors: string[],
  checkRow: (row: Record<string, unknown>, rowAt: string) => void,
): void {
  const entry = expected[scope];
  if (entry === undefined) return;
  if (!isRecord(entry) || !Array.isArray(entry["rows"])) {
    errors.push(`${at}: expected.${scope} must hold a rows list`);
    return;
  }
  for (const [i, row] of entry["rows"].entries()) {
    if (!isRecord(row)) errors.push(`${at}: expected.${scope}.rows[${i}] must be an object`);
    else checkRow(row, `${at}: expected.${scope}.rows[${i}]`);
  }
  if (scope === "android") {
    if (entry["emptyState"] !== undefined && typeof entry["emptyState"] !== "string") {
      errors.push(`${at}: expected.android.emptyState must be a string`);
    }
    if (entry["merged"] !== undefined && !isStringList(entry["merged"])) {
      errors.push(`${at}: expected.android.merged must be a list of row keys`);
    }
    if (entry["plan"] !== undefined && !Array.isArray(entry["plan"])) {
      errors.push(`${at}: expected.android.plan must be a list`);
    }
  }
}

function checkScope(v: unknown, at: string, errors: string[]): Scope[] {
  if (!Array.isArray(v) || v.length === 0) {
    errors.push(`${at}: scope must be a non-empty list`);
    return [];
  }
  const out: Scope[] = [];
  for (const s of v) {
    if (isScope(s)) out.push(s);
    else errors.push(`${at}: unknown scope ${JSON.stringify(s)}; use one of ${SCOPES.join(", ")}`);
  }
  return out;
}

function checkRows(v: unknown, scope: readonly Scope[], at: string, errors: string[]): void {
  if (!isRecord(v)) {
    errors.push(`${at}: rows must be an object`);
    return;
  }
  const hasServices = v["services"] !== undefined;
  const hasAnswer = v["answer"] !== undefined;
  if (hasServices === hasAnswer) {
    errors.push(`${at}: rows must hold exactly one of services or answer`);
    return;
  }
  if (hasServices) {
    if (!Array.isArray(v["services"])) {
      errors.push(`${at}: rows.services must be a list`);
      return;
    }
    if (scope.some((s) => s !== "server")) errors.push(`${at}: rows.services is for scope server only`);
    for (const [i, s] of v["services"].entries()) checkService(s, `${at}: rows.services[${i}]`, errors);
  } else {
    if (!isRecord(v["answer"]) || !Array.isArray(v["answer"]["trains"])) {
      errors.push(`${at}: rows.answer must be a board answer with a trains list`);
    }
    if (scope.some((s) => s === "server")) errors.push(`${at}: rows.answer is for scopes android, web and explore only`);
  }
}

function checkStations(v: unknown, at: string, errors: string[]): void {
  if (!isRecord(v) || !isStringList(v["geo"]) || !isStringList(v["timetable"])) {
    errors.push(`${at}: stations must be { geo: [CRS], timetable: [CRS] }`);
    return;
  }
  for (const code of [...v["geo"], ...v["timetable"]]) {
    if (!CRS.test(code)) errors.push(`${at}: stations holds ${JSON.stringify(code)}, which is not a CRS`);
  }
}

function checkSimulate(v: unknown, reasons: readonly string[], at: string, errors: string[]): void {
  if (!isRecord(v) || typeof v["unavailable"] !== "string" || !reasons.includes(v["unavailable"])) {
    errors.push(`${at}: simulate.unavailable must be one of reasons.json (${reasons.join(", ")})`);
  }
}

function parseCase(raw: unknown, fileId: string, reasons: readonly string[], errors: string[]): BoardCase | null {
  const at = `cases/${fileId}.json`;
  const before = errors.length;
  if (!isRecord(raw)) {
    errors.push(`${at}: a case must be an object`);
    return null;
  }
  const caseId = raw["caseId"];
  if (typeof caseId !== "string" || !CASE_ID.test(caseId)) {
    errors.push(`${at}: caseId must be lowercase words joined by hyphens`);
  } else if (caseId !== fileId) {
    errors.push(`${at}: caseId "${caseId}" must equal the file name "${fileId}"`);
  }
  if (typeof raw["description"] !== "string" || raw["description"].trim() === "") {
    errors.push(`${at}: description must be a non-empty string`);
  }
  const scope = checkScope(raw["scope"], at, errors);
  checkNow(raw["now"], at, errors);
  if (typeof raw["cutover"] !== "string" || !HHMM.test(raw["cutover"])) errors.push(`${at}: cutover must be HHMM`);
  checkRows(raw["rows"], scope, at, errors);
  if (raw["stations"] !== undefined) {
    checkStations(raw["stations"], at, errors);
    if (scope.some((s) => s !== "server")) errors.push(`${at}: stations is for scope server only`);
  }
  if (raw["simulate"] !== undefined) {
    checkSimulate(raw["simulate"], reasons, at, errors);
    if (scope.some((s) => s !== "server")) errors.push(`${at}: simulate is for scope server only`);
  }
  const requests = raw["requests"];
  if (!Array.isArray(requests) || requests.length === 0) {
    errors.push(`${at}: requests must be a non-empty list`);
  } else {
    for (const [i, r] of requests.entries()) checkRequest(r, `${at}: requests[${i}]`, errors);
  }
  checkExpected(raw["expected"], scope, Array.isArray(requests) ? requests.length : 0, at, errors);
  return errors.length === before ? (raw as unknown as BoardCase) : null;
}

function checkGoldenCase(
  v: unknown,
  hasSimulate: boolean,
  caseIds: ReadonlySet<string>,
  at: string,
  errors: string[],
): void {
  if (typeof v === "string") {
    if (!caseIds.has(v)) errors.push(`${at}: case "${v}" is not a case in cases/`);
    return;
  }
  if (!isRecord(v)) {
    errors.push(`${at}: case must be a caseId or an inline { now, cutover, rows }`);
    return;
  }
  checkNow(v["now"], at, errors);
  if (typeof v["cutover"] !== "string" || !HHMM.test(v["cutover"])) errors.push(`${at}: cutover must be HHMM`);
  if (v["rows"] === undefined) {
    if (!hasSimulate) errors.push(`${at}: an inline case needs rows (or a simulate block in place of rows)`);
  } else {
    checkRows(v["rows"], ["server"], at, errors);
  }
}

function parseGolden(
  raw: unknown,
  fileId: string,
  caseIds: ReadonlySet<string>,
  reasons: readonly string[],
  errors: string[],
): GoldenResponse | null {
  const at = `golden/${fileId}.json`;
  const before = errors.length;
  if (!isRecord(raw)) {
    errors.push(`${at}: a golden response must be an object`);
    return null;
  }
  checkGoldenCase(raw["case"], raw["simulate"] !== undefined, caseIds, at, errors);
  if (raw["simulate"] !== undefined) checkSimulate(raw["simulate"], reasons, at, errors);
  const request = raw["request"];
  if (
    !isRecord(request) ||
    (request["path"] !== "/board" && request["path"] !== "/service") ||
    !isRecord(request["query"]) ||
    !Object.values(request["query"]).every((q) => typeof q === "string")
  ) {
    errors.push(`${at}: request must be { path: "/board" | "/service", query: { name: string } }`);
  }
  const status = raw["status"];
  if (status !== 200 && status !== 400 && status !== 404 && status !== 503) {
    errors.push(`${at}: status must be 200, 400, 404 or 503`);
  }
  const kind = raw["statusKind"];
  if (typeof kind !== "string" || !(GOLDEN_STATUS_KINDS as readonly string[]).includes(kind)) {
    errors.push(`${at}: statusKind must be one of ${GOLDEN_STATUS_KINDS.join(", ")}`);
  } else if (STATUS_BY_KIND[kind as GoldenStatusKind] !== status) {
    errors.push(`${at}: statusKind "${kind}" does not go with status ${String(status)}`);
  }
  const body = raw["body"];
  if (!isRecord(body)) {
    errors.push(`${at}: body must be the exact JSON body`);
  } else if (status === 503 && (typeof body["reason"] !== "string" || !reasons.includes(body["reason"]))) {
    errors.push(`${at}: a 503 body must carry a reason from reasons.json`);
  }
  if (errors.length !== before) return null;
  return { ...(raw as Record<string, unknown>), name: fileId } as unknown as GoldenResponse;
}

function readJsonFile(file: string, label: string, errors: string[]): unknown {
  try {
    return JSON.parse(readFileSync(file, "utf8")) as unknown;
  } catch (err) {
    errors.push(`${label}: cannot read as JSON (${(err as Error).message})`);
    return undefined;
  }
}

function jsonFilesIn(dir: string, label: string, errors: string[]): string[] {
  if (!existsSync(dir) || !statSync(dir).isDirectory()) {
    errors.push(`${label}: folder not found at ${dir}`);
    return [];
  }
  return readdirSync(dir)
    .filter((f) => f.endsWith(".json"))
    .sort();
}

/** Reads `reasons.json`: the one shared 503 reason list. */
export function loadReasons(dir: string): ReasonsLoadResult {
  const errors: string[] = [];
  const file = path.join(dir, "reasons.json");
  if (!existsSync(file)) return { ok: false, errors: [`reasons.json: not found in ${dir}`] };
  const raw = readJsonFile(file, "reasons.json", errors);
  if (raw !== undefined) {
    if (!isStringList(raw) || raw.length === 0 || raw.some((r) => r.trim() === "") || new Set(raw).size !== raw.length) {
      errors.push("reasons.json: must be a non-empty list of unique, non-empty strings");
    }
  }
  return errors.length > 0 ? { ok: false, errors } : { ok: true, reasons: raw as string[] };
}

/** Loads and validates the whole fixture folder (`reasons.json`, `cases/`, `golden/`). */
export function loadBoardFixture(dir: string): FixtureLoadResult {
  const errors: string[] = [];
  const reasonsResult = loadReasons(dir);
  const reasons = reasonsResult.ok ? reasonsResult.reasons : [];
  if (!reasonsResult.ok) errors.push(...reasonsResult.errors);

  const cases: BoardCase[] = [];
  const seen = new Set<string>();
  const caseDir = path.join(dir, "cases");
  for (const file of jsonFilesIn(caseDir, "cases", errors)) {
    const fileId = file.slice(0, -".json".length);
    const raw = readJsonFile(path.join(caseDir, file), `cases/${file}`, errors);
    if (raw === undefined) continue;
    if (isRecord(raw) && typeof raw["caseId"] === "string") {
      if (seen.has(raw["caseId"])) errors.push(`cases/${file}: caseId "${raw["caseId"]}" is used twice`);
      seen.add(raw["caseId"]);
    }
    const parsed = parseCase(raw, fileId, reasons, errors);
    if (parsed) cases.push(parsed);
  }

  const golden: GoldenResponse[] = [];
  const goldenDir = path.join(dir, "golden");
  for (const file of jsonFilesIn(goldenDir, "golden", errors)) {
    const fileId = file.slice(0, -".json".length);
    const raw = readJsonFile(path.join(goldenDir, file), `golden/${file}`, errors);
    if (raw === undefined) continue;
    const parsed = parseGolden(raw, fileId, seen, reasons, errors);
    if (parsed) golden.push(parsed);
  }

  return errors.length > 0 ? { ok: false, errors } : { ok: true, reasons, cases, golden };
}
