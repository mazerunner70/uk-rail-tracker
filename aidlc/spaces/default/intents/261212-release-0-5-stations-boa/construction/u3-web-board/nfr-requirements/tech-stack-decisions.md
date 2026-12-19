# Technology decisions: U3 `u3-web-board`

No new runtime dependency and no new tool. The Unit uses the stack the web screen already has; the table records the choices that were open. Inputs: `requirements.md` (NFR4, NFR6), `contract-summary.md` (C2, C4), and `aidlc/spaces/default/codekb/uk-rail-tracker/technology-stack.md`. There is no `functional-spec` or `rules` for this Unit (functional design was skipped).

| ID | Decision | Choice | Rationale | Alternative rejected | Upstream |
|---|---|---|---|---|---|
| NFR6.1 | Language and module style | TypeScript strict, bundler resolution as today, ESM, named exports, `import type`, no new `any` | Team convention for `fe`; keeps the type-check meaningful | A looser style for the projector | NFR4, NFR6 |
| NFR6.2 | Code shape | Keep projection rules in pure helpers in `stationBoard.ts` (and related); I/O stays in `apiClient` / `controller` | Matches senior-TypeScript practice; fixture cases call the pure projector | Embedding cancel/upcoming rules inside DOM paint | NFR6 |
| NFR6.3 | Where the code lives | Change `apps/local-timetable/fe/src` (WebBoardProjection) and `fe/test`; WebScreen stays as it is (D20) | Named in the Unit; smallest blast radius | Reworking the whole screen for service-day UI | NFR4 |
| NFR6.4 | Shared fixture | Read `apps/local-timetable/contract/board/` through the U1 loader; assert every case whose scope is `web`; a skipped case states why (AC5.4.2) | One source (ADR-013 / C4) | Copying cases into `fe/test` | NFR6 |
| NFR6.5 | `stopTime.ts` parity | Keep `fe/src/stopTime.ts` a byte copy of the server file; any edit lands in both in the same change | Existing hand-mirrored contract; NFR4 / FR7.2 | Diverging the web copy for board-only needs | NFR4, NFR6 |
| NFR6.6 | Test framework | `node:test` through `tsx` with happy-dom hooks, as today (`pnpm test` in `fe`) | No new runner | Introducing Vitest or Playwright for this Unit | NFR6 |
| NFR6.7 | Type-check | `pnpm --dir apps/local-timetable/fe typecheck` (`tsc --noEmit`) passes; a layer is done when tests and type-check pass | NFR6; script already present | Relying on esbuild alone | NFR6 |
| NFR6.8 | Coverage floor | No line-coverage gate (team posture); every changed board behaviour has a test tied to AC5.4.1–AC5.4.3 | Affirmed testing posture | Adding c8/nyc for this Unit alone | NFR6 |
| NFR6.9 | CI | The path-limited workflow U1 adds runs the web tests and type-check on changes under `apps/local-timetable/fe/**` and the fixture folder | Delivery guardrail (US5.7) | A new workflow in this Unit | NFR6 |
| NFR4.4 | Wire compatibility | Decode additive fields; ignore unknown keys; stay on legacy `/board` requests | NFR4; C2; D20 | Opting the web into service-day mode in 0.5 | NFR4 |
| NFR6.10 | Build | Existing esbuild bundle; no new bundler or framework | Stack already ships the screen | Introducing a UI framework | NFR6 |
