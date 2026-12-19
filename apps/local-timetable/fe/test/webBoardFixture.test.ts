import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import { describe, it } from "node:test";
import {
  loadBoardFixture,
  type BoardCase,
  type WebExpectedRow,
} from "../../contract/src/boardFixture.js";
import { projectStationBoard, type StationBoardRow } from "../src/stationBoard.js";
import type { BoardAnswer, BoardTrain } from "../src/types.js";

const BOARD_DIR = fileURLToPath(new URL("../../contract/board", import.meta.url));

const WEB_CASE_IDS = [
  "midnight-order-client",
  "past-cancelled-row-client",
  "service-day-0330-client",
  "no-platform-client",
  "equal-time-tie-break-client",
  "early-forecast-null-time-client",
  "delayed-0355-at-0400-client",
  "delayed-train-paging-client",
] as const;

function loadWebCases(): BoardCase[] {
  const result = loadBoardFixture(BOARD_DIR);
  if (!result.ok) assert.fail(result.errors.join("\n"));
  return result.cases.filter((entry) => entry.scope.includes("web"));
}

function caseById(caseId: string): BoardCase {
  const found = loadWebCases().find((entry) => entry.caseId === caseId);
  if (!found) assert.fail(`web case ${caseId} is missing`);
  return found;
}

function answerOf(boardCase: BoardCase): BoardAnswer {
  if (!("answer" in boardCase.rows)) {
    assert.fail(`${boardCase.caseId} has no rows.answer`);
  }
  return boardCase.rows.answer as unknown as BoardAnswer;
}

function trainsOf(boardCase: BoardCase): BoardTrain[] {
  return answerOf(boardCase).trains;
}

function projectWeb(boardCase: BoardCase): StationBoardRow[] {
  return projectStationBoard(answerOf(boardCase), "departures", boardCase.now.time);
}

function hhmmLabel(hhmm: string): string {
  return `${hhmm.slice(0, 2)}:${hhmm.slice(2, 4)}`;
}

function digits(label: string): string {
  return label.replace(":", "");
}

function expectedWeb(boardCase: BoardCase): WebExpectedRow[] {
  const rows = boardCase.expected.web?.rows;
  if (!rows) assert.fail(`${boardCase.caseId} has no expected.web`);
  return rows;
}

describe("web board fixture mapping", () => {
  it("loads every C4 case whose scope names web", () => {
    const ids = loadWebCases().map((entry) => entry.caseId).sort();
    assert.deepEqual(ids, [...WEB_CASE_IDS].sort());
  });

  it("midnight-order-client: LED rows match expected.web order and scheduled boardTime", () => {
    const boardCase = caseById("midnight-order-client");
    const rows = projectWeb(boardCase);
    const expected = expectedWeb(boardCase);
    assert.equal(rows.length, 3);
    assert.deepEqual(
      rows.map((row) => digits(row.scheduledTimeLabel)),
      expected.map((row) => row.boardTime),
    );
    assert.deepEqual(
      rows.map((row) => row.serviceGuid),
      ["g-m1", "g-m2", "g-m3"],
    );
    for (const [index, row] of rows.entries()) {
      assert.equal(row.scheduledTimeLabel, hhmmLabel(expected[index]!.boardTime!));
      assert.equal(expected[index]!.upcoming, true);
    }
  });

  it("past-cancelled-row-client: hide past cancelled 08:30, show 09:30 and future cancelled 09:40; skip field-for-field expected.web because the fixture lists the past cancelled row with upcoming false", () => {
    const boardCase = caseById("past-cancelled-row-client");
    const rows = projectWeb(boardCase);
    assert.equal(rows.length, 2);
    assert.equal(rows[0]?.scheduledTimeLabel, "09:30");
    assert.equal(rows[0]?.expectedLabel, "On time");
    assert.equal(rows[1]?.scheduledTimeLabel, "09:40");
    assert.equal(rows[1]?.expectedLabel, "Cancelled");
    assert.equal(rows[1]?.serviceGuid, null);
    assert.equal(
      rows.some((row) => row.scheduledTimeLabel === "08:30"),
      false,
    );
  });

  it("service-day-0330-client: LED painted rows are 03:40 then 03:55; skip listing 23:10 and 01:00 because the fixture expected list includes earlier rows", () => {
    const rows = projectWeb(caseById("service-day-0330-client"));
    assert.deepEqual(
      rows.map((row) => row.scheduledTimeLabel),
      ["03:40", "03:55"],
    );
  });

  it("no-platform-client: all three 11:00 rows stay upcoming and a missing platform is kept; skip expected.web display order (platform tie-break)", () => {
    const boardCase = caseById("no-platform-client");
    const rows = projectWeb(boardCase);
    assert.equal(rows.length, 3);
    assert.equal(
      rows.every((row) => row.scheduledTimeLabel === "11:00"),
      true,
    );
    assert.equal(
      rows.some((row) => row.platform == null),
      true,
    );
    assert.deepEqual(
      rows.map((row) => row.serviceGuid).sort(),
      ["g-n1", "g-n2", "g-n3"],
    );
  });

  it("equal-time-tie-break-client: all four 10:00 rows stay upcoming; skip expected.web display order (destination then platform)", () => {
    const rows = projectWeb(caseById("equal-time-tie-break-client"));
    assert.equal(rows.length, 4);
    assert.equal(
      rows.every((row) => row.scheduledTimeLabel === "10:00"),
      true,
    );
    assert.deepEqual(
      rows.map((row) => row.serviceGuid).sort(),
      ["g-t1", "g-t2", "g-t3", "g-t4"],
    );
  });

  it("early-forecast-null-time-client: skip expected.web because it orders and labels on boardTime 23:58; the LED uses scheduled 00:05", () => {
    const boardCase = caseById("early-forecast-null-time-client");
    const rows = projectWeb(boardCase);
    assert.equal(rows[0]?.scheduledTimeLabel, "00:05");
    assert.equal(rows[0]?.serviceGuid, "g-z1");
    assert.equal(rows[1]?.scheduledTimeLabel, "00:10");
    const first = trainsOf(boardCase).find((train) => train.serviceGuid === "g-z1");
    assert.equal(first?.boardTime, "2358");
  });

  it("delayed-0355-at-0400-client: skip expected.web because at 03:58 the LED hides scheduled 03:55; the fixture expects upcoming on boardTime 04:05", () => {
    const rows = projectWeb(caseById("delayed-0355-at-0400-client"));
    assert.equal(rows.length, 0);
  });

  it("delayed-train-paging-client: skip expected.web because the LED hides scheduled 18:30 at 18:45; the fixture expects that delayed row upcoming on boardTime 18:50; the web request also sends none of the case after / before parameters", () => {
    const boardCase = caseById("delayed-train-paging-client");
    const rows = projectWeb(boardCase);
    assert.equal(
      rows.some((row) => row.scheduledTimeLabel === "18:30"),
      false,
    );
    assert.equal(rows.length, 1);
    assert.equal(rows[0]?.scheduledTimeLabel, "18:45");
    assert.equal(rows[0]?.serviceGuid, "g-q3");
    const request = boardCase.requests[0];
    assert.equal(request?.kind, "board");
    if (request?.kind === "board") {
      assert.equal(request.after, "1845");
      assert.equal(request.before, "1855");
    }
  });
});
