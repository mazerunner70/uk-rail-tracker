import type { CorridorLayout, NetworkStop, NetworkTrain } from "./types.js";

/** Layout-corridor traffic counts (KDD-002: corridor = paint only). */
export type CorridorTraffic = {
  onTime: number;
  delayed: number;
  cancelled: number;
};

export const HEAT_NONE = "#4a8fd4";
export const HEAT_OK = "#3dd68c";
export const HEAT_MID = "#f0b45a";
export const HEAT_BAD = "#e23d3d";

type ServiceKind = "onTime" | "delayed" | "cancelled";

function journeyStations(stops: readonly NetworkStop[] | undefined): string[] {
  const out: string[] = [];
  for (const stop of stops ?? []) {
    if (stop.crs) out.push(stop.crs);
  }
  return out;
}

function corridorStations(corridor: CorridorLayout): string[] {
  return [corridor.from, ...corridor.via, corridor.to];
}

function hopKey(from: string, to: string): string {
  return `${from}|${to}`;
}

/** Adjacent Station pairs on a corridor stroke, either direction. */
function corridorHopKeys(corridor: CorridorLayout): Set<string> {
  const seq = corridorStations(corridor);
  const keys = new Set<string>();
  for (let i = 0; i < seq.length - 1; i++) {
    const a = seq[i]!;
    const b = seq[i + 1]!;
    keys.add(hopKey(a, b));
    keys.add(hopKey(b, a));
  }
  return keys;
}

/**
 * True when the service Journey shares an adjacent Station pair with the corridor.
 * Corridor is layout paint only — not a topology Segment/Route.
 */
export function journeyTouchesCorridor(
  stops: readonly NetworkStop[] | undefined,
  corridor: CorridorLayout,
): boolean {
  const journey = journeyStations(stops);
  if (journey.length < 2) return false;
  const hops = corridorHopKeys(corridor);
  for (let i = 0; i < journey.length - 1; i++) {
    if (hops.has(hopKey(journey[i]!, journey[i + 1]!))) return true;
  }
  return false;
}

function serviceKind(service: NetworkTrain): ServiceKind {
  if (service.statusLabel === "cancelled") return "cancelled";
  if (
    service.problem ||
    service.statusLabel === "delayed" ||
    service.statusLabel === "deactivated"
  ) {
    return "delayed";
  }
  return "onTime";
}

export function corridorTraffic(
  services: readonly NetworkTrain[],
  corridors: readonly CorridorLayout[],
): CorridorTraffic[] {
  const counts: CorridorTraffic[] = corridors.map(() => ({
    onTime: 0,
    delayed: 0,
    cancelled: 0,
  }));
  for (const service of services) {
    const kind = serviceKind(service);
    for (let i = 0; i < corridors.length; i++) {
      if (!journeyTouchesCorridor(service.stops, corridors[i]!)) continue;
      counts[i]![kind] += 1;
    }
  }
  return counts;
}

/** Weighted disruption score; null when no services touch the corridor. */
export function heatScore(counts: CorridorTraffic): number | null {
  const total = counts.onTime + counts.delayed + counts.cancelled;
  if (total === 0) return null;
  const weighted = counts.delayed + 3 * counts.cancelled;
  return Math.min(1, weighted / total);
}

function parseHex(hex: string): [number, number, number] {
  const raw = hex.replace("#", "");
  return [
    Number.parseInt(raw.slice(0, 2), 16),
    Number.parseInt(raw.slice(2, 4), 16),
    Number.parseInt(raw.slice(4, 6), 16),
  ];
}

function mixChannel(a: number, b: number, t: number): number {
  return Math.round(a + (b - a) * t);
}

function mixHex(from: string, to: string, t: number): string {
  const [fr, fg, fb] = parseHex(from);
  const [tr, tg, tb] = parseHex(to);
  const clamped = Math.min(1, Math.max(0, t));
  const r = mixChannel(fr, tr, clamped).toString(16).padStart(2, "0");
  const g = mixChannel(fg, tg, clamped).toString(16).padStart(2, "0");
  const b = mixChannel(fb, tb, clamped).toString(16).padStart(2, "0");
  return `#${r}${g}${b}`;
}

/** null → no-traffic blue; 0..1 → green → amber → red. */
export function heatColor(score: number | null): string {
  if (score === null) return HEAT_NONE;
  if (score <= 0.5) return mixHex(HEAT_OK, HEAT_MID, score * 2);
  return mixHex(HEAT_MID, HEAT_BAD, (score - 0.5) * 2);
}

export function paintCorridors(
  corridors: readonly CorridorLayout[],
  services: readonly NetworkTrain[],
): CorridorLayout[] {
  const traffic = corridorTraffic(services, corridors);
  return corridors.map((corridor, index) => ({
    ...corridor,
    color: heatColor(heatScore(traffic[index]!)),
  }));
}
