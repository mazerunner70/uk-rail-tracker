// check:catalogue command line (contract C5).
// Reads the three station lists and exits 0 when every rule holds, 1 with one line per
// disagreement on stdout, or 2 with one line on stderr when an input cannot be read.
//
//   --stations <path>   stations.xml (a JSON station list). Default: <repo>/stations.xml
//   --names <path>      a module exporting `stationNames`. Default: fe/src/stationNames.ts
//   --geo <path>        station-geo.json. Default: server/data/station-geo.json

import { readFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import {
  compareCatalogues,
  type CatalogueGeoEntry,
  type CatalogueStation,
} from "./catalogueCheck.js";

type Paths = { stations: string; names: string; geo: string };

class InputError extends Error {}

const here = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(here, "..", "..", "..", "..");
const appRoot = path.resolve(here, "..", "..");

const defaultPaths: Paths = {
  stations: path.join(repoRoot, "stations.xml"),
  names: path.join(appRoot, "fe", "src", "stationNames.ts"),
  geo: path.join(appRoot, "server", "data", "station-geo.json"),
};

function parseArgs(argv: readonly string[]): Paths {
  const paths: Paths = { ...defaultPaths };
  for (let i = 0; i < argv.length; i += 2) {
    const flag = argv[i];
    const value = argv[i + 1];
    if ((flag !== "--stations" && flag !== "--names" && flag !== "--geo") || value === undefined) {
      throw new InputError(`unknown or incomplete argument "${flag ?? ""}"; use --stations, --names, --geo with a path`);
    }
    paths[flag.slice(2) as keyof Paths] = path.resolve(value);
  }
  return paths;
}

async function readJson(file: string, label: string): Promise<unknown> {
  let text: string;
  try {
    text = await readFile(file, "utf8");
  } catch (err) {
    throw new InputError(`cannot read the ${label} file ${file}: ${(err as Error).message}`);
  }
  try {
    return JSON.parse(text);
  } catch (err) {
    throw new InputError(`the ${label} file ${file} is not valid JSON: ${(err as Error).message}`);
  }
}

function isRecord(v: unknown): v is Record<string, unknown> {
  return typeof v === "object" && v !== null && !Array.isArray(v);
}

function loadStations(json: unknown, file: string): CatalogueStation[] {
  const list = isRecord(json) ? json["stations"] : undefined;
  if (!Array.isArray(list)) throw new InputError(`the stations file ${file} has no "stations" list`);
  return list.map((entry, i) => {
    const location = isRecord(entry) && isRecord(entry["location"]) ? entry["location"] : undefined;
    if (
      !isRecord(entry) ||
      typeof entry["crsCode"] !== "string" ||
      typeof entry["name"] !== "string" ||
      location === undefined ||
      typeof location["latitude"] !== "number" ||
      typeof location["longitude"] !== "number"
    ) {
      throw new InputError(`the stations file ${file}: entry ${i} lacks crsCode, name or location`);
    }
    return {
      crs: entry["crsCode"],
      name: entry["name"],
      lat: location["latitude"],
      lon: location["longitude"],
    };
  });
}

function loadGeo(json: unknown, file: string): CatalogueGeoEntry[] {
  if (!Array.isArray(json)) throw new InputError(`the geo file ${file} is not a list`);
  return json.map((entry, i) => {
    if (
      !isRecord(entry) ||
      typeof entry["crs"] !== "string" ||
      typeof entry["lat"] !== "number" ||
      typeof entry["lon"] !== "number"
    ) {
      throw new InputError(`the geo file ${file}: entry ${i} lacks crs, lat or lon`);
    }
    return { crs: entry["crs"], lat: entry["lat"], lon: entry["lon"] };
  });
}

async function loadNames(file: string): Promise<Record<string, string>> {
  let mod: unknown;
  try {
    await readFile(file, "utf8");
    mod = await import(pathToFileURL(file).href);
  } catch (err) {
    throw new InputError(`cannot load the names file ${file}: ${(err as Error).message}`);
  }
  const names = isRecord(mod) ? mod["stationNames"] : undefined;
  if (!isRecord(names) || !Object.values(names).every((v) => typeof v === "string")) {
    throw new InputError(`the names file ${file} does not export a stationNames record of strings`);
  }
  return names as Record<string, string>;
}

async function main(): Promise<number> {
  try {
    const paths = parseArgs(process.argv.slice(2));
    const stations = loadStations(await readJson(paths.stations, "stations"), paths.stations);
    const geo = loadGeo(await readJson(paths.geo, "geo"), paths.geo);
    const names = await loadNames(paths.names);

    const disagreements = compareCatalogues({ stations, names, geo });
    if (disagreements.length === 0) {
      console.log(
        `catalogue agrees: ${stations.length} stations, ${Object.keys(names).length} names, ${geo.length} coordinates`,
      );
      return 0;
    }
    for (const d of disagreements) console.log(`${d.crs} [${d.rule}] ${d.message}`);
    return 1;
  } catch (err) {
    if (err instanceof InputError) {
      console.error(`check:catalogue: ${err.message}`);
      return 2;
    }
    throw err;
  }
}

process.exitCode = await main();
