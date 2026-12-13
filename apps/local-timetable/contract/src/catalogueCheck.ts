// Catalogue agreement check (contract C5). Pure comparator: no file access.
// Rules: the code sets are equal in all three lists; names are equal after trimming
// leading and trailing spaces (internal spacing is kept); latitude and longitude differ
// by at most 0.0100 degrees. The allow-list covers the coordinate rule only.

export type CatalogueStation = {
  crs: string;
  name: string;
  lat: number;
  lon: number;
};

export type CatalogueGeoEntry = {
  crs: string;
  lat: number;
  lon: number;
};

export type CatalogueInput = {
  /** The stations list (`stations.xml`, which is JSON). */
  stations: readonly CatalogueStation[];
  /** The web name map (`stationNames.ts`): code to name. */
  names: Readonly<Record<string, string>>;
  /** The server geo file (`server/data/station-geo.json`). */
  geo: readonly CatalogueGeoEntry[];
};

export type CatalogueRule = "codes" | "names" | "coordinates";

export type CatalogueDisagreement = {
  crs: string;
  rule: CatalogueRule;
  message: string;
};

/** Codes for which the coordinate rule is skipped. `BUU` holds one known longitude error. */
export const COORDINATE_ALLOW_LIST: readonly string[] = ["BUU"];

/** The most two coordinates may differ by, in degrees. */
export const COORDINATE_TOLERANCE_DEGREES = 0.01;

/** Coordinates are compared as whole units of 0.0001 degree so float error cannot flip the boundary. */
const COORDINATE_UNITS_PER_DEGREE = 10000;
const COORDINATE_TOLERANCE_UNITS = Math.round(
  COORDINATE_TOLERANCE_DEGREES * COORDINATE_UNITS_PER_DEGREE,
);

function toUnits(degrees: number): number {
  return Math.round(degrees * COORDINATE_UNITS_PER_DEGREE);
}

function coordinatesAgree(
  a: { lat: number; lon: number },
  b: { lat: number; lon: number },
): boolean {
  return (
    Math.abs(toUnits(a.lat) - toUnits(b.lat)) <= COORDINATE_TOLERANCE_UNITS &&
    Math.abs(toUnits(a.lon) - toUnits(b.lon)) <= COORDINATE_TOLERANCE_UNITS
  );
}

function formatCoordinate(c: { lat: number; lon: number }): string {
  return `${c.lat.toFixed(4)},${c.lon.toFixed(4)}`;
}

/** Returns every disagreement, ordered by code and then by rule. An empty list means the lists agree. */
export function compareCatalogues(input: CatalogueInput): CatalogueDisagreement[] {
  const stationByCrs = new Map<string, CatalogueStation>();
  for (const s of input.stations) stationByCrs.set(s.crs, s);
  const geoByCrs = new Map<string, CatalogueGeoEntry>();
  for (const g of input.geo) geoByCrs.set(g.crs, g);
  const nameCodes = new Set(Object.keys(input.names));

  const allCodes = new Set<string>([...stationByCrs.keys(), ...nameCodes, ...geoByCrs.keys()]);
  const out: CatalogueDisagreement[] = [];

  for (const crs of [...allCodes].sort()) {
    const inStations = stationByCrs.has(crs);
    const inNames = nameCodes.has(crs);
    const inGeo = geoByCrs.has(crs);

    if (!(inStations && inNames && inGeo)) {
      const present: string[] = [];
      const missing: string[] = [];
      (inStations ? present : missing).push("stations");
      (inNames ? present : missing).push("names");
      (inGeo ? present : missing).push("geo");
      out.push({
        crs,
        rule: "codes",
        message: `code is in ${present.join(", ")} but missing from ${missing.join(", ")}`,
      });
    }

    const station = stationByCrs.get(crs);
    if (station !== undefined && inNames) {
      const listName = station.name.trim();
      const mapName = (input.names[crs] ?? "").trim();
      if (listName !== mapName) {
        out.push({
          crs,
          rule: "names",
          message: `name differs after trimming: stations "${listName}" vs names "${mapName}"`,
        });
      }
    }

    const geo = geoByCrs.get(crs);
    if (station !== undefined && geo !== undefined && !COORDINATE_ALLOW_LIST.includes(crs)) {
      if (!coordinatesAgree(station, geo)) {
        out.push({
          crs,
          rule: "coordinates",
          message: `coordinates differ by more than ${COORDINATE_TOLERANCE_DEGREES.toFixed(4)} degrees: stations ${formatCoordinate(station)} vs geo ${formatCoordinate(geo)}`,
        });
      }
    }
  }

  return out;
}
