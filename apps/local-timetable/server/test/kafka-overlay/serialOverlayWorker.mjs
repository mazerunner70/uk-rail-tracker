import { parentPort } from "node:worker_threads";

if (!parentPort) {
  throw new Error("serial overlay worker needs a parent port");
}

const port = parentPort;
let inFlight = 0;

port.on("message", (message) => {
  inFlight += 1;
  if (inFlight > 1) {
    port.postMessage({ type: "overlap" });
  }
  setTimeout(() => {
    inFlight -= 1;
    port.postMessage({
      type: message.type === "pause" ? "paused" : "resumed",
    });
  }, 40);
});
