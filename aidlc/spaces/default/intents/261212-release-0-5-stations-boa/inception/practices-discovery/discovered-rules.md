## Mandated

- ALWAYS pass a fully resolved literal absolute path when running `rm -rf` (or an equivalent recursive force delete); never a relative path and never a shell variable.
- ALWAYS create and use a project-local `.venv` for Python dependency installs so they do not pollute the system interpreter.
- ALWAYS merge to `main` through a GitHub pull request that is squash-merged.
- ALWAYS run the TypeScript type-check as part of "green" for TypeScript layers (server and web), alongside the tests.
- ALWAYS add a new or characterisation test for every changed Android behaviour, tied to the acceptance criteria of its story.
- ALWAYS write the new server and UI in TypeScript under `apps/local-timetable/`.
- ALWAYS keep design documentation under `docs/kdd/`, with each KDD opening with a Glossary section.
- ALWAYS derive the CFA / timetable feed sequence from the HD Current File Reference (columns 33-39) and refuse when that field has no three digits.

## Forbidden

- NEVER run `rm -rf` (or an equivalent recursive force delete) against a relative path or a shell variable (`$VAR` / `${VAR}`).
- NEVER import `schedule_poc` from `live-sched`, from the local timetable server or UI, or from a successor package.
- NEVER create or rewrite the SQLite file from the local timetable reader; only the MCA load may replace it (the Kafka overlay updates rows inside it).
- NEVER hardcode Kafka or Darwin API keys, and never commit CIF dumps matched by the root `.gitignore`.
- NEVER make `live-sched` part of the local timetable runtime; it is a proof of concept.
- NEVER add a deployment environment for release 0.5 beyond local Docker Compose and the existing hand-deployed AWS stack.
