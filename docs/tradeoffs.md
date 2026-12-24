# Model Eval Playground: Tradeoffs

## Product

| # | Decision | Chosen | Alternatives | Why | Details |
| --- | --- | --- | --- | --- | --- |
| 1 | Judging | Blind AI evaluation by Kimi K3.1 Pro at high effort, which customers can turn off | Named judging; a faster non-reasoning judge; an evaluation that always runs | Hiding model names reduces brand bias, comparing several answers needs reasoning, and making it optional avoids an extra paid call when the metrics are enough. | [5.3](design.md#53-design-decisions), [FR 15](design.md#31-functional-requirements) |
| 2 | Results | Measured winners for time and cost, shown apart from the AI verdict, plus a recommendation that weighs quality, speed and cost | A single blended score; a quality-only winner | Measured facts stay exact, the AI judgment is clearly an opinion, and the best answer is not the right choice if it is much slower or costlier. | [5.1](design.md#51-user-experience-design), [FR 11](design.md#31-functional-requirements), [NFR 9](design.md#32-non-functional-requirements) |
| 3 | Partial failures | Each failed card shows its reason and a Retry button while the others continue | Failing the whole comparison | One slow or broken model should never cost the customer the other answers. | [FR 14, 17](design.md#31-functional-requirements) |
| 4 | Reruns | Results stay on screen until Run, and only changed models run again | Clearing results on every edit; regenerating every model | Customers can compare old answers while deciding what to change, and save time and cost when only one model changes. | [5.3](design.md#53-design-decisions), [FR 12, 13](design.md#31-functional-requirements) |
| 5 | Layout | One page, with side-by-side or stacked cards | Separate pages for setup and results | Customers tweak and rerun often, so the prompt, settings and results stay in view together. | [5.1](design.md#51-user-experience-design) |
| 6 | Settings | Edits apply on Run, and invalid values block Run | An Apply button per model | It takes fewer clicks, and mistakes are caught before they reach the provider. | [Screens](screens.md) |
| 7 | Reasoning wait | A "Thinking…" status with a timer | Streaming the model's reasoning text | It shows progress during reasoning that can last 30 seconds or more, without adding stream events to the PoC. | [Screens](screens.md), [Production readiness](production-readiness.md) |
| 8 | First run | Two default models, and a sample mode with scripted answers that needs no key | All seven models preselected; a live-only demo | Anyone can see a real comparison quickly and run the tests without credentials or charges. | [Screens](screens.md), [5.6](design.md#56-code-level-decisions) |

## Tech

| # | Decision | Chosen | Alternatives | Why | Details |
| --- | --- | --- | --- | --- | --- |
| 1 | Streaming | Server-Sent Events over a REST call, streaming from DigitalOcean through to the browser | WebSockets; waiting for full answers | The traffic is one request followed by a one-way stream, answers appear as they are written, and time to first token can be measured. | [5.3](design.md#53-design-decisions) |
| 2 | Requests | One request runs every model, then the evaluation | One request per model, plus a separate evaluation call | The backend knows when every model has finished and passes the answers to the evaluator, so the browser never uploads them again. | [5.3](design.md#53-design-decisions) |
| 3 | Concurrency | Virtual threads | Reactive streams (WebFlux) | The work is mostly waiting on models, and plain blocking code is easier to read and debug. | [5.6](design.md#56-code-level-decisions) |
| 4 | Timeouts and retries | 20 seconds to the first token (120 for reasoning models), 5 minutes per model, and retries only when the customer asks | One long timeout; automatic retries | A stuck model fails fast without blocking the rest, reasoning models get time to think, and retrying a streamed call automatically could bill twice. | [NFR 7](design.md#32-non-functional-requirements), [5.6](design.md#56-code-level-decisions) |
| 5 | Capacity | 8 comparisons and 32 model calls per instance, with HTTP 429 or BUSY beyond that | Unbounded queueing | A clear busy response beats slow failures and protects both the instance and the provider quota. | [API](api.md#4-errors) |
| 6 | Hosting | App Platform for the service, Serverless Inference for the models | Droplets, DOKS or Functions; dedicated GPU inference | It is the least to operate, has HTTPS, secrets and autoscaling built in, and per-token pricing suits many models with uneven demand. | [5.4](design.md#54-compute-choices) |
| 7 | Deployment shape | One service that serves both the UI and the API, with `no-store, no-transform` headers on the stream | A separate static site behind the CDN; the `disable_edge_cache` setting | App Platform allows `disable_edge_cache` only with a custom domain and no static site, and the headers alone streamed correctly through the edge. | [5.4](design.md#54-compute-choices), [README](../README.md#deploy) |
| 8 | Evaluator output | A structured verdict, validated, with labels mapped back to model names | Free-text output | A malformed or invented verdict is rejected instead of shown. | [NFR 8](design.md#32-non-functional-requirements) |
| 9 | Architecture | Layered, with interfaces only for the live and mock implementations | Hexagonal | One provider and no database don't justify the extra layers. | [5.6](design.md#56-code-level-decisions) |
| 10 | Model catalog | A static `models.json`, validated at startup | Discovering models at runtime | Finding the right DigitalOcean APIs for the latest models, prices and supported settings needs more work, so the demo uses a catalog verified live. | [5.3](design.md#53-design-decisions) |
| 11 | Testing | Unit and browser tests against sample mode, with live tests on demand | Live tests on every run | They are fast, free and repeatable, and the paid tests run only when needed. | [5.6](design.md#56-code-level-decisions) |

## PoC

| # | Decision | Chosen | Alternatives | Why | Details |
| --- | --- | --- | --- | --- | --- |
| 1 | Access | Public, with no login or spending cap | Authentication and spend controls | Reviewers can open it instantly, and the exposure is limited to the review window. | [Scoping](design.md#4-scoping), [Production readiness](production-readiness.md) |
| 2 | Output length | Answers capped at 16K tokens per model and read by one evaluator call | Long answers per model, read in parts by an agentic evaluator | A seven-model run stays under $0.40 instead of about $24 and fits within the five-minute limit, and an agentic evaluator takes more time to build. | [5.3](design.md#53-design-decisions) |
| 3 | Earlier answers | The browser sends its earlier answers back on rerun | Signing results or keeping them on the server | Kept simple for the demo, since a browser can only alter its own comparison. Production needs signed or server-stored results. | [5.3](design.md#53-design-decisions), [Production readiness](production-readiness.md) |
| 4 | Scope | One prompt, one turn, text only, with nothing saved | Batches, multi-turn chat, images and saved history | Kept simple for the demo. Multi-turn chat is part of Production readiness, and batches and images are on the roadmap. | [Scoping](design.md#4-scoping), [Production readiness](production-readiness.md), [Roadmap](roadmap.md) |
| 5 | Operations | One instance, deployed manually, which can autoscale to 2–4 instances with traffic | Autoscaling from the start; deploying on every push | It is enough for review traffic at the lowest cost, and the demo can't be redeployed while someone is using it. | [5.4](design.md#54-compute-choices), [README](../README.md#deploy) |
