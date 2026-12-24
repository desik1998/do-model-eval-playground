package com.playground.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.playground.exception.InferenceException;
import com.playground.model.Model;
import com.playground.service.ModelRegistry;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DigitalOceanInferenceClientTest {
  private final ObjectMapper mapper = new ObjectMapper();
  private final Model firstModel, secondModel;

  DigitalOceanInferenceClientTest() throws Exception {
    var registry = new ModelRegistry(mapper);
    firstModel = registry.get("openai-gpt-oss-120b");
    secondModel = registry.get("deepseek-v4.1-flash-1214");
  }

  @Test
  void parserIgnoresHiddenTokensAndCollectsFinalUsage() throws Exception {
    var client =
        new DigitalOceanInferenceClient(
            mapper, org.springframework.web.client.RestClient.builder().build());
    var stream =
        """
        data: {"choices":[{"delta":{"reasoning_content":"private"}}]}

        data: {"choices":[{"delta":{"content":"Answer"}}]}

        data: {"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":200}}

        data: [DONE]
        """;
    var chunks = new ArrayList<String>();
    var result =
        client.read(
            new ByteArrayInputStream(stream.getBytes(StandardCharsets.UTF_8)),
            firstModel,
            chunks::add,
            System.nanoTime());
    assertEquals(List.of("Answer"), chunks);
    assertEquals(200, result.metrics().outputTokens());
  }

  @Test
  void rejectsBrokenStream() {
    var client =
        new DigitalOceanInferenceClient(
            mapper, org.springframework.web.client.RestClient.builder().build());
    assertThrows(
        InferenceException.class,
        () -> client.read(InputStream.nullInputStream(), secondModel, s -> {}, 0));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"-20", "2147483648", "1.5", "null"})
  void invalidUsageKeepsAnswerAndExcludesCost(String count) throws Exception {
    var client =
        new DigitalOceanInferenceClient(
            mapper, org.springframework.web.client.RestClient.builder().build());
    var data =
        """
 data: {"choices":[{"delta":{"content":"answer"}}],"usage":{"prompt_tokens":%s,"completion_tokens":%s}}
 data: [DONE]
 """
            .formatted(count, count);
    var answer =
        client.read(
            new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)),
            firstModel,
            part -> {},
            System.nanoTime());
    assertEquals("answer", answer.text());
    assertNull(answer.metrics().inputTokens());
    assertNull(answer.metrics().outputTokens());
    assertNull(answer.metrics().estimatedCostUsd());
  }

  @Test
  void contextRejectionNeverEchoesProviderContent() {
    var client =
        new DigitalOceanInferenceClient(
            mapper, org.springframework.web.client.RestClient.builder().build());
    String data =
        """
 {"error":{"code":"context_length_exceeded","message":"private content"}}
 """;
    var failure =
        client.invalidRequest(new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8)));
    assertEquals("CONTEXT", failure.code());
    org.junit.jupiter.api.Assertions.assertFalse(failure.getMessage().contains("private content"));
    assertEquals("PROVIDER", client.invalidRequest(InputStream.nullInputStream()).code());
  }
}
