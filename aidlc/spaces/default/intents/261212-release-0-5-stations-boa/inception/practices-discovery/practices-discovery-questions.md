# Practices Discovery — Interview Questions

Asked after the lead draft and three independent reviews (quality, developer, devsecops).
Answers are recorded below as they arrive.

## Way of Working
- Q1 merge_flow: How do changes reach `main`?
- Q2 release_surface: Where does release 0.5 ship, and does the "no dev/staging/prod" rule stay?

## Testing Posture
- Q3 green_bar: What counts as "green" before a layer is done?
- Q4 android_tests: Tests required for changed Android code?
- Q5 parity_and_catalogue: Cross-client board parity and station catalogue checks?

## Deployment
- Q6 ci: CI for release 0.5?

## Code Style
- Q7 lint: Lint / format tooling for 0.5?
- Q8 security: Security checks (secrets, dependencies) for 0.5?

## Answers
- Q1 merge_flow: Always through a GitHub pull request, squash-merged.
- Q2 release_surface: Both local Docker and the existing hand-deployed AWS stack; drop the "no dev/staging/prod" rule, but no new environments.
- Q3 green_bar: Tests pass and the TypeScript type-check passes (add a type-check script for the web app).
- Q4 android_tests: New or characterisation tests for every changed behaviour, tied to story acceptance criteria.
- Q5 parity_and_catalogue: Add a shared fixture for board logic across clients and a catalogue agreement test for the three station lists.
- Q6 ci: Add a path-limited GitHub Actions workflow for server and web tests plus type-check.
- Q7 lint: Add an .editorconfig now; pick linters later.
- Q8 security: Turn on GitHub secret scanning and dependency alerts; nothing local.
