import type BetterSqlite3 from "better-sqlite3";
import { ensureRunDateColumns } from "./board/runDateColumns.js";
import { planOverlayWrite, type OverlayWrite } from "./overlayPlan.js";
import {
  decodePushPort,
  extractRid,
  extractSsd,
  extractUid,
  updateItems,
  type PushPortItem,
  type UpdateType,
} from "./pushPort.js";
import {
  ensureAppliedUpdatesEventTags,
  ensureCallingPointLiveFields,
} from "./sqliteSchema.js";

export type KafkaMessageMeta = {
  topic: string;
  partition: number;
  offset: number;
};

export type ApplyMessageResult = {
  applied: number;
  ignored: number;
  advancedOffset: boolean;
};

function resolveServiceGuid(
  db: BetterSqlite3.Database,
  item: PushPortItem,
): string | null {
  const rid = extractRid(item);
  if (rid) {
    const byRid = db
      .prepare(
        `SELECT service_guid FROM service_aliases
         WHERE alias_type = 'rid' AND alias_value = ?`,
      )
      .get(rid) as { service_guid: string } | undefined;
    if (byRid) {
      return byRid.service_guid;
    }
  }
  const uid = extractUid(item);
  const ssd = extractSsd(item);
  if (uid && ssd) {
    const byDay = db
      .prepare(
        `SELECT service_guid FROM service_day
         WHERE train_uid = ? AND calendar_date = ?`,
      )
      .get(uid, ssd) as { service_guid: string | null } | undefined;
    if (byDay?.service_guid) {
      return byDay.service_guid;
    }
  }
  return null;
}

function upsertRidAlias(
  db: BetterSqlite3.Database,
  rid: string | null,
  serviceGuid: string,
): void {
  if (!rid) {
    return;
  }
  db.prepare(
    `INSERT INTO service_aliases (alias_type, alias_value, service_guid)
     VALUES ('rid', ?, ?)
     ON CONFLICT(alias_type, alias_value) DO UPDATE SET
       service_guid = excluded.service_guid`,
  ).run(rid, serviceGuid);
}

/**
 * The run date (`YYMMDD`) an update is for (BR5.1): its own date `ssd`, else the eight digits at the
 * start of its `rid`. Null when neither gives one; the update is still applied, and its values then
 * carry no run date and show on no board row.
 */
export function updateRunDateOf(ssd: string | null, rid: string | null): string | null {
  if (ssd !== null && /^\d{6}$/.test(ssd)) {
    return ssd;
  }
  if (rid !== null && /^\d{8}/.test(rid)) {
    return rid.slice(2, 8);
  }
  return null;
}

/** The stored 0/1 flag for a platform-suppressed update; the kept value when the update says nothing. */
function suppressedFlag<T>(update: boolean | null, kept: T): T | 0 | 1 {
  if (update === null) return kept;
  return update ? 1 : 0;
}

