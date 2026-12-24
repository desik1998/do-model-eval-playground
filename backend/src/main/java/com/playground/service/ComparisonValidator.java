package com.playground.service;

import com.playground.exception.InvalidComparisonException;
import com.playground.model.Choice;
import com.playground.model.Comparison;
import com.playground.model.ParameterConstraints;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class ComparisonValidator {
  private final ModelRegistry registry;

  public ComparisonValidator(ModelRegistry registry) {
    this.registry = registry;
  }

  public void validate(Comparison request) {
    Set<String> seen = new HashSet<>();
    for (Choice choice : request.models()) {
      if (!seen.add(choice.modelId())) {
        throw new InvalidComparisonException("Choose different models.");
      }
      ParameterConstraints.STANDARD.validate(registry.get(choice.modelId()), choice.settings());
      validatePreviousResult(choice);
    }
  }

  private void validatePreviousResult(Choice choice) {
    var result = choice.previousResult();
    if (result == null) {
      return;
    }
    if (!choice.modelId().equals(result.modelId())
        || result.response() == null
        || result.response().isBlank()
        || result.metrics() == null) {
      throw new InvalidComparisonException("Invalid previous model result.");
    }
  }
}
