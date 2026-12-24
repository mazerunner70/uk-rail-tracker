import { statSync } from "node:fs";
import { locateLatestMca } from "./dayMcaLocator.js";
import { LOAD_FAIL_SENTENCE, locateFailureSentence } from "./loadSentences.js";
import type { LoadProgress } from "./loadProgress.js";
import {
  createLoadProgressStore,
  type LoadProgressStore,
} from "./loadProgressStore.js";
import {
  createMcaBodyState,
  flushBodyDraft,
  seekHeaderRecord,
  stepMcaBodyLine,
} from "./mcaLoadSteps.js";
import { iterateMcaLines } from "./mcaStream.js";
import { writeNetworkDiagram } from "./networkSchematicFile.js";
import { CONTAINER_MCA_DIR, CONTAINER_SQLITE_PATH } from "./paths.js";
import { openTimetableReader } from "./sqliteReader.js";
import {
  openReplacement,
  type OpenDatabase,
  type ReplacementSession,
} from "./sqliteReplacer.js";

export type OverlayHooks = {
  pause: () => Promise<void>;
  resume: () => Promise<void>;
};

export type LoadController = {
  start: () => LoadProgress;
  startOnBoot: () => LoadProgress;
  progress: () => LoadProgress;
};

export type LoadControllerOptions = {
  mcaDir?: string;
  sqlitePath?: string;
  store?: LoadProgressStore;
  beforeWork?: () => Promise<void>;
  openDatabase?: OpenDatabase;
  overlay?: OverlayHooks;
};

type LoadFailReason = keyof typeof LOAD_FAIL_SENTENCE;

function failLoad(store: LoadProgressStore, sentence: string): void {
  const timetableDate = store.get().timetableDate;
  store.set({
    state: "failed",
    sentence,
    ...(timetableDate ? { timetableDate } : {}),
  });
}

function failLoadReason(store: LoadProgressStore, reason: LoadFailReason): void {
  failLoad(store, LOAD_FAIL_SENTENCE[reason]);
}

function setRunningProgress(
  store: LoadProgressStore,
  howFar: string,
  headerAccepted: boolean,
  bytesRead?: number,
  fileBytes?: number,
): void {
  if (store.get().state !== "running") {
    return;
  }
  const sentence = headerAccepted
    ? "Reading the MCA."
    : "Looking for the latest MCA.";
  const timetableDate = store.get().timetableDate;
  store.set({
    state: "running",
    howFar,
    sentence,
    ...(timetableDate ? { timetableDate } : {}),
    ...(bytesRead === undefined
      ? {}
      : { bytesRead, fileBytes: fileBytes ?? store.get().fileBytes }),
  });
}

function insertIfReady(
  session: ReplacementSession,
  journey: ReturnType<typeof flushBodyDraft>,
): void {
  if (journey) {
    session.insertJourney(journey);
  }
}

type LoadOptions = {
  mcaDir: string;
  sqlitePath: string;
  store: LoadProgressStore;
  beforeWork?: () => Promise<void>;
  openDatabase?: OpenDatabase;
  overlay?: OverlayHooks;
};

/** What a load has accepted so far, shared with the failure handler. */
type LoadRun = {
  headerAccepted: boolean;
  sequence: string;
  session: ReplacementSession | null;
};

function acceptHeader(options: LoadOptions, run: LoadRun, sequence: string): void {
  const { store } = options;
  run.headerAccepted = true;
  run.sequence = sequence;
  setRunningProgress(store, store.get().howFar ?? "0", true);
  const afterHeader = store.get();
  store.set({
    state: "running",
    howFar: afterHeader.howFar ?? "0",
    sentence: "Writing the timetable file.",
    ...(afterHeader.timetableDate ? { timetableDate: afterHeader.timetableDate } : {}),
    bytesRead: afterHeader.bytesRead,
    fileBytes: afterHeader.fileBytes,
  });
  run.session = openReplacement(options.sqlitePath, {
    openDatabase: options.openDatabase,
  });
}

/** Streams the MCA file into the replacement session; "header-refused" if the header is invalid. */
async function ingestMca(
  options: LoadOptions,
  path: string,
  run: LoadRun,
): Promise<"header-refused" | "done"> {
  const body = createMcaBodyState();
  for await (const line of iterateMcaLines(path, (readProgress) => {
    setRunningProgress(
      options.store,
      readProgress.howFar,
      run.headerAccepted,
      readProgress.bytesRead,
      readProgress.fileBytes,
    );
  })) {
    if (!run.headerAccepted) {
      const header = seekHeaderRecord(line, path);
      if (header.kind === "blank") continue;
      if (header.kind === "invalid") return "header-refused";
      acceptHeader(options, run, header.sequence);
      continue;
    }
    if (!run.session) break;
    const step = stepMcaBodyLine(body, line);
    insertIfReady(run.session, step.flush);
    if (step.stop) break;
  }
  if (run.session) insertIfReady(run.session, flushBodyDraft(body));
  return "done";
}