function recordAppliedUpdate(
  db: BetterSqlite3.Database,
  write: Extract<OverlayWrite, { serviceGuid: string }>,
  sourceOffset: number,
  appliedAt: string,
): void {
  db.prepare(
    `INSERT INTO applied_updates (
      service_guid, update_type, rid, payload_json, applied_at, source_offset, event_tags,
      update_run_date
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
  ).run(
    write.serviceGuid,
    write.kind,
    write.rid,
    JSON.stringify(write.item),
    appliedAt,
    sourceOffset,
    JSON.stringify(write.tags),
    updateRunDateOf(write.ssd, write.rid),
  );
}

function applyTs(
  db: BetterSqlite3.Database,
  write: Extract<OverlayWrite, { kind: "TS" }>,
  sourceOffset: number,
  appliedAt: string,
): void {
  upsertRidAlias(db, write.rid, write.serviceGuid);
  const runDate = updateRunDateOf(write.ssd, write.rid);
  for (const forecast of write.forecasts) {
    const row = db
      .prepare(
        `SELECT id, forecast_arr, forecast_dep, platform, platform_suppressed, train_length,
                live_run_date
         FROM calling_points
         WHERE service_guid = ? AND tiploc = ?`,
      )
      .get(write.serviceGuid, forecast.tiploc) as
      | {
          id: number;
          forecast_arr: string | null;
          forecast_dep: string | null;
          platform: string | null;
          platform_suppressed: number;
          train_length: number | null;
          live_run_date: string | null;
        }
      | undefined;
    if (!row) {
      continue;
    }
    // BR5.2: a call holds the live values of one run date. Same date (both absent counts as
    // the same) keeps a stored field the update lacks; another date starts again from nothing.
    const sameRunDate = row.live_run_date === runDate;
    const kept = sameRunDate
      ? row
      : {
          forecast_arr: null,
          forecast_dep: null,
          platform: null,
          platform_suppressed: 0,
          train_length: null,
        };
    db.prepare(
      `UPDATE calling_points
       SET forecast_arr = ?, forecast_dep = ?,
           platform = ?, platform_suppressed = ?, train_length = ?,
           live_run_date = ?
       WHERE id = ?`,
    ).run(
      forecast.forecastArr ?? kept.forecast_arr,
      forecast.forecastDep ?? kept.forecast_dep,
      forecast.platform ?? kept.platform,
      suppressedFlag(forecast.platformSuppressed, kept.platform_suppressed),
      forecast.trainLength ?? kept.train_length,
      runDate,
      row.id,
    );
  }
  recordAppliedUpdate(db, write, sourceOffset, appliedAt);
}

function applySchedule(
  db: BetterSqlite3.Database,
  write: Extract<OverlayWrite, { kind: "schedule" }>,
  sourceOffset: number,
  appliedAt: string,
): void {
  upsertRidAlias(db, write.rid, write.serviceGuid);
  if (write.cancel !== "unchanged" && write.uid && write.ssd) {
    db.prepare(
      `UPDATE service_day
       SET cancelled = ?
       WHERE train_uid = ? AND calendar_date = ? AND service_guid = ?`,
    ).run(
      write.cancel === "cancel" ? 1 : 0,
      write.uid,
      write.ssd,
      write.serviceGuid,
    );
  }
  recordAppliedUpdate(db, write, sourceOffset, appliedAt);
}

function applyDeactivated(
  db: BetterSqlite3.Database,
  write: Extract<OverlayWrite, { kind: "deactivated" }>,
  sourceOffset: number,
  appliedAt: string,
): void {
  upsertRidAlias(db, write.rid, write.serviceGuid);
  // Do not mutate journeys.status: a schedule row can be shared across multiple run dates.
  // Deactivation is recorded per run date in applied_updates (update_run_date).
  recordAppliedUpdate(db, write, sourceOffset, appliedAt);
}

export function applyOverlayWrite(
  db: BetterSqlite3.Database,
  write: OverlayWrite,
  sourceOffset: number,
  appliedAt: string,
): boolean {
  if (write.kind === "miss") {
    return false;
  }
  if (write.kind === "TS") {
    applyTs(db, write, sourceOffset, appliedAt);
    return true;
  }
  if (write.kind === "schedule") {
    applySchedule(db, write, sourceOffset, appliedAt);
    return true;
  }
  applyDeactivated(db, write, sourceOffset, appliedAt);
  return true;
}

function applyWrite(
  db: BetterSqlite3.Database,
  write: OverlayWrite,
  sourceOffset: number,
  appliedAt: string,
): boolean {
  return applyOverlayWrite(db, write, sourceOffset, appliedAt);
}

function saveNextOffset(
  db: BetterSqlite3.Database,
  meta: KafkaMessageMeta,
  updatedAt: string,
): void {
  db.prepare(
    `INSERT INTO kafka_offsets (topic, partition, next_offset, updated_at)
     VALUES (?, ?, ?, ?)
     ON CONFLICT(topic, partition) DO UPDATE SET
       next_offset = excluded.next_offset,
       updated_at = excluded.updated_at`,
  ).run(meta.topic, meta.partition, meta.offset + 1, updatedAt);
}

export function openOverlayWriter(db: BetterSqlite3.Database): void {
  db.pragma("journal_mode = WAL");
  db.pragma("synchronous = NORMAL");
  db.pragma("foreign_keys = ON");
  db.pragma("busy_timeout = 5000");
  ensureAppliedUpdatesEventTags(db);
  ensureCallingPointLiveFields(db);
  ensureRunDateColumns(db);
}

export function kafkaOffsetsForTopic(
  db: BetterSqlite3.Database,
  topic: string,
): Map<number, number> {
  const rows = db
    .prepare(
      `SELECT partition, next_offset FROM kafka_offsets WHERE topic = ?`,
    )
    .all(topic) as Array<{ partition: number; next_offset: number }>;
  return new Map(rows.map((row) => [row.partition, row.next_offset]));
}

/** Unsaved partitions use high watermark (live end). */
export function startOffsetForPartition(
  saved: number | undefined,
  highWatermark: number,
): number {
  return saved ?? highWatermark;
}

export function applyKafkaMessage(
  db: BetterSqlite3.Database,
  raw: Buffer | string | object,
  meta: KafkaMessageMeta,
  deps: { nowIso?: () => string } = {},
): ApplyMessageResult {
  const nowIso = deps.nowIso ?? (() => new Date().toISOString());
  const appliedAt = nowIso();
  const payload = decodePushPort(raw);
  const items = payload ? updateItems(payload) : [];

  const apply = db.transaction(() => {
    let applied = 0;
    let ignored = 0;
    if (!payload || items.length === 0) {
      ignored = 1;
    } else {
      for (const { type, item } of items) {
        const guid = resolveServiceGuid(db, item);
        const write = planOverlayWrite(type as UpdateType, item, guid);
        if (applyWrite(db, write, meta.offset, appliedAt)) {
          applied += 1;
        } else {
          ignored += 1;
        }
      }
    }
    saveNextOffset(db, meta, appliedAt);
    return { applied, ignored, advancedOffset: true };
  });

  return apply();
}
