import { execFile } from "node:child_process";
import type { TrackPoint } from "./bundleTypes.js";

export type MotionState = "IN_VEHICLE" | "STILL";

export const MOTION_BROADCAST_ACTION =
  "com.ukrailtracker.localtimetable.debug.SIM_MOTION";
export const MOTION_BROADCAST_EXTRA = "motion";

export type EmulatorDriver = {
  /** Send a GPS fix (`lon` before `lat`, explicit `speed` in m/s). */
  sendGeoFix: (point: TrackPoint) => void;
  /** Emit a synthetic `IN_VEHICLE` / `STILL` motion broadcast. */
  sendMotion: (motion: MotionState) => void;
  /** Latest status / warning message if adb or emulator is unavailable. */
  lastWarning: () => string | null;
  /** Resolved emulator serial, if any. */
  deviceSerial: () => string | null;
};

type ExecFileFn = (
  file: string,
  args: string[],
  cb: (error: Error | null, stdout: string, stderr: string) => void,
) => void;

export function createAdbEmulatorDriver(options: {
  deviceSerial?: string;
  exec?: ExecFileFn;
  onWarn?: (msg: string) => void;
} = {}): EmulatorDriver {
  const exec: ExecFileFn = options.exec ?? execFile;
  const onWarn = options.onWarn ?? ((msg) => console.warn(`[simulator-adb] ${msg}`));
  let resolvedSerial: string | null = options.deviceSerial?.trim() || null;
  let lastWarningMsg: string | null = null;
  let lastMotion: MotionState | null = null;
  let discoveryDone = resolvedSerial !== null;
  let discoveryInFlight = false;

  const warnOnce = (msg: string): void => {
    if (lastWarningMsg !== msg) {
      lastWarningMsg = msg;
      onWarn(msg);
    }
  };

  const ensureDevice = (cb: (serial: string | null) => void): void => {
    if (discoveryDone) {
      cb(resolvedSerial);
      return;
    }
    if (discoveryInFlight) {
      cb(null);
      return;
    }
    discoveryInFlight = true;
    exec("adb", ["devices"], (err, stdout) => {
      discoveryInFlight = false;
      discoveryDone = true;
      if (err) {
        warnOnce(`adb unavailable (${err.message}); continuing without emulator GPS/motion injection.`);
        cb(null);
        return;
      }
      const emulators = stdout
        .split(/\r?\n/)
        .map((line) => line.trim())
        .filter((line) => /^emulator-\d+\s+device$/.test(line))
        .map((line) => line.split(/\s+/)[0]);
      if (emulators.length === 1) {
        resolvedSerial = emulators[0];
        lastWarningMsg = null;
        cb(resolvedSerial);
        return;
      }
      if (emulators.length === 0) {
        warnOnce("No connected Android emulator found; continuing without emulator GPS/motion injection.");
      } else {
        warnOnce(
          `Multiple emulators connected (${emulators.join(", ")}); set SIMULATOR_ADB_DEVICE to pick one.`,
        );
      }
      cb(null);
    });
  };

  return {
    sendGeoFix(point: TrackPoint): void {
      ensureDevice((serial) => {
        if (!serial) return;
        // Android emulator console `geo fix` expects longitude BEFORE latitude!
        const args = [
          "-s",
          serial,
          "emu",
          "geo",
          "fix",
          point.lon.toFixed(6),
          point.lat.toFixed(6),
          point.altM.toFixed(1),
          "12",
          point.speedMps.toFixed(2),
        ];
        exec("adb", args, (err) => {
          if (err) {
            warnOnce(`adb emu geo fix failed: ${err.message}`);
          }
        });
      });
    },

    sendMotion(motion: MotionState): void {
      if (motion === lastMotion) return;
      lastMotion = motion;
      ensureDevice((serial) => {
        if (!serial) return;
        const args = [
          "-s",
          serial,
          "shell",
          "am",
          "broadcast",
          "-a",
          MOTION_BROADCAST_ACTION,
          "--es",
          MOTION_BROADCAST_EXTRA,
          motion,
        ];
        exec("adb", args, (err) => {
          if (err) {
            warnOnce(`adb motion broadcast failed: ${err.message}`);
          }
        });
      });
    },

    lastWarning: () => lastWarningMsg,
    deviceSerial: () => resolvedSerial,
  };
}