/** Lays out the network map; on failure marks the load failed and returns false. */
async function layoutNetworkMap(options: LoadOptions): Promise<boolean> {
  const { store } = options;
  const afterWrite = store.get();
  store.set({
    state: "running",
    howFar: afterWrite.howFar ?? "100",
    sentence: "Laying out the network map.",
    ...(afterWrite.timetableDate ? { timetableDate: afterWrite.timetableDate } : {}),
    bytesRead: afterWrite.bytesRead,
    fileBytes: afterWrite.fileBytes,
  });
  try {
    await writeNetworkDiagram(options.sqlitePath);
    return true;
  } catch (layoutErr) {
    const message = layoutErr instanceof Error ? layoutErr.message : String(layoutErr);
    console.error("network schematic layout failed", message);
    failLoad(store, "The network map could not be laid out.");
    return false;
  }
}

function sqliteLoadDay(sqlitePath: string): string | null {
  const opened = openTimetableReader(sqlitePath);
  if (!opened.ok) return null;
  try {
    const row = opened.db
      .prepare("SELECT value FROM feed_meta WHERE key = ?")
      .get("load_day") as { value: string } | undefined;
    return row?.value ?? null;
  } catch {
    return null;
  } finally {
    opened.db.close();
  }
}

/** True when the current SQLite file already holds this MCA. */
function alreadyHolds(
  sqlitePath: string,
  mcaPath: string,
  timetableDate: string,
): boolean {
  if (sqliteLoadDay(sqlitePath) !== timetableDate) return false;
  try {
    return statSync(mcaPath).mtimeMs <= statSync(sqlitePath).mtimeMs;
  } catch {
    return false;
  }
}

async function runLoad(options: LoadOptions): Promise<void> {
  const { store, overlay } = options;
  await overlay?.pause();
  await options.beforeWork?.();

  const located = locateLatestMca(options.mcaDir);
  if (!located.ok) {
    failLoad(store, locateFailureSentence(located.reason));
    await overlay?.resume();
    return;
  }

  store.set({
    state: "running",
    howFar: store.get().howFar ?? "0",
    sentence: "Looking for the latest MCA.",
    timetableDate: located.timetableDate,
  });

  const run: LoadRun = { headerAccepted: false, sequence: "", session: null };
  try {
    const outcome = await ingestMca(options, located.path, run);
    if (outcome === "header-refused" || !run.headerAccepted) {
      failLoadReason(store, "headerRefused");
      await overlay?.resume();
      return;
    }
    if (!run.session) {
      failLoadReason(store, "mcaFileUnreadable");
      await overlay?.resume();
      return;
    }
    run.session.finalize({
      loadDay: located.timetableDate,
      hdSequence: run.sequence,
    });
    if (!(await layoutNetworkMap(options))) {
      // Timetable file remains; overlay resumes so live data can still attach.
      await overlay?.resume();
      return;
    }
    store.set({
      state: "succeeded",
      howFar: "100",
      sentence: "The timetable is loaded.",
      timetableDate: located.timetableDate,
      bytesRead: store.get().bytesRead ?? store.get().fileBytes,
      fileBytes: store.get().fileBytes,
    });
    await overlay?.resume();
  } catch (err) {
    run.session?.abortMissing();
    failLoadReason(store, run.headerAccepted ? "writeFailed" : "mcaFileUnreadable");
    if (run.headerAccepted) {
      const message = err instanceof Error ? err.message : String(err);
      console.error("mca-load failed", message);
      // File deleted by abortMissing — stay paused.
    } else {
      await overlay?.resume();
    }
  }
}

export function createLoadController(
  options: LoadControllerOptions = {},
): LoadController {
  const mcaDir = options.mcaDir ?? CONTAINER_MCA_DIR;
  const sqlitePath = options.sqlitePath ?? CONTAINER_SQLITE_PATH;
  const store = options.store ?? createLoadProgressStore();

  const start = (): LoadProgress => {
    if (store.get().state === "running") {
      return store.get();
    }
    store.set({
      state: "running",
      howFar: "0",
      sentence: "Looking for the latest MCA.",
    });
    void runLoad({
      mcaDir,
      sqlitePath,
      store,
      beforeWork: options.beforeWork,
      openDatabase: options.openDatabase,
      overlay: options.overlay,
    });
    return store.get();
  };

  return {
    start,
    startOnBoot: () => {
      if (store.get().state === "running") {
        return store.get();
      }
      const located = locateLatestMca(mcaDir);
      if (located.ok && alreadyHolds(sqlitePath, located.path, located.timetableDate)) {
        store.set({
          state: "succeeded",
          howFar: "100",
          sentence: "The timetable is loaded.",
          timetableDate: located.timetableDate,
        });
        void options.overlay?.resume().catch((err: unknown) => {
          const text = err instanceof Error ? err.message : String(err);
          console.error("kafka overlay resume failed", text);
        });
        return store.get();
      }
      return start();
    },
    progress: () => store.get(),
  };
}
