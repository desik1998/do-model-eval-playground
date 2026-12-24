# Model Eval Playground

This is a time-boxed assessment. Help a developer compare the quality, latency, and estimated
cost of responses to one prompt. Keep the demo easy to run and the implementation easy to explain.

## Working in this repository

- For backend code, build changes, or Java reviews, read [backend/AGENTS.md](backend/AGENTS.md).
- Use [README.md](README.md) for setup, [docs/api.md](docs/api.md) for the HTTP and SSE contract,
  and [docs/design.md](docs/design.md) for tradeoffs. Check the relevant source before changing behavior.
- For walkthroughs, trace the actual classes, explain the tradeoff, and distinguish current behavior
  from recommendations. For implementation, make focused changes and verify the affected path.
- Keep Java and React independently buildable. Coordinate wire changes with `frontend/src/api.ts`,
  event handling, browser tests, and the API documentation.
- Treat these files as guidance for changes. Describe current design choices and their tradeoffs
  in [docs/design.md](docs/design.md). Update the README when setup or defaults change.
- Keep credentials server-side. Use scripted responses for routine checks. Live calls incur charges.
  Never commit keys or customer prompts.

## Verification

| Change | Checks |
| --- | --- |
| Java, Maven, or backend configuration | Run `mvn clean verify` from `backend/` with JDK 21. |
| React or TypeScript | From `frontend/`, install with `npm ci` if needed and run `npm run build`. |
| Streaming, retry, API contract, or visible behavior | Start the backend in mock mode on port 8080. Build the frontend and run `npm run e2e` from `frontend/`. See README for Chromium setup and the alternative `E2E_URL`. |
| Documentation only | Check referenced paths, commands, and claims against the repository. |

Report the checks actually run, any remaining risk, and whether responses were scripted or live.
Use source files for changes. Keep build outputs, dependency caches, and local tools out of commits.

## Code Review Rules

- Prioritize regressions in partial failure handling, billing, privacy, and user-visible correctness.
  For each finding, describe the triggering input, impact, relevant file, and a way to verify the fix.
- Distinguish reproduced defects from risks found by inspection and optional cleanup. State the
  limits of the evidence, especially when a fixture stands in for a live provider.
- Add a focused regression test for a behavioral fix. Keep unrelated formatting and renaming
  out of the fix so a reviewer can follow the change.
- Keep the scope proportional to the assessment. Explain the concrete need for a new dependency,
  service, persistent store, or layer before adding it.
