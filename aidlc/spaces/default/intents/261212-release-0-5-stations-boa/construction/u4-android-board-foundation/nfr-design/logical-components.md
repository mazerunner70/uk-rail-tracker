# Logical components: U4 `u4-android-board-foundation`

The logical inventory for Infrastructure Design (which, for this release, adds nothing: the Unit is built into the existing Android app). Components are named as in `inception/domain-design/components.md`. "Pure" means no clock read inside the projector, no I/O, no logging. Requirements are in `../nfr-requirements/security-requirements.md` and `../nfr-requirements/tech-stack-decisions.md`. Behaviour is in `../functional-design/functional-spec.md`. Seams are in `contract-summary.md` (C6, C8, C9).

| Component | Kind | Failure domain | Rules | NFR patterns applied |
|---|---|---|---|---|
| `ServiceDayClock` | pure, `:domain` | none | BR1.1 to BR1.7 | injected London clock (NFR6.2, NFR1.2) |
| `BoardProjector` | pure, `:domain` | none | BR3.x, BR4.x, BR5.1 | pure projection, platform dash (NFR1.2, NFR9.1, NFR10.1) |
| `BoardTimingRecorder` | pure plus sink, `:domain` | a dropped debug line | BR7.1 to BR7.3 | allow-list, debug flag at composition root (NFR7.1, NFR8.1, NFR1.1) |
| `LocalTimetableApiClient` (changed) | edge, `:app` | one board or service ask | BR2.1 to BR2.3 | timeouts, additive decode, ignore unknown keys, typed failures (NFR6.3, NFR6.4, NFR7.3, NFR4.1, NFR4.2, NFR4.3) |
| `BoardRepository` | edge, `:app` | one board or calling-points ask | BR6.1, BR6.2 | load gate, no cache, no throw across the seam, refuse blank guid (NFR3.1, NFR7.5, NFR7.6, NFR5.1) |
| `LegacyDepartureBoard` | unchanged | Home and the worker | characterisation | AC5.3.3 (NFR6.7, NFR4.2) |
| `StationVBoard` | unchanged | Explore | fixture only | BR8.1 (NFR6.6) |

## Failure domains and blast radius

| Domain | A failure here | Reaches |
|---|---|---|
| One board ask | typed `BoardFailure` | that ask only; Home and Explore stay on the legacy path |
| One calling-points ask | `NotFound` or typed `BoardFailure` | that expand only |
| Load gate not ready | typed failure, not a blank success | the new repository path |
| Timing sink | a line that fails the allow-list is not written | debug logs only; a release build writes nothing |
| Legacy path | unchanged | Home, the worker and Explore |

## Shared resources

| Resource | Shared by | Isolation |
|---|---|---|
| OkHttp client and timeouts | legacy and new requests | same 15 s / 30 s; no retry |
| Load gate | DepartureRepository and BoardRepository | ensureReady before the network call |
| Injected London clock | clock, projector callers | tests inject a fixed clock and another JVM default zone |
| Shared board fixture | `:domain` tests | read-only copy from U1 |

## Handover to Infrastructure Design

Nothing is deployed, scaled or provisioned by this Unit. It adds no port, volume, environment variable or service. The composition root binds the timing recorder `enabled` flag to the debug build.
