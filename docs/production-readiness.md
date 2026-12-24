# Model Eval Playground: Production Readiness

What should change before the PoC serves real customers.

| S No | Area | Improvement | Why |
| :---: | :---- | :---- | :---- |
| 1 | Authentication | Sign-in with DigitalOcean accounts in the console, and API tokens for programmatic use. Every request is tied to a customer and team. | The PoC has no authentication, so anyone with the URL spends the configured account. |
| 2 | Spend controls | Per-customer rate limits and spending caps, with a warning before a comparison that would exceed them. | One customer, or a script, could run up large inference charges. |
| 3 | Inference quotas and tier | Move the account to a higher tier or enterprise quotas, use Dedicated Inference for high-volume models, and check per-model rate limits before admitting work. | At 120 comparisons per second the app needs about 28,800 requests per minute. The highest self-serve tier allows 1,200. |
| 4 | Scaling and availability | At least two instances, autoscaling on request rate or P95 latency, and a load test of long streams through App Platform. | One instance is a single point of failure, and App Platform publishes no request timeout. |
| 5 | Operational observability | Metrics, traces and alerts per model: error rate, time to first token, timeouts and cost. | Today there are structured logs only. |
| 6 | Better code | A CI pipeline running formatting, tests and dependency scanning on every change. An OpenAPI spec that generates the frontend's API types. Contract tests against recorded provider streams, and load tests. Split the larger frontend components and state. | The PoC was built in a time box, and checks run locally today. Shared, enforced checks keep quality up as more people contribute. |
| 7 | Trusted results | Keep results on the server, or sign them, so earlier answers sent back on a rerun can't be altered. | The PoC trusts the browser to send back its own answers and metrics. |
| 8 | Recover from failures | Save each comparison's progress, so a dropped connection or a restarted instance can reconnect or resume instead of starting over and paying again. | Today results live only in the open browser tab and one stream. |
| 9 | Stop and cancel | Stop provider calls when the customer presses Stop or closes the page. | Calls already sent keep running and may still be billed. |
| 10 | Reasoning view | Stream the model's reasoning into a collapsible section of each card, alongside the "Thinking…" indicator the PoC shows today. | Reasoning can take 30 s or more before the first answer token. Seeing it shows progress and helps customers judge the answer. |
| 11 | Metering | Meter Playground usage beyond the model calls themselves: comparisons run, evaluation calls, reruns and reused answers, and stream time per customer. | Needed for billing or fair-use limits, and to show what the Playground adds on top of plain inference. |
| 12 | Customer observability | A customer-facing view of their comparisons: spend per model and evaluation, latency and failure rates over time, and which models they chose. | Customers need to see what comparing costs them and whether their choice holds up. |
| 13 | Evaluator quality | Compare verdicts with customers' own choices, track disagreement, and offer a second judge as a cross-check. | A single AI judge can favor certain styles or its own model family. |
| 14 | Agent-based evaluation | An evaluator agent that reads long answers in parts, keeps evidence for each finding and checks consistency across sections. | One evaluator call can't fairly judge answers that approach the context limit. |
| 15 | Multi-turn chat | Let customers continue the conversation with each model after the first answer, and evaluate whole conversations, not single replies. | Real use is often a conversation. The PoC compares one prompt and one reply, and each model's history diverges after the first turn. |
