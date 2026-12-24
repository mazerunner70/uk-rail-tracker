import { parseCutover } from "./board/serviceDay.js";
import { createKafkaOverlay } from "./kafkaOverlay.js";
import { createLoadController } from "./start.js";
import { createTimetableHttpServer } from "./httpServer.js";
import { CONTAINER_SQLITE_PATH } from "./paths.js";

const port = Number(process.env.PORT ?? "8080");

const overlay = createKafkaOverlay({ sqlitePath: CONTAINER_SQLITE_PATH });
const load = createLoadController({ overlay });

const cutover = parseCutover(process.env.BOARD_CUTOVER, (message) => console.warn(message));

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
