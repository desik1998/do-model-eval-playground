package com.playground.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.model.Answer;
import com.playground.model.Metrics;
import com.playground.model.Model;
import com.playground.model.Params;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
@ConditionalOnProperty(name = "inference.mode", havingValue = "live")
public class DigitalOceanInferenceClient implements InferenceClient {
  private final ObjectMapper json;
  private final RestClient client;

  public DigitalOceanInferenceClient(ObjectMapper json, RestClient client) {
    this.json = json;
    this.client = client;
  }

  ObjectNode request(Model model, Params parameters, String system, String prompt) {
    var body = json.createObjectNode().put("model", model.id()).put("stream", true);
    body.putObject("stream_options").put("include_usage", true);
    var messages = body.putArray("messages");
    if (system != null) {
      messages.addObject().put("role", "system").put("content", system);
    }
    messages.addObject().put("role", "user").put("content", prompt);
    addParameters(body, model, parameters);
    return body;
  }

  private void addParameters(ObjectNode body, Model model, Params parameters) {
    String tokenLimitField =
        model.provider().equals("OpenAI") ? "max_completion_tokens" : "max_tokens";
    body.put(tokenLimitField, parameters.limit());
    if (parameters.temperature() != null) {
      body.put("temperature", parameters.temperature());
    }
    if (parameters.topP() != null) {
      body.put("top_p", parameters.topP());
    }
    if (parameters.topK() != null) {
      body.put("top_k", parameters.topK());
    }
    if (parameters.reasoningEffort() == null) {
      return;
    }
    body.put("reasoning_effort", parameters.reasoningEffort());
  }

  @Override
  public Answer generate(Request input, Consumer<String> delta) {
    var model = input.model();
    var payload = request(model, input.settings(), input.system(), input.prompt());
    long start = System.nanoTime();
    try {
      return client
          .post()
          .uri("/chat/completions")
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.TEXT_EVENT_STREAM)
          .body(payload)
          .exchange(
              (request, response) -> {
                validateResponse(response);
                return read(response.getBody(), model, delta, start);
              });
    } catch (RestClientException e) {
      throw new InferenceException(
          InferenceError.CONNECTION, "Could not complete inference. Retry this model.", e);
    }
  }

  private void validateResponse(ClientHttpResponse response) throws IOException {
    int status = response.getStatusCode().value();
    switch (status) {
      case 200 -> {}
      case 429 ->
          throw new InferenceException(
              InferenceError.RATE_LIMIT, "Model rate limit reached. Retry later.");
      case 401, 403 ->
          throw new InferenceException(
              InferenceError.ACCESS, "Check model access and account tier.");
      case 400, 422 -> throw invalidRequest(response.getBody());
      default ->
          throw new InferenceException(
              InferenceError.PROVIDER,
              "Provider returned HTTP " + status + ". Check the model settings.");
    }
  }

  // Only surface known error categories. Provider messages may contain prompt content.
  InferenceException invalidRequest(InputStream body) {
    try {
      var error = json.readTree(body.readNBytes(8192)).path("error");
      if (isContextError(error)) {
        return contextError();
      }
    } catch (IOException ignored) {
      // A non-JSON or truncated error body gets the same safe fallback.
    }
    return new InferenceException(
        InferenceError.PROVIDER,
        "The provider rejected the request. Check the model settings and prompt length.");
  }

  private static boolean isContextError(JsonNode error) {
    return "context_length_exceeded".equals(error.path("code").asText())
        || "context_length_exceeded".equals(error.path("type").asText());
  }

  private static InferenceException contextError() {
    return new InferenceException(
        InferenceError.CONTEXT,
        "Model context exceeded. Shorten the input, reduce output tokens or choose a larger context window.");
  }

  Answer read(InputStream input, Model model, Consumer<String> delta, long start)
      throws IOException {
    var result = new StreamResult(start);
    try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (!line.startsWith("data:")) {
          continue;
        }
        String payload = line.substring(5).strip();
        if (payload.equals("[DONE]")) {
          result.completed = true;
          break;
        }
        if (!payload.isEmpty()) {
          result.accept(json.readTree(payload), delta);
        }
      }
    }
    return result.toAnswer(model);
  }

  private static final class StreamResult {
    private final long start;
    private final StringBuilder text = new StringBuilder();
    private long firstTokenMs = -1;
    private Integer inputTokens;
    private Integer outputTokens;
    private boolean completed;

    private StreamResult(long start) {
      this.start = start;
    }

    private void accept(JsonNode item, Consumer<String> delta) {
      if (item.hasNonNull("error")) {
        if (isContextError(item.path("error"))) {
          throw contextError();
        }
        throw new InferenceException(InferenceError.PROVIDER, "Model stopped before completing.");
      }

      readUsage(item.path("usage"));
      var choice = item.path("choices").path(0);
      appendContent(choice.path("delta").path("content").asText(""), delta);
      handleFinishReason(choice.path("finish_reason").asText(""));
    }

    private void readUsage(JsonNode usage) {
      if (usage.has("prompt_tokens")) {
        inputTokens = tokenCount(usage.path("prompt_tokens"));
      }
      if (usage.has("completion_tokens")) {
        outputTokens = tokenCount(usage.path("completion_tokens"));
      }
    }

    private void appendContent(String content, Consumer<String> delta) {
      if (content.isEmpty()) {
        return;
      }
      if (firstTokenMs < 0 && !content.isBlank()) {
        firstTokenMs = elapsed(start);
      }
      text.append(content);
      delta.accept(content);
    }

    private void handleFinishReason(String reason) {
      switch (reason) {
        case "length" ->
            throw new InferenceException(
                InferenceError.TRUNCATED,
                "Output limit reached. Reasoning counts toward it. Increase max output tokens or lower reasoning effort.");
        case "content_filter" ->
            throw new InferenceException(InferenceError.FILTERED, "Response unavailable.");
        case "stop" -> completed = true;
        default -> {}
      }
    }

    private Answer toAnswer(Model model) {
      if (!completed || firstTokenMs < 0) {
        throw new InferenceException(
            InferenceError.INCOMPLETE, "Incomplete response. Retry or adjust the output limit.");
      }
      var metrics =
          new Metrics(
              firstTokenMs,
              elapsed(start),
              inputTokens,
              outputTokens,
              model.price(inputTokens, outputTokens));
      return new Answer(text.toString(), metrics);
    }
  }

  private static Integer tokenCount(JsonNode count) {
    if (!count.isIntegralNumber() || !count.canConvertToInt() || count.intValue() < 0) {
      return null;
    }
    return count.intValue();
  }

  private static long elapsed(long start) {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
  }
}
