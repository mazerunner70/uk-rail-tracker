# Local timetable contract package

The shared agreements for the Release 0.5 station board: the shared fixture folder every consumer asserts, the fixture loader, and the catalogue agreement check. The written contract is [KDD-008](../../../docs/kdd/008-board-contract.md); it is the one authoritative copy of the wire contracts, and this package is the data and tooling behind it.

## Glossary

| Term | Meaning |
|---|---|
| Fixture folder | `board/`: `reasons.json`, `cases/`, `golden/` (KDD-008, C4). |
| Case | One `board/cases/<caseId>.json`: input, requests and expected values per scope. |
| Golden response | One `board/golden/<name>.json`: an exact answer the server, web and Android all assert. |
| Catalogue check | `check:catalogue`: the three station lists agree on codes, names and coordinates (C5). |

## Run

All commands run from the workspace root.

```sh
pnpm --dir apps/local-timetable/contract install
pnpm --dir apps/local-timetable/contract typecheck
pnpm --dir apps/local-timetable/contract test
pnpm --dir apps/local-timetable/contract check:catalogue
```

Or through the parent package: `pnpm --dir apps/local-timetable test:contract` and `pnpm --dir apps/local-timetable check:catalogue`.

- `test` runs the loader tests, the content tests over the real `board/` folder, the catalogue tests and the repository guardrail tests. No test reads the 54.7 MB `stations.xml`; only `check:catalogue` reads the real lists.
- `check:catalogue` exits 0 when the lists agree, 1 with one line per disagreement, 2 for an unreadable input. `--stations`, `--names` and `--geo` point it at other files. Known issues and the source of `stations.xml` are in [`catalogue-known-issues.md`](catalogue-known-issues.md).
- Android reads the same folder through the Gradle system property `board.contract.dir` (`:domain:test`); nothing is copied.

## What is in `board/`

- `reasons.json`: the one shared list of 503 reasons.
- `cases/`: 49 cases. A server case has synthetic services and the expected answers; its `-client` partner has a raw answer and the expected Android and web rows. Every expected value is worked out by hand from the time rules and written beside a description that says which rule it proves. `row-ceiling-cut.json` is the exception: it holds 205 calls, so `scripts/generateCeilingCases.ts` writes it and a test checks it still equals the generator.
- `golden/`: 20 golden responses (a normal, an empty and a legacy 200, a 400 for each invalid-parameter kind, a 503 for each reason, a `/service` 200 and 404).

The case format and its field names are fixed in KDD-008 ("The case format as built").

## Who may change what

- U1 owns the folder, the case format, the loader and the catalogue check. A change to the case format changes the loader, its tests and KDD-008 together.
- U2 (the server) owns C1 to C3. A change to the wire is additive only and starts with the fixture case, then the golden responses and KDD-008 in the same pull request, then the code in each copy.
- Any Unit that finds a wrong expected value fixes it in the fixture, under the owner rules in KDD-008.
- Another Unit may add a case with its `scope`. The scope list changes only with the fixture loader.
- The wording of an `error` string is not part of the contract; tests compare the status and that `error` is present.
