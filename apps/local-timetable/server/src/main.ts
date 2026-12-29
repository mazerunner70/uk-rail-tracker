import { parseCutover } from "./board/serviceDay.js";
import { createKafkaOverlay } from "./kafkaOverlay.js";
import { createLoadController } from "./start.js";
import { createTimetableHttpServer } from "./httpServer.js";
import { CONTAINER_SQLITE_PATH } from "./paths.js";
import { createAdbEmulatorDriver } from "./simulator/adbDriver.js";
import { createSimulatorCoordinator } from "./simulator/coordinator.js";

const port = Number(process.env.PORT ?? "8080");
const simulatorMode = process.env.SIMULATOR_MODE === "1";
const cutover = parseCutover(process.env.BOARD_CUTOVER, (message) => console.warn(message));

if (simulatorMode) {
  const adb = createAdbEmulatorDriver({
    deviceSerial: process.env.SIMULATOR_ADB_DEVICE,
  });
  const simulator = createSimulatorCoordinator({ adb });
  const server = createTimetableHttpServer({
    cutover,
    simulator,
  });
  server.listen(port, () => {
    console.log(`timetable-query (SIMULATOR_MODE=1) listening on ${port}`);
    console.log(`control panel: http://localhost:${port}/sim`);
  });
} else {
  const overlay = createKafkaOverlay({ sqlitePath: CONTAINER_SQLITE_PATH });
  const load = createLoadController({ overlay });

  const server = createTimetableHttpServer({
    cutover,
    load: {
      startLoad: load.start,
      getLoadProgress: load.progress,
    },
  });

  server.listen(port, () => {
    console.log(`timetable-query listening on ${port}`);
    // startOnBoot resumes the overlay when SQLite is already current, or after
    // the reload finishes. Resuming here as well races the reload's pause.
    load.startOnBoot();
  });
}
