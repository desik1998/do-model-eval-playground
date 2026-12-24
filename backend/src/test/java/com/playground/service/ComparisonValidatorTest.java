package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.playground.exception.InvalidComparisonException;
import com.playground.model.Choice;
import com.playground.model.Comparison;
import com.playground.model.Params;
import com.playground.model.Result;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComparisonValidatorTest extends ComparisonFixture {
  @Test
  void rejectsDuplicatesAndUnsupportedControls() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ComparisonValidator(registry)
                .validate(new Comparison("Hi", List.of(firstChoice, firstChoice), null)));
    // DigitalOcean rejects max effort for Qwen with HTTP 400.
    var invalid = new Choice("qwen3.8-max", new Params(1024, null, null, null, "max"), null);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ComparisonValidator(registry)
                .validate(new Comparison("Hi", List.of(firstChoice, invalid), null)));
    assertDoesNotThrow(
        () ->
            new ComparisonValidator(registry)
                .validate(new Comparison("Hi", List.of(firstChoice, secondChoice), null)));
  }

  @Test
  void acceptsLongMultilingualPromptsWithoutTreatingBytesAsTokens() {
    var prompt = "東京 🌍 ".repeat(1000);
    assertDoesNotThrow(
        () ->
            new ComparisonValidator(registry)
                .validate(new Comparison(prompt, List.of(firstChoice, secondChoice), null)));
  }

  @Test
  void rejectsOutputAboveGptOssLimit() {
    var invalid =
        new Choice(
            firstModel.id(),
            new Params(firstModel.maxOutputTokens() + 1, null, null, null, null),
            null);
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ComparisonValidator(registry)
                .validate(new Comparison("Hi", List.of(invalid, secondChoice), null)));
  }

  @Test
  void rejectsUnknownCandidate() {
    var validator = new ComparisonValidator(registry);
    var choices = List.of(firstChoice, new Choice("unknown", null, null));
    assertThrows(
        InvalidComparisonException.class,
        () -> validator.validate(new Comparison("Hi", choices, null)));
  }

  @Test
  void rejectsPreviousResultForDifferentModel() {
    var previous = new Result(secondModel.id(), "response", usage);
    var choice = new Choice(firstModel.id(), null, previous);
    assertThrows(
        InvalidComparisonException.class,
        () ->
            new ComparisonValidator(registry)
                .validate(new Comparison("Hi", List.of(choice), null)));
  }

  @Test
  void appliesThePlaygroundCeilingOrALowerPublishedLimit() {
    var validator = new ComparisonValidator(registry);
    for (var model : registry.catalog().models()) {
      int maximum = model.outputTokenLimit();
      var valid = new Choice(model.id(), new Params(maximum, null, null, null, null), null);
      assertDoesNotThrow(() -> validator.validate(new Comparison("Hi", List.of(valid), null)));
      for (int limit : List.of(0, maximum + 1)) {
        var invalid = new Choice(model.id(), new Params(limit, null, null, null, null), null);
        assertThrows(
            InvalidComparisonException.class,
            () -> validator.validate(new Comparison("Hi", List.of(invalid), null)));
      }
    }
  }
}
