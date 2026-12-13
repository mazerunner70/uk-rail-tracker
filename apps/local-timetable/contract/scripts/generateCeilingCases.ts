// Generates board/cases/row-ceiling-cut.json, the one fixture case that needs more
// than 200 calls (the row ceiling). The other cases are written by hand.
//
// The expected values do not come from the server: they follow from the rules in
// the contract. Service i calls at SOL at 08:00 + i minutes, starts 15 minutes
// earlier at BHM and ends 15 minutes later at WVH; nothing is delayed, cancelled
// or live, and `now` (07:00) is before every origin, so no train has started.
//
// Run: pnpm --dir contract exec tsx scripts/generateCeilingCases.ts
// Re-running rewrites the file with the same content (test/boardFixtureContent.test.ts
// checks the committed file against this generator's output).

import { writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

export const CEILING_CASE_ID = "row-ceiling-cut";
const SERVICE_COUNT = 205;
const FIRST_CALL_MINUTE = 8 * 60;

function hhmm(minutes: number): string {
  const h = Math.floor(minutes / 60) % 24;
  const m = minutes % 60;
  return `${String(h).padStart(2, "0")}${String(m).padStart(2, "0")}`;
}

function guid(i: number): string {
  return `g-r${String(i).padStart(3, "0")}`;
}

function uid(i: number): string {
  return `U-R${String(i).padStart(3, "0")}`;
}

function serviceLine(i: number): string {
  const t = FIRST_CALL_MINUTE + i;
  const service = {
    serviceGuid: guid(i),
    trainUid: uid(i),
    runDates: ["261214"],
    cancelledOn: [],
    deactivated: [],
    eventTags: [],
    stops: [
      { crs: "BHM", kind: "call", publicArr: null, publicDep: hhmm(t - 15), platform: null },
      { crs: "SOL", kind: "call", publicArr: hhmm(t), publicDep: hhmm(t), platform: null },
      { crs: "WVH", kind: "call", publicArr: hhmm(t + 15), publicDep: null, platform: null },
    ],
  };
  return `      ${JSON.stringify(service)}`;
}

function rowLine(i: number): string {
  const t = hhmm(FIRST_CALL_MINUTE + i);
  const row = {
    serviceGuid: guid(i),
    trainUid: uid(i),
    runDate: "261214",
    callIndex: 0,
    originCrs: "BHM",
    destCrs: "WVH",
    statusLabel: "on time",
    problem: false,
    delayMinutes: null,
    reachedCrs: null,
    nextCrs: "BHM",
    boardTime: t,
    board: {
      publicArr: t,
      publicDep: t,
      forecastArr: null,
      forecastDep: null,
      arr: t,
      dep: t,
      platform: null,
      platformSuppressed: false,
      trainLength: null,
    },
    eventTags: [],
    nextCalls: [{ crs: "WVH", time: hhmm(FIRST_CALL_MINUTE + i + 15) }],
  };
  return `            ${JSON.stringify(row)}`;
}

function answer(
  first: number,
  last: number,
  flags: { hasMoreBefore: boolean; hasMoreAfter: boolean; earlierCount: number; appliedLimit: number; ceilingCut: boolean },
): string {
  const lines: string[] = [];
  for (let i = first; i <= last; i += 1) lines.push(rowLine(i));
  return [
    "      {",
    '        "status": 200,',
    '        "body": {',
    '          "calendarDate": "261214",',
    '          "serviceDate": "261214",',
    '          "cutover": "0400",',
    '          "crs": "SOL",',
    `          "hasMoreBefore": ${flags.hasMoreBefore},`,
    `          "hasMoreAfter": ${flags.hasMoreAfter},`,
    `          "earlierCount": ${flags.earlierCount},`,
    `          "appliedLimit": ${flags.appliedLimit},`,
    `          "ceilingCut": ${flags.ceilingCut},`,
    '          "trains": [',
    lines.join(",\n"),
    "          ]",
    "        }",
    "      }",
  ].join("\n");
}

export function buildCeilingCase(): string {
  const services: string[] = [];
  for (let i = 0; i < SERVICE_COUNT; i += 1) services.push(serviceLine(i));
  const description =
    "205 calls at SOL in the service day (08:00 to 11:24), more than the row ceiling of 200. " +
    "A request with no limit gets 200 rows with ceilingCut true, appliedLimit 200 and hasMoreAfter true. " +
    "A limit of 5 is the only reason rows are missing, so ceilingCut is false and appliedLimit is 5. " +
    "A limit of 500 is above the ceiling and is clamped to 200 (appliedLimit 200); the window 08:30 (inclusive) to " +
    "08:40 (exclusive) holds 10 rows, fewer than the ceiling, so ceilingCut is false; earlierCount counts the 30 rows " +
    "before the window start and is not capped.";
  return [
    "{",
    `  "caseId": "${CEILING_CASE_ID}",`,
    `  "description": ${JSON.stringify(description)},`,
    '  "scope": ["server"],',
    '  "now": { "date": "261214", "time": "0700" },',
    '  "cutover": "0400",',
    '  "rows": {',
    '    "services": [',
    services.join(",\n"),
    "    ]",
    "  },",
    '  "requests": [',
    '    { "kind": "board", "crs": "SOL", "mode": "departures" },',
    '    { "kind": "board", "crs": "SOL", "mode": "departures", "limit": "5" },',
    '    { "kind": "board", "crs": "SOL", "mode": "departures", "after": "0830", "before": "0840", "limit": "500" }',
    "  ],",
    '  "expected": {',
    '    "server": [',
    answer(0, 199, { hasMoreBefore: false, hasMoreAfter: true, earlierCount: 0, appliedLimit: 200, ceilingCut: true }) + ",",
    answer(0, 4, { hasMoreBefore: false, hasMoreAfter: true, earlierCount: 0, appliedLimit: 5, ceilingCut: false }) + ",",
    answer(30, 39, { hasMoreBefore: true, hasMoreAfter: true, earlierCount: 30, appliedLimit: 200, ceilingCut: false }),
    "    ]",
    "  }",
    "}",
    "",
  ].join("\n");
}

const isMain = process.argv[1] !== undefined && fileURLToPath(import.meta.url) === process.argv[1];
if (isMain) {
  const target = fileURLToPath(new URL(`../board/cases/${CEILING_CASE_ID}.json`, import.meta.url));
  writeFileSync(target, buildCeilingCase());
  process.stdout.write(`wrote ${target}\n`);
}
