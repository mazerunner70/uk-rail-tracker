import { readdirSync, statSync } from "node:fs";
import { join } from "node:path";

export type LocateResult =
  | { ok: true; path: string; timetableDate: string }
  | { ok: false; reason: "missing-dir" | "no-match" };

export function londonYyyymmdd(now = new Date()): string {
  const fmt = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Europe/London",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });
  const parts = fmt.formatToParts(now);
  const year = parts.find((part) => part.type === "year")?.value;
  const month = parts.find((part) => part.type === "month")?.value;
  const day = parts.find((part) => part.type === "day")?.value;
  if (!year || !month || !day) {
    throw new Error("could not format Europe/London calendar date");
  }
  return `${year}${month}${day}`;
}

function isMcaName(name: string): boolean {
  return /\.mca$/i.test(name) || /MCA/i.test(name);
}

/** Filename `YYYYMMDD` when present; otherwise the London date of the file. */
export function timetableDateFor(filename: string, mtime: Date): string {
  const fromName = /(20\d{6})/.exec(filename)?.[1];
  return fromName ?? londonYyyymmdd(mtime);
}

/** Newest MCA in the folder. Date in the name is not required. */
export function locateLatestMca(mcaDir: string): LocateResult {
  let names: string[];
  try {
    names = readdirSync(mcaDir);
  } catch {
    return { ok: false, reason: "missing-dir" };
  }
  const files: Array<{ name: string; mtimeMs: number }> = [];
  for (const name of names) {
    if (!isMcaName(name)) continue;
    const path = join(mcaDir, name);
    try {
      const stat = statSync(path);
      if (!stat.isFile()) continue;
      files.push({ name, mtimeMs: stat.mtimeMs });
    } catch {
      continue;
    }
  }
  if (files.length === 0) {
    return { ok: false, reason: "no-match" };
  }
  files.sort((left, right) => {
    if (left.mtimeMs !== right.mtimeMs) return right.mtimeMs - left.mtimeMs;
    return right.name.localeCompare(left.name);
  });
  const chosen = files[0];
  if (!chosen) {
    return { ok: false, reason: "no-match" };
  }
  const path = join(mcaDir, chosen.name);
  return {
    ok: true,
    path,
    timetableDate: timetableDateFor(chosen.name, new Date(chosen.mtimeMs)),
  };
}
