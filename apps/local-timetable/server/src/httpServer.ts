import { createServer, type IncomingMessage, type ServerResponse } from "node:http";
import { createGzip } from "node:zlib";
import type { LoadProgress } from "./loadProgress.js";
import { createKnownStationRegistry } from "./board/knownStations.js";
import { DEFAULT_CUTOVER } from "./board/serviceDay.js";
import {
  toErrorBody,
  validateBoardParams,
  validateServiceParams,
} from "./board/validators.js";
import { readNetworkDiagram } from "./networkSchematicFile.js";
import { CONTAINER_SQLITE_PATH } from "./paths.js";
import type { AccessFile, OpenDatabase } from "./sqliteReader.js";
import { loadStationGeo } from "./stationGeo.js";
import {
  buildBoardAnswer,
  buildNetworkAnswer,
  buildServiceDetailAnswer,
  buildStationPairAnswer,
  isFailureBody,
} from "./trainViews.js";
import type { LondonClock } from "./londonClock.js";

export type LoadHandlers = {
  startLoad: () => LoadProgress;
  getLoadProgress: () => LoadProgress;
};

export type HttpServerOptions = {
  port?: number;
  sqlitePath?: string;
  clock?: LondonClock;
  load?: LoadHandlers;
  /** The board cutover as `HHMM`, already parsed by `parseCutover` (BR3.1). Default `0400`. */
  cutover?: string;
  /** The station codes of the geo file. Default: read from the geo file once at start. */
  geoCodes?: ReadonlySet<string>;
  /** Test seams for the timetable reader (the 503 reasons). */
  openDatabase?: OpenDatabase;
  accessFile?: AccessFile;
};

const GZIP_MIN_BYTES = 1024;

function wireLoadProgress(progress: LoadProgress): LoadProgress {
  return {
    state: progress.state,
    howFar: progress.howFar,
    sentence: progress.sentence,
  };
}

async function readJsonBody(req: IncomingMessage): Promise<unknown> {
  const chunks: Buffer[] = [];
  for await (const chunk of req) {
    chunks.push(typeof chunk === "string" ? Buffer.from(chunk) : chunk);
  }
  const text = Buffer.concat(chunks).toString("utf8").trim();
  if (!text) {
    return {};
  }
  return JSON.parse(text) as unknown;
}

function sendJson(
  res: ServerResponse,
  status: number,
  body: unknown,
  req: IncomingMessage,
): void {
  const payload = JSON.stringify(body);
  const accept = req.headers["accept-encoding"] ?? "";
  if (
    payload.length >= GZIP_MIN_BYTES &&
    typeof accept === "string" &&
    accept.includes("gzip")
  ) {
    res.writeHead(status, {
      "Content-Type": "application/json; charset=utf-8",
      "Content-Encoding": "gzip",
    });
    const gzip = createGzip();
    gzip.pipe(res);
    gzip.end(payload);
    return;
  }
  res.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  res.end(payload);
}

function methodNotAllowed(res: ServerResponse): void {
  res.writeHead(405, { "Content-Type": "application/json; charset=utf-8" });
  res.end(JSON.stringify({ error: "method not allowed" }));
}

