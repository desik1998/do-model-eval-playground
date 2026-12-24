# Model Eval Playground

## 1. Motivation

**As stated in the assessment:** *Many customers have Model FOMO where they are worried if they picked the right model for a given prompt.*

**Interpretation of Model FOMO:** The right model depends on what a customer values. A support bot needs answers that are cheap and fast. A legal or medical assistant needs the best answer, whatever it costs. A live chat needs the first words to arrive instantly.

The differences between models are large. For example, DigitalOcean's models differ up to 17× in list price, and the real cost of a response also depends on how many tokens each model uses.

Finding the right model for a given priority is hard. Leaderboards don't test the customer's own prompts, comparing by hand is slow, and judging quality is guesswork. Frequent model releases add to the uncertainty. As a result, customers overpay, spend time experimenting, or settle for a model that doesn't fit.

**Note:** These are hypotheses derived from the problem statement. In a real-world product development cycle, we would validate them through customer interviews, model usage patterns and feedback from existing customers to understand the primary drivers of Model FOMO.

## 2. Problem Statement

Customers using DigitalOcean's AI platform are uncertain whether they have chosen the right model for a given prompt and their priorities, and whether an alternative model could better satisfy their needs.

### 2.1 Proposed Product Solution

Build an interactive model comparison experience using DigitalOcean's AI platform that allows customers to submit a common prompt to multiple models, configure model-specific parameters and evaluate their responses in a unified view. 

The experience should help customers understand differences in response quality, cost and performance, highlight meaningful similarities and differences between responses, and provide recommendations based on their prompt.

### 2.2 Product Objective

Help customers confidently choose the right model for a prompt, with minimal effort. They compare responses side by side, see the tradeoffs between quality, speed and cost, and find a better alternative when one exists.

**Vision:** Customers should never have to wonder whether they picked the right model or agent. The PoC starts with one prompt and one run. It then grows into repeated runs, batches of the customer's own prompts and agent comparisons (see the [roadmap](roadmap.md)).

## 3. Requirements

### 3.1 Functional Requirements

| S No | Requirement |
| ----- | ----- |
| FR 1 | Customers should be able to enter a text prompt and select multiple models available through DigitalOcean's AI platform |
| FR 2 | Customers should be able to view model capabilities, supported parameters, context window and pricing before selecting a model |
| FR 3 | Customers should be able to configure model-specific parameters such as temperature, maximum output tokens and reasoning effort, where supported |
| FR 4 | Customers should be able to submit the same prompt to all selected models at once |
| FR 5 | Customers should be able to switch between side-by-side and stacked views while responses stream, without restarting any request |
| FR 6 | Customers should be able to compare total response time, time to first token (TTFT), token usage and estimated inference cost across models |
| FR 7 | Customers should be able to see where responses agree, differ or contradict one another and why the AI evaluator judged one response strongest or found no clear winner |
| FR 8 | The platform should support rendering Markdown, tables and syntax-highlighted code blocks |
| FR 9 | Customers should be able to retry individual model requests, modify configurations and rerun comparisons |
| FR 10 | Customers should be notified of invalid configurations and unsupported parameters before submission. Prompts are never truncated. A prompt that exceeds a model's context window fails for that model with a clear error |
| FR 11 | Customers should receive an AI-assisted recommendation for this prompt based on response quality, cost and speed, with a rationale and alternatives only when they offer a clear advantage |
| FR 12 | When rerunning, unchanged responses should be reused, so only models whose prompt or settings changed are called again. Customers can re-evaluate existing responses without regenerating them |
| FR 13 | Results should stay on screen while customers edit the prompt or settings, and update only when they press Run |
| FR 14 | Customers should see why an individual model failed, such as a timeout, the output limit being reached or a provider error, while the other responses remain usable |
| FR 15 | Customers should be able to turn off the AI evaluation and still compare time, tokens and cost |
| FR 16 | Customers should be able to copy individual responses |
| FR 17 | When some models fail, the comparison overview should show partial results (for example "2 of 3 complete") and compare and evaluate only the completed responses. With fewer than two completed responses, the evaluation is skipped with an explanation. If the evaluation fails, customers can retry only the evaluation without regenerating responses |

### 3.2 Non Functional Requirements

1. Performance: Model requests should execute concurrently, with responses displayed independently as they become available  
2. Scalability:  
   1. System should support xx comparison requests and xxx (< 300) model calls per second   
   2. System should be designed in a way that it auto scales based on system load   
3. Resiliency: Failure or timeout of an individual model should not affect other model responses or the overall comparison experience  
4. Availability:   
   1. The platform should target 99.9% monthly availability, excluding the availability of individual downstream models  
   2. The platform should remain usable when a subset of models is unavailable  
