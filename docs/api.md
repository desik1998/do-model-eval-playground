# Playground API

The Playground backend has two endpoints under `/api/v1`. Requests and responses are JSON, except the comparison stream, which uses Server-Sent Events (SSE). The DigitalOcean key stays on the server, and the API has no authentication in the PoC.

| Method | Path | Purpose |
| :---- | :---- | :---- |
| GET | `/api/v1/playground` | List supported models and setting limits |
| POST | `/api/v1/comparisons` | Run one comparison and stream the results |

## 1. List models

`GET /api/v1/playground`

```json
{
  "parameterConstraints": {
    "minOutputTokens": 1,
    "defaultMaxOutputTokens": 4096,
    "temperature": { "min": 0, "max": 1, "exclusiveMin": false },
    "topP": { "min": 0, "max": 1, "exclusiveMin": true },
    "topK": { "min": 1, "max": 100, "exclusiveMin": false },
    "reasoningEfforts": ["low", "medium", "high", "max"]
  },
  "models": [
    {
      "id": "qwen3.8-max",
      "name": "Qwen3.8 Max",
      "provider": "Alibaba",
      "inputUsdPerMillionTokens": 2,
      "outputUsdPerMillionTokens": 6,
      "contextWindow": 1000000,
      "maxOutputTokens": 16384,
      "supportedParameters": ["temperature", "topP", "topK", "reasoningEffort"],
      "exclusiveSampling": false,
      "reasoning": false,
      "reasoningEfforts": ["low", "medium", "high"],
      "reference": "Text · General purpose"
    }
  ]
}
```

- `parameterConstraints` holds the ranges shared by all models. `exclusiveMin: true` means the minimum itself is not allowed, so Top P must be above 0.
- `maxOutputTokens` is the most a model may be asked for: 16,384, or less if DigitalOcean publishes a lower limit.
- `supportedParameters` and `reasoningEfforts` list what each model accepts. If `exclusiveSampling` is true, send temperature or Top P, not both.
- `reasoning` is true when the model reasons by default before answering. A request with `reasoningEffort` also reasons. The UI shows "Thinking…" for these until the first token, and the backend allows a longer first-token wait.

## 2. Run a comparison

`POST /api/v1/comparisons`

```json
{
  "prompt": "Explain eventual consistency using a shopping cart in under 60 words.",
  "models": [
    { "modelId": "deepseek-v4.1-flash-1214", "parameters": { "maxOutputTokens": 4096 } },
    { "modelId": "qwen3.8-max", "parameters": { "reasoningEffort": "high" } }
  ],
  "evaluation": { "enabled": true }
}
```

| Field | Required | Notes |
| :---- | :---- | :---- |
| `prompt` | Yes | Any non-blank text. It is never truncated. A prompt too long for a model fails for that model only. |
| `models[].modelId` | Yes | An `id` from the model list. Each model can appear once. |
| `models[].parameters` | No | `maxOutputTokens` (default 4,096), `temperature`, `topP`, `topK`, `reasoningEffort`. Only settings the model supports. |
| `models[].previousResult` | No | An earlier answer to reuse instead of calling the model again. See [Reusing earlier answers](#5-reusing-earlier-answers). |
| `evaluation.enabled` | Yes | `true` runs the AI evaluation when at least two answers succeed. |

The response is an SSE stream. Read it with `fetch`, since the browser's built-in `EventSource` only supports GET.

## 3. Stream events

Each event has a name and JSON data. They arrive in this order:

| Event | Data |
| :---- | :---- |
| `comparison.started` | `comparisonId`, and `scripted` (true in sample mode) |
| `model.started` | `modelId` |
| `model.delta` | `modelId`, and `content`: the next piece of text |
| `model.completed` | `modelId`, `response`, and `metrics`: `ttftMs`, `responseTimeMs`, `outputTokens`, `estimatedCostUsd` |
| `model.reused` | Same as `model.completed`, for an answer that was reused |
| `model.failed` | `modelId`, `code` and a readable `message` |
| `metrics.completed` | Winning model IDs for `ttftMs`, `responseTimeMs` and `estimatedCostUsd`. More than one ID means a tie. An empty list means no winner: fewer than two answers completed, or one of them is missing that value. |
| `evaluation.started` | `modelId` of the evaluator |
| `evaluation.completed` | `verdict` and the evaluation's own `usage`. The verdict holds `similarities`, `differences`, `contradictions`, `assessments` (strength and limitation per model), `qualityWinner`, `qualityReason`, `recommended`, `reason` and `alternatives`. |
| `evaluation.failed` | `code` and `message` |
| `comparison.completed` | `successfulModels`, `failedModels`, `status` (`SUCCESS`, `PARTIAL_SUCCESS` or `FAILED`) and `evaluationStatus` (`COMPLETED`, `FAILED`, `SKIPPED` or `DISABLED`) |

- Model events for different models interleave, because the models run in parallel.
- Evaluation starts only after every model has finished or failed, and is skipped with fewer than two successful answers.
- A single-model run sends no `metrics.completed` and no evaluation.
- While the stream is quiet, the server sends a `: keep-alive` comment every 15 seconds. SSE parsers ignore comments.
- An unknown output token count is `null`, and so is the cost.

## 4. Errors

**Before the stream opens**, errors are JSON with a stable `code` and a readable `message`:

```json
{ "code": "INVALID_COMPARISON", "message": "Enter a prompt." }
```

| Status | Code | When |
| :---- | :---- | :---- |
| 400 | `INVALID_JSON` | The body isn't valid JSON or has wrong field types |
| 422 | `INVALID_COMPARISON` | Missing fields, an unknown or duplicate model, or an unsupported or out-of-range setting |
| 429 | `BUSY` | The instance is already running its maximum number of comparisons (8 by default) |
| 503 | `BUSY` | The server can't start the work right now |

**After the stream opens**, failures arrive as `model.failed` or `evaluation.failed` events, so the rest of the comparison continues. Common codes are `MODEL_TIMEOUT` (no first text in time, or no full answer in time), `TRUNCATED` (output limit reached), `INCOMPLETE` (the answer ended early), `CONTEXT` (prompt too long for the model), `RATE_LIMIT`, `BUSY` and `INVALID_VERDICT`. Nothing is retried automatically.

## 5. Reusing earlier answers

To keep an answer instead of regenerating it, send its `model.completed` data back as `previousResult` for that model, with the same prompt and settings.

```json
{ "modelId": "qwen3.8-max", "parameters": { "reasoningEffort": "high" },
  "previousResult": { "modelId": "qwen3.8-max", "response": "...", "metrics": { "ttftMs": 1500, "responseTimeMs": 2120, "outputTokens": 59, "estimatedCostUsd": 0.000426 } } }
```

- That model is not called. The server sends `model.reused` and costs nothing for it.
- Send `previousResult` for every model to re-run only the evaluation.
- The server checks that the result's shape and `modelId` match, but trusts its text and metrics. In production, results should be signed or kept on the server.

## Sample mode

With `INFERENCE_MODE=mock`, the server returns scripted answers and verdicts without calling DigitalOcean. It accepts only the built-in sample prompts, and `comparison.started` has `scripted: true`.
