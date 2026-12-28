---
id: KDD-012
title: Disruption recovery & backend-computed alternative trains
type: Architecture & design decision
status: accepted
date: 2026-12-28
app: local-timetable
related:
  - docs/kdd/011-live-journey-on-train.md
  - docs/kdd/008-board-contract.md
source_of_truth:
  - apps/local-timetable/server/
  - apps/local-timetable/android/domain/
---

# KDD-012 — Disruption recovery & backend-computed alternative trains

## Context

In **Release 0.7 — Epic 4 (`SCRUM-104` / `SCRUM-111`)**, commuters need actionable alternative train suggestions when their boarded or watched service is disrupted (`CANCELLED`, `TERMINATED_SHORT`, or `HEAVILY_DELAYED` at ≥ 10 minutes late).

Mobile clients on flaky rail connections should not have to orchestrate multiple station-board requests, filter calling points, and rank catchable trains on-device.

## Decision

1. **Backend-computed alternatives:** The server owns the workup of catchable alternative trains and returns a compact, network-cheap payload so clients can react immediately to disruption events.
2. **Typed disruption issue enum + exact service reference:** Every disruption response carries:
   - `issue`: one of `CANCELLED`, `TERMINATED_SHORT`, or `HEAVILY_DELAYED` (≥ 10 min late)
   - `affectedService`: `{ guid, runDate }` referencing the exact impacted train
   - `alternatives`: a simple ordered list of catchable trains to the same destination (`guid`, `runDate`, `originCrs`, `destinationCrs`, `scheduledDeparture`, `expectedDeparture`, `platform`, `delayMinutes`)
3. **Keep it simple now, extensible later:** The initial enum and response shape cover single-leg direct alternatives. Future releases can add interchange/split-ticket routing, reason codes, or crowd-sourced recovery without breaking existing clients.

## Consequences

- **Pros:** Minimal mobile bandwidth, single source of truth across Android and future web consumers, easy to test deterministically with unit tests.
- **Cons:** Slight increase in server endpoint logic, mitigated by reusing existing board/timetable lookup helpers.
