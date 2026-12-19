import type { BoardAnswer, BoardStopTimes, BoardTrain, StatusLabel } from "./types.js";
import { hhmm4 } from "./serviceLabel.js";

export type BoardMode = "departures" | "arrivals";

export const BOARD_ROW_LIMIT = 4;

export type StationBoardRow = {
  serviceGuid: string | null;
  placeCrs: string;
  scheduledTimeLabel: string;
  expectedLabel: string;
  platform: string | null;
  status: StatusLabel;
  /** Digits-only HHMM used for sort / upcoming filter. */
  sortHhmm: string;
};

function firstNonBlank(...values: Array<string | null | undefined>): string | null {
  for (const value of values) {
    if (value == null) continue;
    const trimmed = value.trim();
    if (trimmed) return trimmed;
  }
  return null;
}

function effectivePlatform(board: BoardStopTimes): string | null {
  if (board.platformSuppressed) return null;
  if (board.platform == null || board.platform.trim() === "") return null;
  return board.platform.trim();
}

/** Format digits HHMM (or HH:MM) as HH:MM for the LED board. */
export function boardClockLabel(value: string | null | undefined): string {
  const digits = hhmm4(value);
  if (!digits) return "—";
  return `${digits.slice(0, 2)}:${digits.slice(2, 4)}`;
}

function scheduledLabel(board: BoardStopTimes, mode: BoardMode): string | null {
  const raw =
    mode === "departures"
      ? firstNonBlank(board.publicDep, board.dep, board.publicArr, board.arr)
      : firstNonBlank(board.publicArr, board.arr, board.publicDep, board.dep);
  return hhmm4(raw);
}

function expectedLabel(
  board: BoardStopTimes,
  status: StatusLabel,
  mode: BoardMode,
  scheduledFallback: string,
): string {
  if (status === "cancelled" || status === "deactivated") {
    return "Cancelled";
  }
  const forecast =
    mode === "departures"
      ? firstNonBlank(board.forecastDep, board.forecastArr)
      : firstNonBlank(board.forecastArr, board.forecastDep);
  if (forecast) {
    const clock = boardClockLabel(forecast);
    return clock === "—" ? scheduledFallback : clock;
  }
  if (status === "delayed") return "Delayed";
  return "On time";
}

function minutes(hhmm: string): number | null {
  if (!/^\d{4}$/.test(hhmm)) return null;
  const hours = Number(hhmm.slice(0, 2));
  const mins = Number(hhmm.slice(2, 4));
  if (hours > 23 || mins > 59) return null;
  return hours * 60 + mins;
}

/** True when sort time is still upcoming relative to London now (overnight wrap ±12h). */
export function isUpcomingHhmm(sortHhmm: string, nowHhmm: string): boolean {
  const scheduled = minutes(sortHhmm);
  const now = minutes(nowHhmm);
  if (scheduled === null || now === null) return false;
  let delta = scheduled - now;
  if (delta > 12 * 60) delta -= 24 * 60;
  if (delta < -12 * 60) delta += 24 * 60;
  return delta >= 0;
}

function toRow(train: BoardTrain, mode: BoardMode): StationBoardRow | null {
  const sortHhmm = scheduledLabel(train.board, mode);
  if (!sortHhmm) return null;
  const scheduledTimeLabel = boardClockLabel(sortHhmm);
  const placeCrs =
    mode === "departures"
      ? train.destCrs.trim().toUpperCase()
      : train.originCrs.trim().toUpperCase();
  if (!placeCrs) return null;
  return {
    // A cancelled row may arrive with a null serviceGuid; that is paint-only.
    serviceGuid: train.serviceGuid?.trim() ? train.serviceGuid.trim() : null,
    placeCrs,
    scheduledTimeLabel,
    expectedLabel: expectedLabel(
      train.board,
      train.statusLabel,
      mode,
      scheduledTimeLabel,
    ),
    platform: effectivePlatform(train.board),
    status: train.statusLabel,
    sortHhmm,
  };
}

/**
 * Keep a row while its scheduled sort time is upcoming.
 * Cancelled and deactivated rows follow that same rule, including when serviceGuid is null.
 */
function keepProjectedRow(row: StationBoardRow, nowHhmm: string): boolean {
  return isUpcomingHhmm(row.sortHhmm, nowHhmm);
}

/**
 * Project GET /board into compact LED rows for departures or arrivals.
 * Arrivals reuse the same payload (arr times + origin); no server mode param.
 */
export function projectStationBoard(
  answer: BoardAnswer,
  mode: BoardMode,
  nowHhmm: string,
  limit: number = BOARD_ROW_LIMIT,
): StationBoardRow[] {
  const cap = Math.max(0, limit);
  return answer.trains
    .map((train) => toRow(train, mode))
    .filter((row): row is StationBoardRow => row != null)
    .filter((row) => keepProjectedRow(row, nowHhmm))
    .sort((a, b) => {
      const am = minutes(a.sortHhmm) ?? 0;
      const bm = minutes(b.sortHhmm) ?? 0;
      let delta = am - bm;
      const now = minutes(nowHhmm) ?? 0;
      // Order from "now" forward across midnight.
      const aFromNow = ((am - now) + 24 * 60) % (24 * 60);
      const bFromNow = ((bm - now) + 24 * 60) % (24 * 60);
      delta = aFromNow - bFromNow;
      return delta;
    })
    .slice(0, cap);
}

export function boardCrsForTrack(args: {
  track:
    | { kind: "station"; crs: string }
    | { kind: "train"; serviceGuid: string }
    | null;
  nextCrs?: string | null;
  reachedCrs?: string | null;
}): string | null {
  const { track } = args;
  if (!track) return null;
  if (track.kind === "station") {
    const crs = track.crs.trim().toUpperCase();
    return crs || null;
  }
  const next = args.nextCrs?.trim().toUpperCase();
  if (next) return next;
  const reached = args.reachedCrs?.trim().toUpperCase();
  return reached || null;
}