5. Security: API credentials should be securely managed and never exposed to customers  
6. Extensibility: New models and model-specific capabilities should be onboarded with minimal changes to the existing system  
7. Bounded waits: A model that shows no text within 20 seconds (120 seconds for reasoning models) or doesn't finish within 5 minutes fails without blocking the others  
8. Evaluation integrity: The evaluator sees anonymized responses, and its output is validated before display. A failed evaluation never hides responses  
9. No false winners: Metric winners come only from completed responses with known values. A missing time, token count or cost shows as "—", and no winner is declared for that metric. Failed or truncated responses are never sent to the evaluator

## 4. Scoping

1. Support 7 DigitalOcean models for the PoC. Customers can compare any number of them in one run  
2. Modality is restricted to text for now  
3. Authentication, rate limits and spending caps are out of scope for the PoC. The demo is public for the review window  
4. No persistence. Comparisons live in the browser and are lost on refresh  
5. One fixed evaluator, Kimi K3.1 Pro  
6. Stopping generation, including when the page is closed, is out of scope  
7. One prompt per comparison. Batch evaluation is part of the roadmap

### 4.1 Assumptions

1. The DigitalOcean account's tier gives access to all seven models, and its rate limits cover demo traffic  
2. Prices and limits in the catalog match DigitalOcean's published values at the time of writing. Costs shown are estimates at standard rates  
3. Reasoning tokens count toward the output limit. DigitalOcean doesn't document this, but live runs confirmed it  
4. Demo prompts are synthetic or non-sensitive, since prompts are sent to third-party models

## 5. System Design

### 5.1 User Experience Design

Customers enter one prompt, select models and adjust their settings on a single page. Responses stream into individual cards. The comparison overview appears below the responses so customers can form their own opinion before reading the AI assessment.

| Choice | Explanation of options | Chosen | Why |
| :---- | :---- | :---- | :---- |
| Single page vs multiple pages | **Single page:** prompt, models, responses and comparison on one screen.<br>**Multiple pages:** separate screens for setup, results and comparison. | Single page | Comparing is iterative: tweak, rerun, compare. One page keeps that loop short and the verdict next to the answers. |
| Side by side vs stacked | **Side by side:** one column per model, easy to scan short answers.<br>**Stacked:** full-width cards, better for long answers, code and tables. | Both, side by side by default | Answer length isn't known before the run, so customers can switch at any time without restarting the responses. |

**Partial failures:** Each failed card shows the reason and a Retry button, so one failure never blocks the rest.

See [Screens](screens.md) for a walkthrough of every screen.

### 5.2 End-to-End Flow

```mermaid
sequenceDiagram
    participant F as Playground Frontend
    participant B as Playground Backend
    participant D as DigitalOcean Serverless Inference

    F->>B: Load models (GET /api/v1/playground)
    B-->>F: Supported models and settings
    F->>B: Run (POST /api/v1/comparisons)
    B-->>F: SSE stream opens
    par Each new or changed model
        B->>D: Prompt
        D-->>B: Streamed answer
        B-->>F: Answer updates, then completed or failed
    end
    Note over B: Unchanged answers are reused. Wait for every model to finish or fail.
    B-->>F: Metrics, fastest and cheapest
    B->>D: Unbiased eval with Kimi K3.1 Pro (answers without model names)
    D-->>B: Verdict
    B-->>F: Verdict, then the stream closes
```

1. **Load models**
   - When the page opens, the browser asks the backend for the models the Playground service supports.
   - Each model comes with its price, context window, output limit and supported settings.
   - The customer sees these in the model picker, and settings stay within each model's limits.
2. **Run**
   - The customer enters a prompt, picks models, adjusts settings and presses Run.
   - The browser sends everything in one request and keeps the connection open.
   - Results come back over this connection as a **Server-Sent Events (SSE)** stream, a series of small updates pushed as they happen.
3. **Validate**
   - The backend checks the request before calling any model.
   - An unknown model, an unsupported setting or a busy server gets an error straight away, at no cost.
4. **Generate answers in parallel**
   - The backend sends the prompt to every selected model on DigitalOcean Serverless Inference at the same time.
   - Each answer streams into its own card as it's written, then the card shows the time, tokens and cost.
   - A model that is too slow to start, takes too long or errors shows the reason on its card. The other models carry on.
5. **Compare metrics**
   - Once every model is done, the fastest first token, fastest total time and lowest cost are highlighted.
   - These come from measured numbers, not from AI.
6. **Evaluate**
   - The evaluation waits until every model has either finished or failed, so it always sees the complete set of answers.
   - Partial failures:
     - Only completed answers are evaluated. Failed or cut-off answers are left out.
     - If fewer than two answers completed, the evaluation is skipped and the page explains why.
     - If the evaluation itself fails, the answers and metrics remain, and Retry evaluation calls only the evaluator.
   - When at least two answers completed, they go to the evaluator, Kimi K3.1 Pro, with model names hidden so the judgment stays unbiased.
   - Its verdict lists similarities, differences, contradictions, a quality winner and a recommendation, and it appears below the answers with model names restored.
   - While the stream is quiet, a small keep-alive message every 15 seconds keeps the connection open.
