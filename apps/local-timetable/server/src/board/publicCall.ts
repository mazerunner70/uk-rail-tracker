/**
 * The public-call classifier (BR1.1 to BR1.5, BR1.7). Pure: no clock, no database, no logging.
 * Shared by the CIF loader (which stores the cleaned times) and by the board read (which
 * reclassifies stored times itself, so a database loaded before the fix gives the same answers).
 */

export type StopRole = "origin" | "intermediate" | "destination";

export type ClassifiedCall = {
  /** Public arrival after cleaning, or null. */
  arr: string | null;
  /** Public departure after cleaning, or null. */
  dep: string | null;
  /** True when the stop is not a public call (it has no real public time). */
  pass: boolean;
};

/** One stored calling point, with its scheduled public times as stored. */
export type StoredStopTimes = {
  seq: number;
  crs: string | null;
  publicArr: string | null;
  publicDep: string | null;
};

/** One public call of a schedule: scheduled values only, in stop order (entities.md PublicStop). */
export type ClassifiedStop = {
  seq: number;
  crs: string | null;
  publicArr: string | null;
  publicDep: string | null;
};

/**
 * A public call with its physical times: minutes since 00:00 of the run date,
 * one whole day (1440) added for each backward step of the scheduled times (BR3.5).
 */
export type PublicStop = ClassifiedStop & {
  physicalArr: number | null;
  physicalDep: number | null;
};

/** The read model of a schedule's public calls on one run date (entities.md PublicCallView). */
export type PublicCallView = {
  serviceGuid: string;
  trainUid: string;
  runDate: string;
  cancelled: boolean;
  calls: PublicStop[];
};

const NO_TIME = "0000";
const REAL_MIDNIGHT_PARTNERS: ReadonlySet<string> = new Set(["2358", "2359"]);

function isAbsent(time: string | null): boolean {
  return time === null || time === "" || time === NO_TIME;
}

function intermediate(arr: string | null, dep: string | null): ClassifiedCall {
  if (isAbsent(arr) && isAbsent(dep)) {
    return { arr: null, dep: null, pass: true }; // Rule A (BR1.1)
  }
  const arrZero = arr === NO_TIME;
  const depZero = dep === NO_TIME;
  if (arrZero && dep !== null && dep !== "" && !depZero) {
    // Rule B (BR1.2): a "0000" in one field only is "no time", unless the other is 2358 or 2359.
    return REAL_MIDNIGHT_PARTNERS.has(dep)
      ? { arr, dep, pass: false }
      : { arr: null, dep, pass: false };
  }
  if (depZero && arr !== null && arr !== "" && !arrZero) {
    return REAL_MIDNIGHT_PARTNERS.has(arr)
      ? { arr, dep, pass: false }
      : { arr, dep: null, pass: false };
  }
  return { arr: arr === "" ? null : arr, dep: dep === "" ? null : dep, pass: false };
}

/**
 * Classify one stop by its role in its schedule.
 * An origin reads only its departure and a destination only its arrival, and a "0000" there is a
 * real time (BR1.3). An intermediate stop goes through Rule A, then Rule B.
 */
export function classifyPublicCall(
  arr: string | null,
  dep: string | null,
  role: StopRole,
): ClassifiedCall {
  if (role === "origin") {
    const time = dep === "" ? null : dep;
    return { arr: null, dep: time, pass: time === null };
  }
  if (role === "destination") {
    const time = arr === "" ? null : arr;
    return { arr: time, dep: null, pass: time === null };
  }
  return intermediate(arr, dep);
}

function roleAt(index: number, count: number): StopRole {
  if (index === 0) return "origin";
  if (index === count - 1) return "destination";
  return "intermediate";
}

/**
 * The public calls of a schedule from its stored stops (BR1.5, BR1.7).
 * Position is the stop's place among all stored stops, in `seq` order, whatever the stored activity says.
 */
export function classifyStops(stored: readonly StoredStopTimes[]): ClassifiedStop[] {
  const out: ClassifiedStop[] = [];
  stored.forEach((stop, index) => {
    const call = classifyPublicCall(stop.publicArr, stop.publicDep, roleAt(index, stored.length));
    if (call.pass) return;
    out.push({ seq: stop.seq, crs: stop.crs, publicArr: call.arr, publicDep: call.dep });
  });
  return out;
}
