# Technology decisions: U2 `u2-server-board`

No new runtime dependency and no new tool. The Unit uses the stack the server already has; the table records the choices that were open.

| ID | Decision | Choice | Rationale | Alternative rejected | Upstream |
|---|---|---|---|---|---|
| NFR6.1 | Language and module style | TypeScript strict, NodeNext ES modules, `.js` import suffixes, `import type`, named exports, `type` aliases, no `interface`, `enum`, default export or `any` | Team convention for the server (`senior-typescript.mdc`); keeps the type-check meaningful | A looser style for the new folder | NFR4, NFR6 |
| NFR6.2 | Code shape | Pure functions for every rule that can be pure (`ServiceDayModule`, the public-call classifier, the filters, the order, the paging counts); the database, clock, environment and logger only at the edges | Each rule is testable alone and the fixture driver can call the pure steps | Rules inside the query code | NFR6 |
| NFR6.3 | Where the code lives | New folder `apps/local-timetable/server/src/board/` for the new board code; the loader, writer and schema files keep their places; `trainViews.ts` keeps `/network` and `/pair` and calls the new code for `/board` and `/service` | Named in the Unit; keeps the diff reviewable | Growing `trainViews.ts` further | NFR4 |
| NFR5.1 | Database access | `better-sqlite3` (existing), prepared statements, one read-only connection per request, bound parameters only | No new dependency; matches the writer | An ORM or a query builder | NFR5, NFR7 |
| NFR4.1 | Window functions and SQL features | Not required. Physical time and the filters are worked out in memory on the candidate result | Keeps the rules pure and testable; no dependence on the bundled SQLite version | A recursive query for the rollover | NFR4 |
| NFR4.2 | Schema change | Two nullable text columns (`calling_points.live_run_date`, `applied_updates.update_run_date`): in the new-load schema, and added by the writer to an older file, as the live columns are today. The reader never alters the file and does not extend its `older-schema` column test | Additive; an old file stays readable (BR5.7) | A new table; bumping the schema version, which would 503 old files | NFR4, NFR5 |
| NFR6.4 | Test framework | `node:test` through `tsx`, as today. The `test` script in `package.json` lists its folders, so the new test folder `test/board/` must be added to that list and to its own `test:board` script | Without the edit the new tests would not run in CI | Leaving the glob list unchanged | NFR6 |
| NFR6.5 | Shared fixture | The server test driver reads `apps/local-timetable/contract/board/` through the U1 loader and imports its types; the server does not copy the folder | One source (ADR-013) | A copy in `server/test` | NFR6 |
| NFR6.6 | Coverage floor | 80 percent of lines in the new and changed board modules, from the classic scope's testing posture | Org default for the scope | None | NFR6 |
| NFR6.7 | Type-check | `pnpm --dir apps/local-timetable/server typecheck` passes; a layer is done when its tests and the type-check pass | NFR6 | None | NFR6 |
| NFR6.8 | CI | The path-limited workflow U1 adds runs the server tests and type-check on changes under `apps/local-timetable/server/**` and the fixture folder | Delivery guardrail (US5.7) | A new workflow in this Unit | NFR6 |
| NFR4.3 | Compatibility rule | Additive wire changes only; a decoder ignores unknown fields; the golden responses and KDD-008 change in the same pull request | NFR4; KDD-008 | None | NFR4 |
