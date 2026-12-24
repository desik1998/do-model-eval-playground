# Model Eval Playground

Run one prompt across several DigitalOcean models and compare the answers side by side, with speed, cost and an unbiased AI evaluation in one view.

## Demo

[![Watch the demo](docs/screenshots/demo-thumbnail.png)](https://github.com/desik1998/do-model-eval-playground/releases/download/demo-video/model-eval-playground-demo.mp4)

**[Watch the demo video](https://github.com/desik1998/do-model-eval-playground/releases/download/demo-video/model-eval-playground-demo.mp4)** (10:41, MP4, played at 1.5×)

| Time | Section |
| --- | --- |
| 0:00 | Problem statement |
| 1:15 | Product walkthrough |
| 4:07 | End-to-end flow, with design, tradeoffs and production readiness |
| 7:30 | Roadmap discussion |

## What the service does

- **Parallel streaming:** every selected model answers at the same time, and each answer streams into its own card.
- **Metrics:** time to first token, total time, tokens and estimated cost, with the winner of each metric highlighted.
- **Unbiased evaluation:** Kimi K3.1 Pro reviews the answers without seeing model names, then recommends one.
- **Smart reruns:** unchanged answers are reused. Only new or changed models run again, and any failed card can be retried on its own.

## Docs

| Doc | What it covers |
| --- | --- |
| [Design](docs/design.md) | Problem, requirements, scope, system design and tradeoffs |
| [Tradeoffs](docs/tradeoffs.md) | Every product, tech and PoC decision on one page |
| [Screens](docs/screens.md) | A walkthrough of every screen |
| [API](docs/api.md) | Endpoints, stream events and errors |
| [Production readiness](docs/production-readiness.md) | What changes before real customers use it |
| [Roadmap](docs/roadmap.md) | Where the product goes next |

## Run locally

You need JDK 21, Maven 3.9+, Node 22.12+ and npm.

**1. Start the backend** (sample mode by default, no key or credits needed):

```sh
cd backend
mvn spring-boot:run
```

**2. Start the frontend** in a second terminal:

```sh
cd frontend
npm ci
npm run dev
```

Open the URL Vite prints. It forwards `/api` to the backend on port 8080.

Sample mode returns scripted answers for the built-in sample prompts. To use real models with your own prompts, switch to live mode.

**Live mode** (billable):

```sh
cd backend
INFERENCE_MODE=live MODEL_ACCESS_KEY=<your DigitalOcean key> mvn spring-boot:run
```

Keep the key in the backend only. Never put it in frontend code or a `VITE_` variable.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `INFERENCE_MODE` | `mock` | `mock` for sample answers, `live` for real DigitalOcean models |
| `MODEL_ACCESS_KEY` | none | DigitalOcean Serverless Inference key. Required in live mode |
| `JUDGE_REASONING_EFFORT` | `high` | Evaluator effort: `low`, `medium`, `high` or `max` |
| `MAX_CONCURRENT_COMPARISONS` | `8` | Comparisons per instance. Extra requests get HTTP 429 |

Timeouts and other settings are in [application.properties](backend/src/main/resources/application.properties). The model catalog is in [models.json](backend/src/main/resources/models.json).

## Tests

```sh
# Backend unit tests (JUnit, Mockito) and formatting check
cd backend && mvn clean verify

# Browser tests (Playwright), with the backend running in sample mode
cd frontend
npm ci && npm run build
npx playwright install chromium
npm run e2e
```

The live browser tests are skipped by default because they call real models. To run them, start a live backend that serves the built frontend, then set `E2E_URL` to its address and `LIVE_E2E=1`.

## Deploy

The app runs on DigitalOcean App Platform using [.do/app.yaml](.do/app.yaml):

- **One service:** the root [Dockerfile](Dockerfile) builds the frontend, bundles it into the backend, and serves both from one URL.
- **Live mode:** the spec sets `INFERENCE_MODE=live`. `MODEL_ACCESS_KEY` is stored as an encrypted secret in the app, never in the repo.
- **Streaming:** the stream is sent with `Cache-Control: no-store, no-transform` so the edge passes it through. App Platform's `disable_edge_cache` setting requires a custom domain, so it is not used.

To deploy your own copy:

1. Change the `repo` in `.do/app.yaml` to your GitHub repository.
2. Create the app from the spec, then add `MODEL_ACCESS_KEY` as an encrypted secret in the App Platform console.
3. For later spec changes, start from `doctl apps spec get <app-id>`, so the stored secret is kept.

The demo is public and live for the review window, with no login or spending cap. It will be taken down after the review. See [Production readiness](docs/production-readiness.md) for what a real launch needs.

## Project layout

```
backend/    Spring Boot API: controller, service, client, model, dto
frontend/   React + TypeScript UI, with Playwright tests in e2e/
docs/       Design, screens, API, production readiness, roadmap
.do/        App Platform spec
Dockerfile  One image: builds the frontend and serves it from the backend
AGENTS.md   Guidance for coding agents
```
