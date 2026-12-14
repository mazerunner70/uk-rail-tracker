import type { AddressInfo } from "node:net";
import { createTimetableHttpServer, type HttpServerOptions } from "../../src/httpServer.js";

export type Reply = { status: number; text: string; body: unknown };

export type RunningServer = {
  port: number;
  get: (path: string) => Promise<Reply>;
  send: (method: string, path: string) => Promise<Reply>;
  close: () => Promise<void>;
};

/** Starts the timetable HTTP server on a free port. */
export async function startServer(
  options: HttpServerOptions & { sqlitePath: string },
): Promise<RunningServer> {
  const server = createTimetableHttpServer(options);
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", resolve));
  const port = (server.address() as AddressInfo).port;
  const send = async (method: string, path: string): Promise<Reply> => {
    const response = await fetch(`http://127.0.0.1:${port}${path}`, { method });
    const text = await response.text();
    let body: unknown = null;
    try {
      body = text === "" ? null : JSON.parse(text);
    } catch {
      body = null;
    }
    return { status: response.status, text, body };
  };
  return {
    port,
    get: (path) => send("GET", path),
    send,
    close: () => new Promise<void>((resolve) => server.close(() => resolve())),
  };
}

/** A fixed London clock for a test. */
export function fixedClock(date: string, time: string): NonNullable<HttpServerOptions["clock"]> {
  return { calendarYyymmdd: () => date, nowHhmm: () => time };
}
