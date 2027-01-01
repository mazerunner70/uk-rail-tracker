import { writeFileSync } from "node:fs";
import BetterSqlite3 from "better-sqlite3";

type Args = {
  sqlitePath: string;
  serviceGuid: string;
  runDate?: string;
  outPath?: string;
};

type AppliedUpdateRow = {
  id: number;
  service_guid: string;
  update_type: string;
  rid: string | null;
  payload_json: string;
  applied_at: string;
  source_offset: number | null;
  event_tags: string;
  update_run_date: string | null;
};

function parseArgs(argv: string[]): Args {
  const get = (flag: string): string | undefined => {
    const idx = argv.indexOf(flag);
    return idx >= 0 ? argv[idx + 1] : undefined;
  };
  const sqlitePath = get("--sqlite");
  const serviceGuid = get("--service-guid");
  if (!sqlitePath || !serviceGuid) {
    console.error(
      "Usage: node --import tsx scripts/export-kafka-updates-csv.ts --sqlite <path> --service-guid <guid> [--run-date <YYMMDD>] [--out <file.csv>]",
    );
    process.exit(1);
  }
  return {
    sqlitePath,
    serviceGuid,
    runDate: get("--run-date"),
    outPath: get("--out"),
  };
}

function csvCell(value: string | number | null | undefined): string {
  if (value === null || value === undefined) return "";
  const text = String(value);
  if (/[",\r\n]/.test(text)) {
    return `"${text.replace(/"/g, '""')}"`;
  }
  return text;
}

const args = parseArgs(process.argv.slice(2));
const db = new BetterSqlite3(args.sqlitePath, { readonly: true, fileMustExist: true });

try {
  const sql = args.runDate
    ? `SELECT id, service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags, update_run_date
       FROM applied_updates
       WHERE service_guid = ? AND update_run_date = ?
       ORDER BY id ASC`
    : `SELECT id, service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags, update_run_date
       FROM applied_updates
       WHERE service_guid = ?
       ORDER BY id ASC`;

  const rows = (
    args.runDate
      ? db.prepare(sql).all(args.serviceGuid, args.runDate)
      : db.prepare(sql).all(args.serviceGuid)
  ) as AppliedUpdateRow[];

  const headers = [
    "id",
    "service_guid",
    "update_type",
    "rid",
    "applied_at",
    "source_offset",
    "update_run_date",
    "event_tags",
    "payload_json",
  ];

  const lines = [
    headers.join(","),
    ...rows.map((r) =>
      [
        r.id,
        r.service_guid,
        r.update_type,
        r.rid,
        r.applied_at,
        r.source_offset,
        r.update_run_date,
        r.event_tags,
        r.payload_json,
      ]
        .map(csvCell)
        .join(","),
    ),
  ];

  const csv = `${lines.join("\n")}\n`;
  if (args.outPath) {
    writeFileSync(args.outPath, csv, "utf8");
    console.error(`Wrote ${rows.length} rows to ${args.outPath}`);
  } else {
    process.stdout.write(csv);
  }
} finally {
  db.close();
}