7. **Rerun with earlier results**
   - The browser remembers each completed answer together with the prompt and settings that produced it.
   - Editing the prompt or settings keeps the current results on screen, with a note that they're out of date, until Run is pressed.
   - On Run, each model's current prompt and settings are compared with the ones that produced its answer:
     - **Unchanged:** the earlier answer is sent back with the request and reused without calling the model. The card shows "Existing".
     - **Changed or failed:** the model is called again.
   - **Retry** on one card regenerates only that model. **Re-evaluate** reuses every answer and calls only the evaluator. **Run all again** regenerates everything.
   - If evaluation is on, it runs again over the full set of answers, both reused and new.
8. **Finish**
   - A final update closes the stream.
   - Results live only in the browser, so refreshing the page clears them.

### 5.3 Design Decisions

| Choice | Explanation of options | Chosen | Why |
| :---- | :---- | :---- | :---- |
| SSE + REST vs WebSockets | **1. SSE + REST:** a normal HTTP request whose response stays open while the server pushes updates.<br>**2. WebSockets:** a two-way connection with its own protocol. | SSE + REST | Traffic is one request followed by a one-way stream. SSE runs over plain HTTP, works through proxies and needs no extra protocol. |
| One request vs multiple | **1. One request:** a single call runs every model and the evaluation.<br>**2. Multiple requests:** one call per model, plus a separate evaluation call. | One request | The backend runs the models in parallel, knows when all are done and passes the answers to the evaluator, so the browser never re-uploads them. |
| Streaming vs full answers from the provider | **1. Streaming:** text arrives as it's written.<br>**2. Full answers:** wait for the whole response. | Streaming | Customers see answers immediately, and time to first token can be measured. |
| Output length and evaluation scope | **1. 16K output cap:** one evaluator call reads all answers.<br>**2. Large outputs:** an agentic evaluator reads long answers in parts. | 16K output cap | Published limits reach 1M tokens. The cap keeps a seven-model run under $0.40 instead of about $24 and fits the five-minute deadline. An agentic evaluator for long answers is listed in [Production readiness](production-readiness.md). |
| Evaluator model | **1. Non-reasoning model:** faster and cheaper.<br>**2. Reasoning model:** thinks before answering. | Reasoning model (Kimi K3.1 Pro, high effort) | Comparing several answers and spotting contradictions needs reasoning. In a live test, high effort found the same issues as max in about half the time and cost (22 s, $0.05). |
| Blind vs named judging | **1. Blind:** the evaluator sees answers labelled A, B, C.<br>**2. Named:** the evaluator sees model names. | Blind, with names restored afterwards | Hiding names reduces brand bias. Customers still see which model each finding is about. |
| Rerun behavior | **1. Reuse:** unchanged answers are kept.<br>**2. Regenerate:** every model is called again. | Reuse, with Run all again to regenerate | Saves time and cost and keeps the comparison stable when only one model changes. |
| Model catalog | **1. Static:** `models.json`, validated at startup.<br>**2. Discovered:** loaded from DigitalOcean at runtime. | Static | Prices, limits and supported settings were verified live and need curation. Automatic onboarding is on the roadmap. |
| Earlier answers on rerun | **1. Trust the browser:** it sends back its own earlier answers.<br>**2. Signed token:** the server signs each result and rejects altered ones (in case the user changes them). | Trust the browser for the PoC | There is no login or server-side storage yet. A browser can only alter its own comparison. Production should sign results or keep them on the server. |

### 5.4 Compute Choices

| S No | Choice and Explanation | Pros | Cons |
| :---: | :---- | :---- | :---- |
| 1 | **App Platform:** managed platform that builds from GitHub, with HTTPS, health checks, secrets and autoscaling built in. | Least to operate. Deploys from GitHub. The frontend and backend share one URL. Autoscales on requests per second or P95 latency. | Limited custom scaling metrics. Turning off the edge cache for SSE requires a custom domain. No published request timeout. |
| 2 | **Droplets:** virtual machines you manage yourself. | Full control and the cheapest instances. | OS patching, HTTPS, deploys and scaling are all manual. |
| 3 | **DOKS:** managed Kubernetes. | Custom scaling (for example, on open streams), workload isolation and rollout control. | Cluster operations are too heavy for a PoC. |
| 4 | **Functions:** serverless functions. | No servers, and you pay per use. | Response size is limited (1 MB) and runs are capped at 15 minutes, with cold starts. Better suited to background jobs than to the interactive stream. |

