package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.playground.dto.request.ComparisonRequest;
import com.playground.dto.request.ComparisonRequest.EvaluationRequest;
import com.playground.dto.request.ComparisonRequest.ModelRequest;
import jakarta.validation.Validation;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComparisonRequestTest extends ComparisonFixture {
  @Test
  void validatesComparisonShapeBeforeCheckingModelCapabilities() {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var firstChoice = new ModelRequest(firstModel.id(), null, null);
      var secondChoice = new ModelRequest(secondModel.id(), null, null);
      var evaluation = new EvaluationRequest(false);
      var validator = factory.getValidator();
      assertTrue(
          validator
              .validate(new ComparisonRequest("Hi", List.of(firstChoice, secondChoice), evaluation))
              .isEmpty());
      assertTrue(
          validator
              .validate(new ComparisonRequest("Hi", List.of(firstChoice), evaluation))
              .isEmpty());
      var selections =
          registry.catalog().models().stream()
              .map(model -> new ModelRequest(model.id(), null, null))
              .toList();
      assertTrue(validator.validate(new ComparisonRequest("Hi", selections, evaluation)).isEmpty());
      assertEquals(1, validator.validate(new ComparisonRequest("Hi", selections, null)).size());
      assertEquals(
          1,
          validator
              .validate(new ComparisonRequest("Hi", selections, new EvaluationRequest(null)))
              .size());
      for (var invalid :
          List.of(
              new ComparisonRequest("  ", List.of(firstChoice, secondChoice), evaluation),
              new ComparisonRequest("Hi", null, evaluation),
              new ComparisonRequest("Hi", List.of(), evaluation),
              new ComparisonRequest("Hi", Arrays.asList(firstChoice, null), evaluation),
              new ComparisonRequest(
                  "Hi", List.of(firstChoice, new ModelRequest("", null, null)), evaluation))) {
        assertEquals(1, validator.validate(invalid).size());
      }
    }
  }
}
