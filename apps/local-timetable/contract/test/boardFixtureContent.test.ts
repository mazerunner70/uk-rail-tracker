import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { buildCeilingCase, CEILING_CASE_ID } from "../scripts/generateCeilingCases.js";
import { loadBoardFixture, type BoardCase, type GoldenResponse } from "../src/boardFixture.js";

const here = path.dirname(fileURLToPath(import.meta.url));
const boardDir = path.resolve(here, "..", "board");

function loadReal(): { cases: BoardCase[]; golden: GoldenResponse[]; reasons: string[] } {
  const result = loadBoardFixture(boardDir);
  assert.equal(result.ok, true, result.ok ? "" : result.errors.join("\n"));
  if (!result.ok) throw new Error("unreachable");
  return result;
}

/** The cases AC5.9.1 names. */
const AC591_CASE_IDS = [
  "midnight-order",
  "past-cancelled-row",
  "equal-time-tie-break",
  "no-platform",
  "strict-modes",
  "next-60-min-2350",
  "service-day-0330",
  "clock-change-spring",
  "clock-change-autumn",
  "delayed-train-paging",
];

/** The rest of the C4 minimum list, one caseId (or more) for each item. */
const C4_MINIMUM_CASE_IDS = [
  "before-equals-cutover",
  "after-and-before-equal-cutover",
  "loop-calls-twice",
  "one-train-two-favourites",
  "delayed-0355-at-0400",
  "row-ceiling-cut",
  "delayed-call-past-before",
  "early-forecast-null-time",
  "next-date-instance",
  "date-selection",
  "mode-omitted",
  "unknown-crs",
  "to-crs-equals-crs",
  "known-station-no-calls",
  "pass-through-not-a-row",
  "two-run-dates-one-answer",
  "deactivated-one-run-date",
  "intermediate-stop-zero-one-field",
  "late-at-origin-on-time-here",
  "service-leaves-pass-through-out",
  "known-station-via-timetable",
  "unavailable-station-503",
  "update-for-next-run-date",
  "service-no-run-date",
  "legacy-mode",
];

// ---- A test-local reference of the time rules (C1 "Time rules"). It is written here on
// purpose, not imported, so that a slip in the hand-written expected values fails here.

function toMinutes(hhmm: string): number {
  return Number(hhmm.slice(0, 2)) * 60 + Number(hhmm.slice(2, 4));
}

/** Minutes since the cutover, in 0 to 1439. */
function serviceKey(hhmm: string, cutover: string): number {
  return (toMinutes(hhmm) - toMinutes(cutover) + 1440) % 1440;
}

/** Delay at the call: expected minus scheduled the short way round midnight; none or early is 0 (D14). */
function delayAtCall(scheduled: string, expected: string | null): number {
  if (expected === null) return 0;
  let d = (toMinutes(expected) - toMinutes(scheduled)) % 1440;
  if (d > 720) d -= 1440;
  if (d < -720) d += 1440;
  return d > 0 ? d : 0;
}

function effectiveKey(scheduled: string, expected: string | null, cutover: string): number {
  return serviceKey(scheduled, cutover) + delayAtCall(scheduled, expected);
}

/**
 * The web rows' "upcoming" flag is the same rule as Android's: the effective key (scheduled key plus
 * the delay at the call) is at or after the key of now. It is worked out from the answer row's own
 * public and forecast times (the web cases are departures cases), not from the board time, so an
 * early train that is still before its scheduled time stays upcoming.
 */
function webUpcoming(source: Record<string, unknown>, nowTime: string, cutover: string): boolean {
  const board = source["board"] as Record<string, string | null>;
  const scheduled = board["publicDep"] ?? board["publicArr"];
  assert.ok(scheduled, "a web row needs a public time");
  const expected = board["forecastDep"] ?? board["forecastArr"] ?? null;
  return effectiveKey(scheduled, expected, cutover) >= serviceKey(nowTime, cutover);
}

function answerRowKeys(answer: Record<string, unknown>): Map<string, Record<string, unknown>> {
  const trains = answer["trains"];
  assert.ok(Array.isArray(trains), "answer.trains must be a list");
  const out = new Map<string, Record<string, unknown>>();
  for (const t of trains as Record<string, unknown>[]) {
    const id = (t["serviceGuid"] ?? t["trainUid"]) as string;
    out.set(`${id}:${String(t["callIndex"])}`, t);
  }
  return out;
}

