import { createServer, type IncomingMessage, type ServerResponse } from "node:http";
import { createGzip } from "node:zlib";
import type { LoadProgress } from "./loadProgress.js";
import {
  buildDisruptionAlternatives,
  type CandidateService,
} from "./board/disruptionAlternatives.js";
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
import type { SimulatorCoordinator } from "./simulator/coordinator.js";
import { handleSimRoute } from "./simulator/simRoutes.js";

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
  /** Optional simulator coordinator (only mounted when `SIMULATOR_MODE=1`). */
  simulator?: SimulatorCoordinator;
};

const GZIP_MIN_BYTES = 1024;

function wireLoadProgress(progress: LoadProgress): LoadProgress {
  return {
    state: progress.state,
    howFar: progress.howFar,
    sentence: progress.sentence,
    ...(progress.timetableDate ? { timetableDate: progress.timetableDate } : {}),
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

type Reply = { status: number; body: unknown };

export function createTimetableHttpServer(
  options: HttpServerOptions = {},
): ReturnType<typeof createServer> {
  const sqlitePath = options.sqlitePath ?? CONTAINER_SQLITE_PATH;
  const simulator = options.simulator;
  const clock = simulator ? simulator.clock : options.clock;
  const load = options.load;
  const cutover = options.cutover ?? DEFAULT_CUTOVER;
  const knownStations = createKnownStationRegistry(
    options.geoCodes ?? new Set(loadStationGeo().keys()),
  );
  const viewDeps = {
    get sqlitePath() {
      return simulator?.getSqlitePath() ?? sqlitePath;
    },
    clock,
    cutover,
    openDatabase: options.openDatabase,
    accessFile: options.accessFile,
  };

  const serve = (answer: Parameters<typeof isFailureBody>[0]): Reply =>
    isFailureBody(answer) ? { status: 503, body: answer } : { status: 200, body: answer };

  const loadReply = (method: string | undefined): Reply => {
    if (!load) return { status: 503, body: { error: "load not configured" } };
    if (method === "POST") return { status: 202, body: wireLoadProgress(load.startLoad()) };
    if (method === "GET") return { status: 200, body: wireLoadProgress(load.getLoadProgress()) };
    return { status: 405, body: { error: "method not allowed" } };
  };

  const networkMapReply = (): Reply => {
    const diagram = readNetworkDiagram(sqlitePath);
    return { status: "reason" in diagram ? 503 : 200, body: diagram };
  };

  const networkReply = (params: URLSearchParams): Reply => {
    const sinceRaw = params.get("since");
    const generation = params.get("generation") ?? undefined;
    const since = sinceRaw !== null && /^\d+$/.test(sinceRaw) ? Number(sinceRaw) : undefined;
    return serve(buildNetworkAnswer({ sqlitePath, clock, since, generation }));
  };

  const pairReply = async (req: IncomingMessage): Promise<Reply> => {
    const body = (await readJsonBody(req)) as { earlierCrs?: string; laterCrs?: string };
    if (!body.earlierCrs || !body.laterCrs) {
      return { status: 400, body: { error: "earlierCrs and laterCrs required" } };
    }
    return serve(
      buildStationPairAnswer({
        sqlitePath,
        clock,
        earlierCrs: body.earlierCrs,
        laterCrs: body.laterCrs,
      }),
    );
  };

  // The board and service handlers log nothing (NFR8.2): the reply is the only output.
  const boardReply = (query: URLSearchParams): Reply => {
    // BR2.7: validate (400), open the file (503), known station (400), query.
    const validation = validateBoardParams(query, cutover);
    if (!validation.ok) return { status: 400, body: toErrorBody(validation.error) };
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
    if (!isFailureBody(answer) && "unknownStation" in answer) {
      return { status: 400, body: toErrorBody("unknown station") };
    }
    return serve(answer);
  };

  const serviceReply = (query: URLSearchParams): Reply => {
    const validation = validateServiceParams(query);
    if (!validation.ok) return { status: 400, body: toErrorBody(validation.error) };
    const answer = buildServiceDetailAnswer({
      ...viewDeps,
      serviceGuid: validation.params.guid,
      runDate: validation.params.runDate,
    });
    if (!isFailureBody(answer) && "missing" in answer) {
      return { status: 404, body: toErrorBody("service not found") };
    }
    return serve(answer);
  };

  const serviceAlternativesReply = (query: URLSearchParams): Reply => {
    const validation = validateServiceParams(query);
    if (!validation.ok) return { status: 400, body: toErrorBody(validation.error) };
    const destCrs = query.get("destCrs")?.trim().toUpperCase() || null;
    const originCrs = query.get("originCrs")?.trim().toUpperCase() || null;
    const answer = buildServiceDetailAnswer({
      ...viewDeps,
      serviceGuid: validation.params.guid,
      runDate: validation.params.runDate,
    });
    if (isFailureBody(answer)) return serve(answer);
    if ("missing" in answer) {
      return { status: 404, body: toErrorBody("service not found") };
    }
    const effectiveDest = destCrs ?? answer.destCrs;
    const effectiveOrigin = originCrs ?? answer.originCrs;
    const runDate = validation.params.runDate ?? "";
    const affectedRef = {
      guid: validation.params.guid,
      runDate,
    };
    const isCancelled = answer.statusLabel === "cancelled";
    const delayMinutes = answer.delayMinutes ?? 0;
    const board = effectiveOrigin
      ? buildBoardAnswer({
          ...viewDeps,
          crs: effectiveOrigin,
          toCrs: effectiveDest || undefined,
        })
      : null;
    const candidates: CandidateService[] =
      board && !isFailureBody(board) && "rows" in board
        ? (board.rows as Array<Record<string, unknown>>).map((row) => ({
            guid: String(row.guid ?? row.serviceGuid ?? ""),
            runDate: String(row.runDate ?? runDate),
            originCrs: effectiveOrigin,
            destinationCrs: effectiveDest,
            scheduledDeparture: String(row.scheduledDeparture ?? row.scheduledTime ?? ""),
            expectedDeparture: row.expectedDeparture ? String(row.expectedDeparture) : null,
            platform: row.platform ? String(row.platform) : null,
            delayMinutes: typeof row.delayMinutes === "number" ? row.delayMinutes : 0,
            cancelled: row.statusLabel === "cancelled",
          }))
        : [];
    const disruption = buildDisruptionAlternatives({
      affectedService: affectedRef,
      cancelled: isCancelled,
      terminatedShort: false,
      delayMinutes,
      destinationCrs: effectiveDest,
      candidates,
    });
    return {
      status: 200,
      body: disruption ?? {
        issue: null,
        affectedService: affectedRef,
        alternatives: [],
      },
    };
  };

  const route = async (req: IncomingMessage, requestUrl: URL): Promise<Reply> => {
    const { pathname } = requestUrl;
    const query = requestUrl.searchParams;
    if (pathname === "/load") return loadReply(req.method);
    if (req.method === "GET") {
      if (pathname === "/network-map") return networkMapReply();
      if (pathname === "/network") return networkReply(query);
      if (pathname === "/board") return boardReply(query);
      if (pathname === "/service") return serviceReply(query);
      if (pathname === "/service/alternatives") return serviceAlternativesReply(query);
    }
    if (pathname === "/pair" && req.method === "POST") return pairReply(req);
    return { status: 404, body: { error: "not found" } };
  };

  return createServer(async (req, res) => {
    try {
      const requestUrl = new URL(req.url ?? "/", "http://localhost");
      if (simulator) {
        const header = simulator.clockHeaderValue();
        if (header) {
          res.setHeader("X-Simulated-Clock", header);
        }
        if (
          requestUrl.pathname === "/sim" ||
          requestUrl.pathname.startsWith("/sim/")
        ) {
          const body =
            req.method === "POST"
              ? ((await readJsonBody(req)) as Record<string, unknown>)
              : null;
          if (handleSimRoute(simulator, req, res, requestUrl.pathname, body)) {
            return;
          }
        }
      }
      const reply = await route(req, requestUrl);
      sendJson(res, reply.status, reply.body, req);
    } catch {
      // Never send internal error text to the client. Nothing is logged here:
      // /board and /service must stay silent in the log (NFR8.2).
      sendJson(res, 500, { error: "internal server error" }, req);
    }
  });
}
