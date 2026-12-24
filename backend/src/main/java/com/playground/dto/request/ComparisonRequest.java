package com.playground.dto.request;

import com.playground.model.Choice;
import com.playground.model.Comparison;
import com.playground.model.Evaluation;
import com.playground.model.Params;
import com.playground.model.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ComparisonRequest(
    @NotBlank(message = "Enter a prompt.") String prompt,
    @NotNull(message = "Select at least one model.")
        @Size(min = 1, message = "Select at least one model.")
        List<@NotNull(message = "Select a supported model.") @Valid ModelRequest> models,
    @NotNull(message = "Specify whether to enable evaluation.") @Valid
        EvaluationRequest evaluation) {
  public record EvaluationRequest(
      @NotNull(message = "Specify whether to enable evaluation.") Boolean enabled) {
    Evaluation toEvaluation() {
      return new Evaluation(enabled);
    }
  }

  public record ModelRequest(
      @NotBlank(message = "Select a supported model.") String modelId,
      Params parameters,
      Result previousResult) {
    Choice toChoice() {
      return new Choice(modelId, parameters, previousResult);
    }
  }

  public Comparison toComparison() {
    return new Comparison(
        prompt, models.stream().map(ModelRequest::toChoice).toList(), evaluation.toEvaluation());
  }
}