describe("the real board fixture folder (U1 content)", () => {
  it("loads with no errors", () => {
    const { cases, golden } = loadReal();
    assert.ok(cases.length > 0 && golden.length > 0);
  });

  it("holds every case AC5.9.1 names and every case of the C4 minimum list", () => {
    const ids = new Set(loadReal().cases.map((c) => c.caseId));
    const missing = [...AC591_CASE_IDS, ...C4_MINIMUM_CASE_IDS].filter((id) => !ids.has(id));
    assert.deepEqual(missing, []);
    const ceiling = loadReal().cases.find((c) => c.caseId === "row-ceiling-cut");
    const bodies = (ceiling?.expected.server ?? []).map((a) => a.body);
    assert.ok(bodies.some((b) => b["ceilingCut"] === true && b["appliedLimit"] === 200), "a window cut by the ceiling");
    assert.ok(
      (ceiling?.requests ?? []).some((r) => r.kind === "board" && r.limit === "500") &&
        bodies.some((b) => b["appliedLimit"] === 200 && b["ceilingCut"] === false),
      "a limit above the ceiling that is clamped",
    );
  });

  it("holds the four 503 reasons in reasons.json", () => {
    assert.deepEqual(loadReal().reasons, ["missing", "deleted", "locked", "older-schema"]);
  });

  it("holds every golden response kind of the C4 list", () => {
    const { golden, reasons } = loadReal();
    const kinds = new Set(golden.map((g) => g.statusKind));
    assert.deepEqual([...kinds].sort(), ["bad-request", "empty", "not-found", "ok", "unavailable"]);
    const names = new Set(golden.map((g) => g.name));
    for (const n of [
      "board-service-day-200",
      "board-service-day-empty-200",
      "board-legacy-200",
      "service-200",
      "service-404",
      "board-400-missing-crs",
      "board-400-unknown-crs",
      "board-400-unknown-tocrs",
      "board-400-tocrs-equals-crs",
      "board-400-invalid-mode",
      "board-400-invalid-after",
      "board-400-invalid-before",
      "board-400-after-later-than-before",
      "board-400-invalid-limit",
      "service-400-missing-guid",
      "service-400-invalid-run-date",
    ]) {
      assert.ok(names.has(n), `golden/${n}.json is missing`);
    }
    const legacy = golden.find((g) => g.name === "board-legacy-200");
    assert.deepEqual(Object.keys(legacy?.request.query ?? {}), ["crs"], "legacy mode sends no mode, after, before or limit");
    const unavailable = golden.filter((g) => g.statusKind === "unavailable").map((g) => g.simulate?.unavailable);
    assert.deepEqual([...unavailable].sort(), [...reasons].sort(), "one 503 golden per reason");
  });

  it("recomputes every android and web effectiveKey, order, upcoming flag and section", () => {
    const { cases } = loadReal();
    let androidRows = 0;
    let webRows = 0;
    for (const c of cases) {
      if (!("answer" in c.rows)) continue;
      const nowKey = serviceKey(c.now.time, c.cutover);
      const answer = answerRowKeys(c.rows.answer);
      const android = c.expected.android?.rows ?? [];
      const web = c.expected.web?.rows ?? [];
      for (const row of android) {
        androidRows += 1;
        assert.ok(answer.has(row.key), `${c.caseId}: android row ${row.key} is not in the answer`);
        if (row.scheduledHhmm === null) continue;
        const want = effectiveKey(row.scheduledHhmm, row.expectedHhmm, c.cutover);
        assert.equal(row.effectiveKey, want, `${c.caseId}: effectiveKey of ${row.key}`);
        assert.equal(row.upcoming, want >= nowKey, `${c.caseId}: upcoming of ${row.key}`);
        assert.equal(row.section, row.upcoming ? "upcoming" : "earlier", `${c.caseId}: section of ${row.key}`);
      }
      const scheduledKeys = android.flatMap((r) => (r.scheduledHhmm === null ? [] : [serviceKey(r.scheduledHhmm, c.cutover)]));
      const sorted = [...scheduledKeys].sort((a, b) => a - b);
      assert.deepEqual(scheduledKeys, sorted, `${c.caseId}: android rows are in service-day order of scheduled time`);
      for (const row of web) {
        webRows += 1;
        const source = answer.get(row.key);
        assert.ok(source, `${c.caseId}: web row ${row.key} is not in the answer`);
        assert.equal(row.boardTime, source["boardTime"], `${c.caseId}: boardTime of ${row.key}`);
        assert.equal(row.upcoming, webUpcoming(source, c.now.time, c.cutover), `${c.caseId}: web upcoming of ${row.key}`);
      }
      if (android.length > 0 && web.length > 0) {
        assert.deepEqual(web.map((r) => r.key), android.map((r) => r.key), `${c.caseId}: web and android show the same rows in the same order`);
      }
    }
    assert.ok(androidRows > 0 && webRows > 0, "the real folder has android and web rows to check");
  });

  it("keeps the generated row-ceiling-cut case equal to its generator", () => {
    const committed = readFileSync(path.join(boardDir, "cases", `${CEILING_CASE_ID}.json`), "utf8");
    assert.equal(committed, buildCeilingCase());
  });
});