export function createTimetableHttpServer(
  options: HttpServerOptions = {},
): ReturnType<typeof createServer> {
  const port = options.port ?? 8080;
  const sqlitePath = options.sqlitePath ?? CONTAINER_SQLITE_PATH;
  const clock = options.clock;
  const load = options.load;
  const cutover = options.cutover ?? DEFAULT_CUTOVER;
  const knownStations = createKnownStationRegistry(
    options.geoCodes ?? new Set(loadStationGeo().keys()),
  );
  const viewDeps = {
    sqlitePath,
    clock,
    cutover,
    openDatabase: options.openDatabase,
    accessFile: options.accessFile,
  };

  return createServer(async (req, res) => {
    try {
      const requestUrl = new URL(req.url ?? "/", "http://localhost");
      const url = requestUrl.pathname;
      if (url === "/load") {
        if (!load) {
          sendJson(res, 503, { error: "load not configured" }, req);
          return;
        }
        if (req.method === "POST") {
          sendJson(res, 202, wireLoadProgress(load.startLoad()), req);
          return;
        }
        if (req.method === "GET") {
          sendJson(res, 200, wireLoadProgress(load.getLoadProgress()), req);
          return;
        }
        methodNotAllowed(res);
        return;
      }

      if (url === "/network-map" && req.method === "GET") {
        const diagram = readNetworkDiagram(sqlitePath);
        if ("reason" in diagram) {
          sendJson(res, 503, diagram, req);
          return;
        }
        sendJson(res, 200, diagram, req);
        return;
      }

      if (url === "/network" && req.method === "GET") {
        const sinceRaw = requestUrl.searchParams.get("since");
        const generation = requestUrl.searchParams.get("generation") ?? undefined;
        const since =
          sinceRaw !== null && sinceRaw !== "" && /^\d+$/.test(sinceRaw)
            ? Number(sinceRaw)
            : undefined;
        const answer = buildNetworkAnswer({
          sqlitePath,
          clock,
          since,
          generation,
        });
        if (isFailureBody(answer)) {
          sendJson(res, 503, answer, req);
          return;
        }
        sendJson(res, 200, answer, req);
        return;
      }

      if (url === "/pair" && req.method === "POST") {
        const body = (await readJsonBody(req)) as {
          earlierCrs?: string;
          laterCrs?: string;
        };
        if (!body.earlierCrs || !body.laterCrs) {
          sendJson(res, 400, { error: "earlierCrs and laterCrs required" }, req);
          return;
        }
        const answer = buildStationPairAnswer({
          sqlitePath,
          clock,
          earlierCrs: body.earlierCrs,
          laterCrs: body.laterCrs,
        });
        if (isFailureBody(answer)) {
          sendJson(res, 503, answer, req);
          return;
        }
        sendJson(res, 200, answer, req);
        return;
      }

      // The board and service handlers log nothing (NFR8.2): the reply is the only output.
      if (url === "/board" && req.method === "GET") {
        // BR2.7: validate (400), open the file (503), known station (400), query.
        const validation = validateBoardParams(requestUrl.searchParams, cutover);
        if (!validation.ok) {
          sendJson(res, 400, toErrorBody(validation.error), req);
          return;
        }
        const params = validation.params;
        const answer =
          params.kind === "legacy"
            ? buildBoardAnswer({ ...viewDeps, crs: params.crs, toCrs: params.toCrs })
            : buildBoardAnswer({
                ...viewDeps,
                crs: params.crs,
                toCrs: params.toCrs,
                knownStations,
                serviceDay: {
                  mode: params.mode,
                  after: params.after,
                  before: params.before,
                  limit: params.limit,
                },
              });
        if (isFailureBody(answer)) {
          sendJson(res, 503, answer, req);
          return;
        }
        if ("unknownStation" in answer) {
          sendJson(res, 400, toErrorBody("unknown station"), req);
          return;
        }
        sendJson(res, 200, answer, req);
        return;
      }

      if (url === "/service" && req.method === "GET") {
        const validation = validateServiceParams(requestUrl.searchParams);
        if (!validation.ok) {
          sendJson(res, 400, toErrorBody(validation.error), req);
          return;
        }
        const answer = buildServiceDetailAnswer({
          ...viewDeps,
          serviceGuid: validation.params.guid,
          runDate: validation.params.runDate,
        });
        if (isFailureBody(answer)) {
          sendJson(res, 503, answer, req);
          return;
        }
        if ("missing" in answer) {
          sendJson(res, 404, toErrorBody("service not found"), req);
          return;
        }
        sendJson(res, 200, answer, req);
        return;
      }

      res.writeHead(404, { "Content-Type": "application/json; charset=utf-8" });
      res.end(JSON.stringify({ error: "not found" }));
    } catch {
      // Never send internal error text to the client. Nothing is logged here:
      // /board and /service must stay silent in the log (NFR8.2).
      sendJson(res, 500, { error: "internal server error" }, req);
    }
  });
}
