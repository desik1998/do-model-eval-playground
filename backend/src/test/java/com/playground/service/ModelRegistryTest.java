package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.playground.exception.InvalidComparisonException;
import com.playground.model.Model;
import com.playground.model.ModelCatalog;
import com.playground.model.ParameterConstraints;
import com.playground.model.Params;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModelRegistryTest extends ComparisonFixture {
  @Test
  void costUsesPerMillionRatesAndKeepsUnknownDistinctFromFree() {
    assertEquals(0, firstModel.price(100, 200).compareTo(usage.estimatedCostUsd()));
    assertNull(firstModel.price(null, 300));
  }

  @Test
  void catalogRejectsDuplicateIdsAndRequiresTwoModels() {
    assertDoesNotThrow(() -> new ModelCatalog(registry.catalog().models().reversed()));
    assertThrows(IllegalArgumentException.class, () -> new ModelCatalog(List.of(firstModel)));
    assertThrows(
        IllegalArgumentException.class,
        () -> new ModelCatalog(List.of(firstModel, secondModel, firstModel)));
  }

  @Test
  void rejectsInvalidMetadataBeforeServingTheCatalog() {
    assertThrows(IllegalArgumentException.class, () -> model(-1, 8000, List.of(), false));
    assertThrows(IllegalArgumentException.class, () -> model(0, 0, List.of(), false));
    assertThrows(IllegalArgumentException.class, () -> model(1, 8000, List.of("typo"), false));
    assertThrows(
        IllegalArgumentException.class, () -> model(1, 8000, List.of("topP", "topP"), false));
    assertThrows(IllegalArgumentException.class, () -> model(1, 8000, List.of("topP"), true));
  }

  private Model model(int price, int context, List<String> controls, boolean exclusive) {
    return new Model(
        "fixture",
        "Fixture",
        "Test",
        BigDecimal.valueOf(price),
        BigDecimal.ZERO,
        context,
        null,
        controls,
        exclusive,
        false,
        null,
        "Text");
  }

  @Test
  void reasoningEffortLevelsAreValidatedPerModel() {
    var rules = ParameterConstraints.STANDARD;
    var max = new Params(null, null, null, null, "max");
    assertDoesNotThrow(() -> rules.validate(registry.get("kimi-k3.1-pro"), max));
    // DigitalOcean returns 400 for max on GPT-OSS and Qwen, so the playground rejects it first.
    assertThrows(InvalidComparisonException.class, () -> rules.validate(firstModel, max));
    assertThrows(
        InvalidComparisonException.class, () -> rules.validate(registry.get("qwen3.8-max"), max));
    assertThrows(
        IllegalArgumentException.class, () -> model(1, 8000, List.of("reasoningEffort"), false));
  }

  @Test
  void reasoningIsOptionalAndDefaultsToFalse() {
    assertTrue(registry.get("kimi-k3.1-pro").reasoning());
    assertFalse(registry.get("qwen3.8-max").reasoning());
  }

  @Test
  void outputBudgetsFollowThePublishedLimitOrTheContextWindow() {
    assertEquals(1048576, registry.get("glm-5.3").publishedOutputLimit());
    assertEquals(4096, firstModel.publishedOutputLimit());
    assertEquals(secondModel.contextWindow(), secondModel.publishedOutputLimit());
  }

  @Test
  void candidateOutputIsCappedAtTheCeilingUnlessThePublishedLimitIsLower() {
    assertEquals(16384, registry.get("glm-5.3").outputTokenLimit());
    assertEquals(16384, secondModel.outputTokenLimit());
    assertEquals(4096, firstModel.outputTokenLimit());
  }

  @Test
  void enforcesAdvertisedSamplingLimitsAndExclusions() {
    var rules = ParameterConstraints.STANDARD;
    var samplingModel = model(1, 8000, List.of("temperature", "topP", "topK"), true);
    var both = new Params(null, 0.0, 0.001, null, null);
    assertDoesNotThrow(() -> rules.validate(secondModel, both));
    assertThrows(InvalidComparisonException.class, () -> rules.validate(samplingModel, both));
    assertThrows(
        InvalidComparisonException.class,
        () -> rules.validate(secondModel, new Params(null, null, 0.0, null, null)));
    assertDoesNotThrow(() -> rules.validate(samplingModel, new Params(null, 1.0, null, 100, null)));
    assertThrows(
        InvalidComparisonException.class,
        () -> rules.validate(samplingModel, new Params(null, null, null, 101, null)));
    var reasoningModel = registry.get("openai-gpt-oss-120b");
    assertDoesNotThrow(
        () -> rules.validate(reasoningModel, new Params(null, null, null, null, "high")));
    assertThrows(
        InvalidComparisonException.class,
        () -> rules.validate(reasoningModel, new Params(null, null, null, null, "unknown")));
  }
}
