package com.playground.dto.response;

import com.playground.exception.InferenceException;
import com.playground.exception.StreamWriteException;
import com.playground.model.Result;
import com.playground.service.EvaluationService.Review;
import java.util.List;
import java.util.function.BiConsumer;

/** One publisher per comparison. Keep the wire names stable for the React stream parser. */
public record ComparisonEvents(String comparisonId, BiConsumer<String, Object> sink) {
  public enum EvaluationStatus {
    DISABLED,
    SKIPPED,
    COMPLETED,
    FAILED
  }

  public enum Status {
    SUCCESS,
    PARTIAL_SUCCESS,
    FAILED
  }

  public record Started(String comparisonId, boolean scripted) {}

  public record ModelId(String modelId) {}

  public record Delta(String modelId, String content) {}

  public record ModelFailure(String modelId, String code, String message) {}

  public record EvaluationFailure(String code, String message) {}

  public record Winners(
      List<String> ttftMs, List<String> responseTimeMs, List<String> estimatedCostUsd) {}

  public record Summary(
      String comparisonId,
      int successfulModels,
      int failedModels,
      EvaluationStatus evaluationStatus,
      Status status) {}

  private void publish(String event, Object payload) {
    try {
      sink.accept(event, payload);
    } catch (StreamWriteException failure) {
      throw failure;
    } catch (RuntimeException failure) {
      throw new StreamWriteException(failure);
    }
  }

  public void start(boolean scripted) {
    publish("comparison.started", new Started(comparisonId, scripted));
  }

  public void startModel(String id) {
    publish("model.started", new ModelId(id));
  }

  public void delta(String id, String content) {
    publish("model.delta", new Delta(id, content));
  }

  public void completed(Result result) {
    publish("model.completed", result);
  }

  public void reused(Result result) {
    publish("model.reused", result);
  }

  public void failed(String id, InferenceException failure) {
    publish("model.failed", new ModelFailure(id, failure.code(), failure.getMessage()));
  }

  public void metrics(Winners winners) {
    publish("metrics.completed", winners);
  }

  public void startEvaluation(String id) {
    publish("evaluation.started", new ModelId(id));
  }

  public void evaluated(Review review) {
    publish("evaluation.completed", review);
  }

  public void evaluationFailed(InferenceException failure) {
    publish("evaluation.failed", new EvaluationFailure(failure.code(), failure.getMessage()));
  }

  public void finish(Summary summary) {
    publish("comparison.completed", summary);
  }
}
