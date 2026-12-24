package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.playground.client.InferenceClient;
import com.playground.config.EvaluationProperties;
import com.playground.exception.InferenceException;
import com.playground.model.Answer;
import com.playground.model.Result;
import java.util.HashSet;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LiveEvaluationServiceTest extends ComparisonFixture {
  @Test
  void rejectsMalformedEvaluatorVerdict() throws Exception {
    var grader =
        new LiveEvaluationService(
            mock(InferenceClient.class), mapper, registry, new EvaluationProperties(null));
    assertThrows(InferenceException.class, () -> grader.parse("{}", Map.of()));
  }

  @Test
  void namesCitedCandidatesInFindingsAndLeavesUnknownLabels() throws Exception {
    var grader =
        new LiveEvaluationService(
            mock(InferenceClient.class), mapper, registry, new EvaluationProperties(null));
    var candidates =
        Map.of(
            "A", new Result(firstModel.id(), "one", usage),
            "B", new Result(secondModel.id(), "two", usage));
    assertEquals(
        firstModel.name() + " is longer than " + secondModel.name() + "; [Z] is unknown.",
        grader.name("[A] is longer than [B]; [Z] is unknown.", candidates));
  }

  @Test
  void sendsTheConfiguredJudgeEffortOnlyWhenTheJudgeAcceptsIt() throws Exception {
    var grader =
        new LiveEvaluationService(
            mock(InferenceClient.class), mapper, registry, new EvaluationProperties("max"));
    assertEquals("max", grader.effortFor(registry.get("kimi-k3.1-pro")));
    // GPT-OSS rejects max, so the judge request omits it instead of failing.
    assertEquals(null, grader.effortFor(firstModel));
    var unset =
        new LiveEvaluationService(
            mock(InferenceClient.class), mapper, registry, new EvaluationProperties(" "));
    assertEquals(null, unset.effortFor(registry.get("kimi-k3.1-pro")));
    assertThrows(IllegalStateException.class, () -> new EvaluationProperties("extreme"));
  }

  @Test
  void verdictBudgetIsCappedByTheEvaluatorsPublishedOutputLimit() {
    assertEquals(
        LiveEvaluationService.VERDICT_TOKEN_LIMIT,
        LiveEvaluationService.verdictTokenLimit(registry.get("kimi-k3.1-pro")));
    assertEquals(65536, LiveEvaluationService.VERDICT_TOKEN_LIMIT);
    assertEquals(4096, LiveEvaluationService.verdictTokenLimit(firstModel));
  }

  @Test
  void passesEverySuccessfulResponseAndMetricsToTheEvaluator() throws Exception {
    var inference = mock(InferenceClient.class);
    var results =
        registry.catalog().models().stream()
            .map(model -> new Result(model.id(), "Answer " + model.id(), usage))
            .toList();
    when(inference.generate(any(), any()))
        .thenAnswer(
            invocation -> {
              InferenceClient.Request request = invocation.getArgument(0);
              assertTrue(request.system().contains("Judge the candidate responses"));
              // GPT-OSS judges here, so its published 4,096-token maximum wins.
              assertEquals(4096, request.settings().limit());
              var payload = mapper.readTree(request.prompt());
              assertEquals("Original question", payload.path("prompt").asText());
              var responses = payload.path("responses");
              assertEquals(results.size(), responses.size());
              var actual = new HashSet<String>();
              var assessments = mapper.createArrayNode();
              for (var response : responses) {
                actual.add(response.path("answer").asText());
                assertEquals(usage.responseTimeMs(), response.path("milliseconds").asLong());
                assertEquals(usage.ttftMs(), response.path("ttftMs").asLong());
                assertEquals(
                    usage.outputTokens().intValue(), response.path("outputTokens").asInt());
                assertEquals(
                    0, usage.estimatedCostUsd().compareTo(response.path("costUSD").decimalValue()));
                assessments
                    .addObject()
                    .put("modelId", response.path("id").asText())
                    .put("strength", "Clear")
                    .put("limitation", "Brief");
              }
              assertEquals(new HashSet<>(results.stream().map(Result::response).toList()), actual);
              var verdict = mapper.createObjectNode();
              verdict.putArray("similarities");
              verdict.putArray("differences");
              verdict.putArray("contradictions");
              verdict.set("assessments", assessments);
              verdict.putNull("qualityWinner").put("qualityReason", "Tie");
              verdict.putNull("recommended").put("reason", "Tie");
              verdict.putArray("alternatives");
              return new Answer(verdict.toString(), usage);
            });
    var review =
        new LiveEvaluationService(inference, mapper, registry, new EvaluationProperties(null))
            .evaluate("Original question", results, firstModel);
    assertEquals(results.size(), review.verdict().assessments().size());
  }
}
