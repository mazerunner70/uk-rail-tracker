# User Stories Assessment

**Decision: Execute.**

## Rationale

Release 0.5 changes what a person sees and does on the Android station board (reshaped Station Detail, Departures/Arrivals modes, filters, freshness, Nearby polish, pin star). Behaviour such as after-midnight ordering, strict modes, empty states and freshness states is easy to get wrong without per-behaviour acceptance criteria. Stories give each behaviour a testable pass line that the team practice "tests tied to acceptance criteria" (NFR6) needs.

## Factors considered

| Factor | Finding |
|---|---|
| Project type | Enhancement of an existing multi-component system (Android app, Node server, web screen). |
| User-facing scope | Large. Four epics, 10 functional requirement groups. |
| Personas | At least two traveller situations (walk-up at a station, regular commuter with favourites). A maintainer view for server, catalogue, CI and instrumentation work. |
| Complexity signals | Service-day ordering across midnight, strict modes, freshness states with a new board cache, merged per-favourite requests. |
| Cross-team work | One person, three components that must agree (Android, server, web copies of the board logic). |

## Where stories add the most value

- Board rows and modes (FR1, FR2): acceptance criteria per mode, per filter and per interaction.
- Freshness and empty states (FR3): the first-match rule for `Cached`, `Stale` and `Live`, and the three empty states.
- Service-day behaviour (FR2.10, FR6.5): concrete before and after midnight cases.
- Server, catalogue and instrumentation changes (FR6 to FR10): maintainer stories keep them testable and traceable.
