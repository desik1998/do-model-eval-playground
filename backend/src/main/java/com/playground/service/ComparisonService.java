package com.playground.service;

import com.playground.client.InferenceClient;
import com.playground.dto.response.ComparisonEvents;
import com.playground.dto.response.ComparisonEvents.EvaluationStatus;
import com.playground.dto.response.ComparisonEvents.Status;
import com.playground.dto.response.ComparisonEvents.Summary;
import com.playground.dto.response.ComparisonEvents.Winners;
import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.exception.StreamWriteException;
import com.playground.model.Choice;
import com.playground.model.Comparison;
import com.playground.model.Metrics;
import com.playground.model.Model;
import com.playground.model.Result;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.stereotype.Service;

@Service
public class ComparisonService {
  private final AsyncTaskExecutor executor;
  private final InferenceClient client;
  private final EvaluationService evaluation;
  private final Model evaluator;
  private final ModelRegistry registry;
  private final ComparisonValidator validator;
  private final InferenceExecutor inference;

  public ComparisonService(
      @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor,
      InferenceClient client,
      EvaluationService evaluation,
      ModelRegistry registry,
      ComparisonValidator validator,
      InferenceExecutor inference) {
    this.executor = executor;
    this.client = client;
    this.evaluation = evaluation;
    this.evaluator = registry.get("kimi-k3.1-pro");
    this.registry = registry;
    this.validator = validator;
    this.inference = inference;
  }

  private static final Logger log = LoggerFactory.getLogger(ComparisonService.class);

  public Map<String, Result> prepare(Comparison request) {
    validator.validate(request);
    client.validate(request);
    var previous = new HashMap<String, Result>();
    for (Choice choice : request.models()) {
      var result = choice.previousResult();
      if (result != null) {
        previous.put(choice.modelId(), result);
      }
    }
    return Map.copyOf(previous);
  }

  public void run(
      Comparison request, Map<String, Result> previous, BiConsumer<String, Object> sink) {
    var events = new ComparisonEvents(UUID.randomUUID().toString(), sink);
    events.start(client.scripted());
    var tasks =
        request.models().stream()
            .map(choice -> submit(request, choice, previous.get(choice.modelId()), events))
            .toList();
    var results = tasks.stream().map(CompletableFuture::join).flatMap(Optional::stream).toList();
    if (request.models().size() > 1) {
      events.metrics(
          new Winners(
              winners(results, Metrics::ttftMs),
              winners(results, Metrics::responseTimeMs),
              winners(results, Metrics::estimatedCostUsd)));
    }
    var evaluationStatus = evaluate(request, results, events);
    int failures = tasks.size() - results.size();
    var status = Status.SUCCESS;
    if (results.isEmpty()) {
      status = Status.FAILED;
    } else if (failures > 0) {
      status = Status.PARTIAL_SUCCESS;
    }
    events.finish(
        new Summary(events.comparisonId(), results.size(), failures, evaluationStatus, status));
    log.atInfo()
        .addKeyValue("comparisonId", events.comparisonId())
        .addKeyValue("successfulModels", results.size())
        .addKeyValue("failedModels", failures)
        .addKeyValue("evaluationStatus", evaluationStatus)
        .log("Comparison completed");
  }

  private CompletableFuture<Optional<Result>> submit(
      Comparison request, Choice choice, Result previous, ComparisonEvents events) {
    try {
      return CompletableFuture.supplyAsync(
          () -> {
            if (previous != null) {
              events.reused(previous);
              return Optional.of(previous);
            }
            return infer(request, choice, events);
          },
          executor);
    } catch (RejectedExecutionException rejected) {
      return CompletableFuture.completedFuture(
          failed(
              events,
              choice.modelId(),
              new InferenceException(
                  InferenceError.BUSY, "At capacity. Retry shortly.", rejected)));
    }
  }

  private Optional<Result> infer(Comparison request, Choice choice, ComparisonEvents events) {
    String modelId = choice.modelId();
    log.atDebug()
        .addKeyValue("comparisonId", events.comparisonId())
        .addKeyValue("modelId", modelId)
        .log("Model started");
    events.startModel(modelId);
    try {
      var model = registry.get(modelId);
      var input = new InferenceClient.Request(model, choice.settings(), null, request.prompt());
      var answer =
          inference.generate(
              // Qwen reasons only when an effort is set, so either signal gets the longer wait.
              model.reasoning() || choice.settings().reasoningEffort() != null,
              delta -> client.generate(input, delta),
              part -> events.delta(modelId, part));
      var result = new Result(modelId, answer.text(), answer.metrics());
      events.completed(result);
      return Optional.of(result);
    } catch (StreamWriteException transport) {
      throw transport;
    } catch (InferenceException failure) {
      return failed(events, modelId, failure);
    } catch (RuntimeException unexpected) {
      return failed(
          events,
          modelId,
          new InferenceException(
              InferenceError.INFERENCE, "Could not complete this model.", unexpected));
    }
  }

  private Optional<Result> failed(
      ComparisonEvents events, String modelId, InferenceException failure) {
    logFailure(events, modelId, failure);
    events.failed(modelId, failure);
    return Optional.empty();
  }

  private void logFailure(ComparisonEvents events, String modelId, InferenceException failure) {
    var entry = "INFERENCE".equals(failure.code()) ? log.atError() : log.atWarn();
    entry
        .addKeyValue("comparisonId", events.comparisonId())
        .addKeyValue("modelId", modelId)
        .addKeyValue("errorCode", failure.code());
    if (failure.getCause() != null) {
      entry.addKeyValue("causeType", failure.getCause().getClass().getSimpleName());
    }
    entry.log("Model operation failed");
  }

  private EvaluationStatus evaluate(
      Comparison request, List<Result> results, ComparisonEvents events) {
    if (!request.evaluate()) {
      return EvaluationStatus.DISABLED;
    }
    if (results.size() < 2) {
      return EvaluationStatus.SKIPPED;
    }
    events.startEvaluation(evaluator.id());
    try {
      var review =
          inference.evaluate(() -> evaluation.evaluate(request.prompt(), results, evaluator));
      events.evaluated(review);
      return EvaluationStatus.COMPLETED;
    } catch (InferenceException failure) {
      logFailure(events, evaluator.id(), failure);
      events.evaluationFailed(failure);
      return EvaluationStatus.FAILED;
    }
  }

  static <N extends Comparable<N>> List<String> winners(
      List<Result> rows, Function<Metrics, N> metric) {
    if (rows.size() < 2
        || rows.stream().anyMatch(result -> metric.apply(result.metrics()) == null)) {
      return List.of();
    }
    N minimum =
        rows.stream()
            .map(result -> metric.apply(result.metrics()))
            .min(Comparator.naturalOrder())
            .orElseThrow();
    return rows.stream()
        .filter(result -> metric.apply(result.metrics()).compareTo(minimum) == 0)
        .map(Result::modelId)
        .toList();
  }
}
