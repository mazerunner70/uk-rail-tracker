/**
 * Typed disruption issue enum & alternatives workup (SCRUM-111 / Story 4.2 / KDD-012).
 */
export type DisruptionIssue =
  | 'CANCELLED'
  | 'TERMINATED_SHORT'
  | 'HEAVILY_DELAYED';

export interface AffectedServiceRef {
  guid: string;
  runDate: string;
}

export interface AlternativeTrain {
  guid: string;
  runDate: string;
  originCrs: string;
  destinationCrs: string;
  scheduledDeparture: string;
  expectedDeparture: string | null;
  platform: string | null;
  delayMinutes: number;
}

export interface DisruptionAlternativesAnswer {
  issue: DisruptionIssue;
  affectedService: AffectedServiceRef;
  alternatives: AlternativeTrain[];
}

export const HEAVILY_DELAYED_THRESHOLD_MINUTES = 10;

export function classifyDisruptionIssue(input: {
  cancelled: boolean;
  terminatedShort: boolean;
  delayMinutes: number;
}): DisruptionIssue | null {
  if (input.cancelled) return 'CANCELLED';
  if (input.terminatedShort) return 'TERMINATED_SHORT';
  if (input.delayMinutes >= HEAVILY_DELAYED_THRESHOLD_MINUTES) {
    return 'HEAVILY_DELAYED';
  }
  return null;
}

export interface CandidateService {
  guid: string;
  runDate: string;
  originCrs: string;
  destinationCrs: string;
  scheduledDeparture: string;
  expectedDeparture: string | null;
  platform: string | null;
  delayMinutes: number;
  cancelled: boolean;
}

/**
 * Builds the compact disruption alternatives payload per KDD-012.
 * Excludes the affected service itself and any cancelled candidates,
 * and sorts catchable alternatives by effective departure time ascending.
 */
export function buildDisruptionAlternatives(input: {
  affectedService: AffectedServiceRef;
  cancelled: boolean;
  terminatedShort: boolean;
  delayMinutes: number;
  destinationCrs: string;
  candidates: CandidateService[];
  limit?: number;
}): DisruptionAlternativesAnswer | null {
  const issue = classifyDisruptionIssue({
    cancelled: input.cancelled,
    terminatedShort: input.terminatedShort,
    delayMinutes: input.delayMinutes,
  });
  if (!issue) return null;

  const maxItems = input.limit ?? 5;
  const alternatives: AlternativeTrain[] = input.candidates
    .filter(
      (c) =>
        !(
          c.guid === input.affectedService.guid &&
          c.runDate === input.affectedService.runDate
        ) &&
        !c.cancelled &&
        c.destinationCrs === input.destinationCrs,
    )
    .sort((a, b) => {
      const aTime = a.expectedDeparture ?? a.scheduledDeparture;
      const bTime = b.expectedDeparture ?? b.scheduledDeparture;
      return aTime.localeCompare(bTime);
    })
    .slice(0, maxItems)
    .map((c) => ({
      guid: c.guid,
      runDate: c.runDate,
      originCrs: c.originCrs,
      destinationCrs: c.destinationCrs,
      scheduledDeparture: c.scheduledDeparture,
      expectedDeparture: c.expectedDeparture,
      platform: c.platform,
      delayMinutes: c.delayMinutes,
    }));

  return {
    issue,
    affectedService: input.affectedService,
    alternatives,
  };
}