**Chosen:** App Platform for the Playground, with DigitalOcean Serverless Inference for the models. Serverless Inference is priced per token and needs no GPUs, which suits calling many models with uneven demand.

**Initial production**
- Run at least two backend instances for availability, autoscaling on request rate or P95 latency. The backend is I/O-bound, so CPU is a poor signal.
- Move to DOKS only when measurements show the need, for example to scale on open streams, or if DigitalOcean already runs an internal Kubernetes platform.

### 5.5 API Design

The Playground has two endpoints under `/api/v1`. Versioning the path lets the contract change later without breaking existing clients.

| Method | Path | Purpose | Response |
| :---- | :---- | :---- | :---- |
| GET | `/api/v1/playground` | List supported models and setting limits | JSON |
| POST | `/api/v1/comparisons` | Run one comparison, optionally with evaluation | SSE stream |

**Request** (one call per comparison):

```json
{
  "prompt": "Explain eventual consistency using a shopping cart.",
  "models": [
    { "modelId": "deepseek-v4.1-flash-1214", "parameters": { "maxOutputTokens": 4096 } },
    { "modelId": "qwen3.8-max", "parameters": { "reasoningEffort": "high" }, "previousResult": { "...": "earlier answer" } }
  ],
  "evaluation": { "enabled": true }
}
```

- `parameters` is optional and only accepts settings the model supports.
- `previousResult` sends back an earlier answer, so that model is reused instead of called again.

**Events on the stream**

| Event | Sent when |
| :---- | :---- |
| `comparison.started` | The request is valid and the stream opens |
| `model.started` / `model.delta` | A model starts, then each piece of its text |
| `model.completed` / `model.reused` / `model.failed` | A model ends with its answer and metrics, is reused, or fails with a reason |
| `metrics.completed` | Every model is done. Names the fastest and cheapest |
| `evaluation.started` / `evaluation.completed` / `evaluation.failed` | The evaluator runs, returns its verdict, or fails |
| `comparison.completed` | Final summary, then the stream closes |

**Errors**

- **Before the stream opens:** JSON with a stable code. 400 for bad JSON, 422 for an invalid comparison, 429 when the server is busy, 503 if it can't start the work.
- **After the stream opens:** failures are events, so one failed model or evaluation never ends the whole comparison.

See the [API contract](api.md) for every field.

### 5.6 Code-Level Decisions

| Choice | Explanation of options | Chosen | Why |
| :---- | :---- | :---- | :---- |
| System architecture | **1. Layered:** controller (HTTP and stream) → service (coordinates the work) → client (talks to DigitalOcean).<br>**2. Hexagonal:** Domain focused and every dependency has interfaces with ports and adapters. | Layered | One provider and no database don't need full hexagonal. Interfaces exist only where a second implementation is real: a live and a mock client, and a live and a mock evaluator. Moving to hexagonal later is cheap. |
| Concurrency | **1. Virtual threads:** each model call is plain blocking code on its own lightweight thread (Java 21).<br>**2. Reactive (WebFlux):** non-blocking streams and callbacks. | Virtual threads | Easier to read and debug, and thousands of waiting calls stay cheap. The work is mostly waiting on models, which is exactly what virtual threads are for. |
| Frontend | **1. React + TypeScript + Vite:** a single-page app.<br>**2. Server-rendered pages.** | React + TypeScript + Vite | Live streaming updates on one page need client-side state. TypeScript catches API mismatches. The stream is read with `fetch`, because `EventSource` can't POST. |
| Testing | **1. Unit + browser tests:** JUnit and Mockito, plus Playwright against sample mode.<br>**2. Add integration tests** against live models. | Unit + browser tests, with opt-in live tests | Fast, free and repeatable. Live calls cost money, so the 3 live browser tests run only on demand. |

**Other code-level choices**

- **Sample mode:** one setting (`INFERENCE_MODE`) swaps the live DigitalOcean client and evaluator for scripted ones, so demos and tests run without a key or cost/credits.
- **Fail fast at startup:** the service won't start if the model catalog or the timeouts are inconsistent.
- **Two layers of validation:** first the request shape, then the model registry checks models and settings.
- **Exact numbers:** `BigDecimal` for cost, and a monotonic clock for timing.
- **Private logs:** structured logs that never record prompts or answers.
- **Formatting:** Google Java Format, enforced by the build.
- **Steering files:** `AGENTS.md` at the root and in `backend/` give AI coding assistants the project's conventions, required checks per change and code review rules, so generated code follows the same standards.

## 6. Tradeoffs

See [Tradeoffs](tradeoffs.md) for every product, tech and PoC decision, with what was chosen, what was given up and why.

## 7. Moving from current PoC to Production

See [Production readiness](production-readiness.md) for what changes before the PoC serves real customers.

## 8. Roadmap

See [Roadmap](roadmap.md) for the vision and what we build next.
