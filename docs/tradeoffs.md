# Model Eval Playground: Tradeoffs

Every major decision on one page, grouped by category and ordered by priority. Each row links to the full reasoning in the [design doc](design.md).

## Product

| # | Decision | Chosen | Gave up | Why | Details |
| --- | --- | --- | --- | --- | --- |
| 1 | Judging | Blind AI evaluation (Kimi K3.1 Pro, high effort) | Named judging; a faster non-reasoning judge | Hiding names reduces brand bias, and comparing several answers needs reasoning. | [5.3](design.md#53-design-decisions) |
| 2 | Quality vs metrics | Measured time and cost winners, separate from the AI verdict | One blended score | Measured facts stay exact, and the AI judgment stays clearly labelled as an opinion. | [5.1](design.md#51-user-experience-design), [NFR 9](design.md#32-non-functional-requirements) |
| 3 | Recommendation | Weighs quality, speed and cost, with alternatives | Quality-only winner | The best answer isn't always the right choice if it is ten times slower or costlier. | [FR 11](design.md#31-functional-requirements) |
| 4 | Failures | Per-card reason and Retry; the rest continue | Fail the whole comparison | One slow or broken model should never cost the customer the other answers. | [FR 14, 17](design.md#31-functional-requirements) |
| 5 | Reruns | Reuse unchanged answers; Run all again regenerates | Always regenerate | Saves time and money, and keeps the comparison stable when only one model changes. | [5.3](design.md#53-design-decisions) |
| 6 | Layout | Single page; side by side or stacked | Separate pages for setup and results | Customers tweak and rerun often, so everything stays in view. | [5.1](design.md#51-user-experience-design) |
| 7 | Results while editing | Stay on screen with a "from before your changes" note | Clear on every edit | Customers can compare old answers while deciding what to change. | [FR 13](design.md#31-functional-requirements) |
| 8 | Reasoning wait | "Thinking…" with a timer | Streaming the reasoning text | Shows progress during 30 s+ of reasoning, without new stream events in the PoC. | [Screens](screens.md), [Production readiness](production-readiness.md) |
| 9 | Settings | Apply on Run, only valid values | Per-model Apply buttons | Fewer clicks, and invalid values block Run instead of failing at the provider. | [Screens](screens.md) |
| 10 | Evaluation toggle | Optional, on by default | Always on | The evaluation is an extra paid call, and metrics alone are sometimes enough. | [FR 15](design.md#31-functional-requirements) |
| 11 | Default models | Two defaults (DeepSeek V4.1 Flash, Qwen3.8 Max) | All seven preselected | A fast, cheap first run that still shows a real comparison. | [Screens](screens.md) |
| 12 | Sample mode | Scripted answers, no key or cost | Live-only demo | Anyone can try the flow and run the tests without credentials or charges. | [5.6](design.md#56-code-level-decisions) |

## Tech

| # | Decision | Chosen | Gave up | Why | Details |
| --- | --- | --- | --- | --- | --- |
| 1 | Streaming | SSE + REST | WebSockets | The traffic is one request and a one-way stream, and SSE works over plain HTTP. | [5.3](design.md#53-design-decisions) |
| 2 | Requests | One request runs every model and the evaluation | One request per model | The backend knows when all models finish and hands their answers to the evaluator, so the browser never re-uploads them. | [5.3](design.md#53-design-decisions) |
| 3 | Concurrency | Virtual threads | Reactive (WebFlux) | The work is mostly waiting on models, and plain blocking code is easier to read and debug. | [5.6](design.md#56-code-level-decisions) |
| 4 | Bounded waits | 20 s to first token (120 s for reasoning models), 5 min per model | One long timeout | A stuck model fails fast without blocking the rest, while reasoning models get time to think. | [NFR 7](design.md#32-non-functional-requirements) |
| 5 | Capacity | 8 comparisons and 32 model calls per instance; excess gets 429 or BUSY | Unbounded queueing | A clear "busy" beats slow failures, and it protects the instance and the provider quota. | [API](api.md#4-errors) |
| 6 | Inference | Serverless Inference, per token | Dedicated GPU inference | Pay per token with no GPUs to run, which suits many models with uneven demand. | [5.4](design.md#54-compute-choices) |
| 7 | Compute | App Platform | Droplets, DOKS, Functions | Least to operate, with HTTPS, secrets and autoscaling built in. | [5.4](design.md#54-compute-choices) |
| 8 | Evaluator output | Structured verdict, validated, with labels mapped back to model names | Free text | A malformed or made-up verdict is rejected instead of shown. | [NFR 8](design.md#32-non-functional-requirements) |
| 9 | Retries | Customer-triggered Retry only | Automatic retries | Retrying a streamed call can bill twice, so the customer decides. | [5.6](design.md#56-code-level-decisions) |
| 10 | Provider streaming | Stream from DigitalOcean and measure first token | Wait for full answers | Answers appear immediately, and time to first token becomes measurable. | [5.3](design.md#53-design-decisions) |
| 11 | Serving | Backend serves the UI on one origin | Separate static site and CDN | One service is simpler, and App Platform's SSE setting isn't allowed with static sites. | [README](../README.md#deploy) |
| 12 | Edge caching | `no-store, no-transform` headers, verified live | `disable_edge_cache` | That setting requires a custom domain, and the headers alone streamed correctly through the edge. | [5.4](design.md#54-compute-choices) |
| 13 | Architecture | Layered, interfaces only for live and mock | Hexagonal | One provider and no database don't justify the extra layers. | [5.6](design.md#56-code-level-decisions) |
| 14 | Catalog | Static `models.json`, validated at startup | Discovered at runtime | Prices, limits and settings were verified live and need curation. | [5.3](design.md#53-design-decisions) |
| 15 | Testing | Unit and browser tests on sample mode; live tests opt-in | Live tests on every run | Fast, free and repeatable, and the paid tests run only on demand. | [5.6](design.md#56-code-level-decisions) |

## PoC

| # | Decision | Chosen | Gave up | Why | Details |
| --- | --- | --- | --- | --- | --- |
| 1 | Access | Public, no login or spend cap | Auth and spend controls | Reviewers can open it instantly, and the risk is limited to the review window. | [Scoping](design.md#4-scoping), [Production readiness](production-readiness.md) |
| 2 | Output | 16K cap, one evaluator call | Long outputs with an agentic evaluator | Keeps a seven-model run under $0.40 instead of about $24, within the 5-minute limit. | [5.3](design.md#53-design-decisions) |
| 3 | Trust | Browser sends earlier answers back | Signed or server-stored results | With no login or storage, a browser can only alter its own comparison. | [5.3](design.md#53-design-decisions) |
| 4 | Scope of a run | One prompt, single turn, text only | Batches, multi-turn chat, images | Proves the core comparison first; the rest is on the roadmap. | [Scoping](design.md#4-scoping), [Roadmap](roadmap.md) |
| 5 | State | No persistence | Saved history | No customer data stored, and nothing to secure or migrate. | [Scoping](design.md#4-scoping) |
| 6 | Scale | One instance | Two or more with autoscaling | Enough for review traffic at the lowest cost. | [5.4](design.md#54-compute-choices) |
| 7 | Deploys | Manual | Deploy on push or CI-gated | The demo can't be redeployed while a reviewer is using it. | [README](../README.md#deploy) |
