# Java backend guidance

Use the parent [project instructions](../AGENTS.md) together with this file. The build targets
Java 21, Spring Boot 3.5, Spring MVC, and Maven. Check [pom.xml](pom.xml) for exact versions.

## Java conventions

- Name variables for their role and units, such as `previousResult`, `inputTokens`, and
  `responseTimeMs`. Use verbs for actions and predicates such as `isEnabled` for boolean queries.
  Use `var` when the initializer makes the type and purpose clear.
- Use explicit imports, including static imports. Use braces for conditionals and loops.
  Prefer early returns over deep nesting and named branches over nested ternaries.
- Give business limits meaningful names. Use records for data carriers and copy mutable
  collections at ownership boundaries. A record does not freeze its collection elements.
- Keep methods focused. Explain non-obvious decisions in comments, such as why the worker owns
  a permit. Keep abstractions proportional to the behavior they encapsulate.

## Spring and configuration

- Use constructor injection and final dependencies. Keep request state local to the request.
  Document the owner, scope, and cleanup of shared mutable state.
- Keep controllers focused on HTTP, validation, and SSE lifecycle. Services coordinate work.
  Clients own provider payloads, transport, and stream parsing. Keep provider JSON out of controllers.
- Separate API DTOs from domain objects when their responsibilities differ. Reuse simple value types
  with identical meanings. Introduce interfaces at real points of variation, such as live and mock clients.
- Bind related settings through validated `@ConfigurationProperties`. Inject configuration into
  services instead of reading the process environment there. Keep secrets out of generated
  string representations, logs, and validation messages.
- Use `Duration` for timeouts. Preserve environment variable names and units. Document defaults
  and validate dependent limits at startup. The first-token deadline must fit the model deadline.
  Allow time for parallel generation, optional evaluation, and final event delivery within the
  MVC timeout. Check deployment timeouts separately. Fail startup on invalid live configuration.
- Use Bean Validation for request shape and the registry for model capabilities, duplicate selections,
  and size limits. Keep byte limits distinct from token counts. Avoid silent truncation.
- Validate provider token counts before numeric conversion. Accept zero and reject negative,
  fractional, or out-of-range values. Keep valid answers when usage is missing or invalid.
  Report affected usage and cost as unknown and prevent a false cost winner.
- Use `BigDecimal` for pricing and a monotonic clock for elapsed time. Measure time to first
  token (TTFT) from the start of the provider call to the first nonblank visible content.

## Execution and streaming

- Use Spring's virtual-thread-backed `applicationTaskExecutor` explicitly for asynchronous work.
  Avoid implicit common-pool execution, parallel streams, and creating an executor per request.
- Keep candidate execution independent. Bound active comparisons and downstream calls separately.
  Reused results skip provider submission. See [the current design](../docs/design.md#56-code-level-decisions)
  before changing task ownership. Document the tradeoff and verify these guarantees if it changes.
- Start the total deadline at submission. A first token ends only the first-token wait.
  Wake the supervisor on every early exit, including capacity rejection and provider errors.
- Release acquired permits exactly once, when work actually exits. Request cancellation on timeout,
  restore interruption when caught, and suppress late output. Cancellation cannot guarantee billing stops.
- Isolate both submission rejection and execution failure per candidate. While the stream remains
  writable, emit one terminal outcome per candidate and one final comparison summary. Prevent
  token delivery after a terminal event, including callbacks already in progress at timeout.
  Handle transport failure separately. Never automatically retry a streamed request.
  Validate previous result shape and matching model ID before reuse.
- Only evaluate when enabled and at least two candidates succeeded. Treat responses as untrusted
  data, anonymize candidates, validate verdict IDs, and keep evaluation usage separate.

## Errors and observability

- Use specific exceptions for expected failures and stable error codes shared by producers.
  Preserve the cause of unexpected failures internally. Limit broad catches to boundaries with
  a defined recovery or translation strategy. Handle interruption explicitly.
- Before streaming, map expected failures through `GlobalExceptionHandler` to safe JSON responses.
  After commitment, follow [the SSE contract](../docs/api.md). Keep stack traces, infrastructure
  details, and raw upstream messages out of client responses.
- Use structured SLF4J fields such as `comparisonId`, `modelId`, `durationMs`, `errorCode`, and
  `evaluationStatus` when relevant. Log a failure once at the boundary that can explain it.
  Use DEBUG for task starts, INFO for summaries, WARN for expected operational failures such
  as timeouts, and ERROR for unexpected failures. Avoid per-token logs.
- Never log prompts, generated text, raw provider bodies, credentials.
  Check wrapped exceptions for sensitive content before recording diagnostics.

## Tests and review

- From `backend/`, use `mvn spotless:apply` to format Java and inspect the diff.
  `mvn spotless:check` checks without editing. `mvn clean verify` runs formatting checks and unit tests.
  For a focused run, use `mvn -Dtest=InferenceExecutorTest test`.
- Review explicit imports, braces, naming, and behavior separately. Spotless checks formatting
  and does not enforce every convention above.
- Organize tests around the class or behavior under test. Name the scenario and expected outcome.
  Separate setup, action, and assertions where useful. Parameterize repetitive boundary cases.
  Assert observable results and failure behavior rather than private implementation details.
- Prefer JUnit 5 unit tests and Mockito at external boundaries. Keep the existing unit and browser
  test strategy. Use fixtures for provider streams and run browser tests against mock mode.
- For concurrency tests, coordinate with latches or futures and bounded waits. Avoid sleeps for ordering.
  Release blockers in cleanup. Verify observable output, interruption, and availability of permits.
- Match regression cases to the change. Consider rejected supervisor and worker submissions,
  whitespace-only chunks, timeout during a blocked write, failed evaluation, invalid or missing
  usage, and reuse after editing one model. Verify event order and preserved successes.
- Review configuration changes against `src/main/resources/application.properties`, the README,
  and deployment settings. Keep secrets out of example values and exception messages.

## Reference material

- [Google Java Style](https://google.github.io/styleguide/javaguide.html) for conventions beyond formatting.
- [Spring Boot task execution](https://docs.spring.io/spring-boot/3.5/reference/features/task-execution-and-scheduling.html) for executor selection.
- [JEP 444](https://openjdk.org/jeps/444) for virtual threads and limiting access to scarce resources.
