package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.playground.client.InferenceClient;
import com.playground.config.ExecutionProperties;
import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.model.Answer;
import com.playground.model.Choice;
import com.playground.model.Comparison;
import com.playground.model.Evaluation;
import com.playground.model.Metrics;
import com.playground.model.Params;
import com.playground.model.Result;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

class ComparisonServiceTest extends ComparisonFixture {
  @Test
  void tiesAndIncompleteRunsHaveNoFalseWinner() {
    var r = new Result(firstChoice.modelId(), "A", usage);
    var s = new Result(secondChoice.modelId(), "B", usage);
    assertEquals(
        List.of(firstModel.id(), secondModel.id()),
        ComparisonService.winners(List.of(r, s), Metrics::ttftMs));
    assertTrue(ComparisonService.winners(List.of(s), Metrics::ttftMs).isEmpty());
  }

  @Test
  void parallelFailurePreservesTheOtherResultAndSkipsEvaluation() {
    var client = mock(InferenceClient.class);
    var grader = mock(EvaluationService.class);

    var ready = new CountDownLatch(2);
    when(client.generate(any(), any()))
        .thenAnswer(
            call -> {
              ready.countDown();
              if (!ready.await(2, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Requests did not overlap");
              }
              if (secondModel.equals(call.<InferenceClient.Request>getArgument(0).model())) {
                throw new InferenceException(InferenceError.MODEL_TIMEOUT, "timeout");
              }
              Consumer<String> delta = call.getArgument(1);
              delta.accept("Hello");
              return new Answer("Hello", usage);
            });
    try (var threads = new SimpleAsyncTaskExecutor()) {
      threads.setVirtualThreads(true);
      var limits =
          new ExecutionProperties(
              8,
              32,
              Duration.ofSeconds(4),
              Duration.ofSeconds(4),
              Duration.ofSeconds(5),
              Duration.ofSeconds(4),
              Duration.ofSeconds(20));
      var service =
          new ComparisonService(
              threads,
              client,
              grader,
              registry,
              new ComparisonValidator(registry),
              new InferenceExecutor(threads, limits));
      var events = new ConcurrentHashMap<String, Object>();
      var req = new Comparison("q", List.of(firstChoice, secondChoice), new Evaluation(true));
      service.run(req, service.prepare(req), events::put);
      assertTrue(events.containsKey("model.completed"));
      assertTrue(events.containsKey("model.failed"));
      assertEquals(
          "PARTIAL_SUCCESS",
          ((com.playground.dto.response.ComparisonEvents.Summary)
                  events.get("comparison.completed"))
              .status()
              .name());
      verifyNoInteractions(grader);
    }
  }

  @Test
  void rejectedSubmissionPreservesOtherResultsAndSummary() {
    var count = new java.util.concurrent.atomic.AtomicInteger();
    org.springframework.core.task.AsyncTaskExecutor tasks =
        work -> {
          if (count.incrementAndGet() == 2) {
            throw new RejectedExecutionException();
          }
          work.run();
        };
    var service =
        new ComparisonService(
            tasks,
            mock(InferenceClient.class),
            mock(EvaluationService.class),
            registry,
            new ComparisonValidator(registry),
            mock(InferenceExecutor.class));
    var previous = new Result(firstChoice.modelId(), "ok", usage);
    var events = new ArrayList<String>();
    service.run(
        new Comparison("q", List.of(firstChoice, secondChoice), new Evaluation(true)),
        Map.of(firstChoice.modelId(), previous),
        (name, value) -> events.add(name));
    assertEquals(
        List.of(
            "comparison.started",
            "model.reused",
            "model.failed",
            "metrics.completed",
            "comparison.completed"),
        events);
  }

  @Test
  void unexpectedCandidateFailureDoesNotAbortOtherCandidates() {
    var inference = mock(InferenceExecutor.class);
    when(inference.generate(anyBoolean(), any(), any()))
        .thenThrow(new IllegalStateException("sensitive"))
        .thenReturn(new Answer("ok", usage));
    var service =
        new ComparisonService(
            Runnable::run,
            mock(InferenceClient.class),
            mock(EvaluationService.class),
            registry,
            new ComparisonValidator(registry),
            inference);
    var events = new HashMap<String, Object>();
    service.run(
        new Comparison("q", List.of(firstChoice, secondChoice), new Evaluation(true)),
        Map.of(),
        events::put);
    assertTrue(events.containsKey("model.completed"));
    assertFalse(events.get("model.failed").toString().contains("sensitive"));
    assertTrue(events.containsKey("comparison.completed"));
  }

  @Test
  void choosingAnEffortGivesANonReasoningModelTheReasoningFirstTokenWait() {
    var inference = mock(InferenceExecutor.class);
    when(inference.generate(anyBoolean(), any(), any())).thenReturn(new Answer("ok", usage));
    var service =
        new ComparisonService(
            Runnable::run,
            mock(InferenceClient.class),
            mock(EvaluationService.class),
            registry,
            new ComparisonValidator(registry),
            inference);
    var plain = new Choice("qwen3.8-max", null, null);
    var thinking = new Choice("qwen3.8-max", new Params(null, null, null, null, "low"), null);
    service.run(new Comparison("q", List.of(plain), new Evaluation(false)), Map.of(), (e, d) -> {});
    service.run(
        new Comparison("q", List.of(thinking), new Evaluation(false)), Map.of(), (e, d) -> {});
    var order = inOrder(inference);
    order.verify(inference).generate(eq(false), any(), any());
    order.verify(inference).generate(eq(true), any(), any());
  }

  @Test
  void allRejectedCandidatesStillProduceASummary() {
    var service =
        new ComparisonService(
            task -> {
              throw new RejectedExecutionException();
            },
            mock(InferenceClient.class),
            mock(EvaluationService.class),
            registry,
            new ComparisonValidator(registry),
            mock(InferenceExecutor.class));
    var events = new ArrayList<String>();
    service.run(
        new Comparison("q", List.of(firstChoice, secondChoice), new Evaluation(true)),
        Map.of(),
        (name, payload) -> events.add(name));
    assertEquals(
        List.of(
            "comparison.started",
            "model.failed",
            "model.failed",
            "metrics.completed",
            "comparison.completed"),
        events);
  }

  @Test
  void failedEvaluationPreservesBothReusedResponses() {
    var inference = mock(InferenceExecutor.class);
    when(inference.evaluate(any()))
        .thenThrow(new InferenceException(InferenceError.INVALID_VERDICT, "Invalid verdict."));
    var service =
        new ComparisonService(
            Runnable::run,
            mock(InferenceClient.class),
            mock(EvaluationService.class),
            registry,
            new ComparisonValidator(registry),
            inference);
    var previous =
        Map.of(
            firstChoice.modelId(),
            new Result(firstChoice.modelId(), "one", usage),
            secondChoice.modelId(),
            new Result(secondChoice.modelId(), "two", usage));
    var events = new ArrayList<String>();
    service.run(
        new Comparison("q", List.of(firstChoice, secondChoice), new Evaluation(true)),
        previous,
        (name, payload) -> events.add(name));
    assertEquals(
        List.of(
            "comparison.started",
            "model.reused",
            "model.reused",
            "metrics.completed",
            "evaluation.started",
            "evaluation.failed",
            "comparison.completed"),
        events);
  }

  @Test
  void transportFailureDoesNotEmitModelFailure() {
    var service =
        new ComparisonService(
            Runnable::run,
            mock(InferenceClient.class),
            mock(EvaluationService.class),
            registry,
            new ComparisonValidator(registry),
            mock(InferenceExecutor.class));
    var events = new ArrayList<String>();
    var failure =
        assertThrows(
            java.util.concurrent.CompletionException.class,
            () ->
                service.run(
                    new Comparison("q", List.of(firstChoice, secondChoice), new Evaluation(true)),
                    Map.of(),
                    (name, payload) -> {
                      events.add(name);
                      if (name.equals("model.started")) {
                        throw new IllegalStateException("closed");
                      }
                    }));
    org.junit.jupiter.api.Assertions.assertInstanceOf(
        com.playground.exception.StreamWriteException.class, failure.getCause());
    assertFalse(events.contains("model.failed"));
  }

  @Test
  void singleModelSkipsMetricsComparisonAndEvaluation() {
    var grader = mock(EvaluationService.class);
    var inference = mock(InferenceExecutor.class);
    when(inference.generate(anyBoolean(), any(), any())).thenReturn(new Answer("ok", usage));
    var service =
        new ComparisonService(
            Runnable::run,
            mock(InferenceClient.class),
            grader,
            registry,
            new ComparisonValidator(registry),
            inference);
    var request = new Comparison("q", List.of(firstChoice), new Evaluation(true));
    var events = new HashMap<String, Object>();
    service.run(request, service.prepare(request), events::put);
    assertTrue(events.containsKey("model.completed"));
    assertFalse(events.containsKey("metrics.completed"));
    assertFalse(events.containsKey("evaluation.started"));
    var completed =
        (com.playground.dto.response.ComparisonEvents.Summary) events.get("comparison.completed");
    assertEquals(
        com.playground.dto.response.ComparisonEvents.EvaluationStatus.DISABLED,
        completed.evaluationStatus());
    verifyNoInteractions(grader);
  }
}
