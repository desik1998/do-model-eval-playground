package com.playground.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.playground.model.Choice;
import com.playground.model.Metrics;
import com.playground.model.Model;
import java.math.BigDecimal;

abstract class ComparisonFixture {
  // Match application.properties so catalog parsing fails here the same way it fails at startup.
  final ObjectMapper mapper =
      new ObjectMapper()
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
  ModelRegistry registry;
  Model firstModel, secondModel;
  Choice firstChoice, secondChoice;
  final Metrics usage = new Metrics(100, 250, 100, 200, new BigDecimal("0.00015"));

  @org.junit.jupiter.api.BeforeEach
  void prepareFixture() throws Exception {
    registry = new ModelRegistry(mapper);
    firstModel = registry.get("openai-gpt-oss-120b");
    secondModel = registry.get("deepseek-v4.1-flash-1214");
    firstChoice = new Choice(firstModel.id(), null, null);
    secondChoice = new Choice(secondModel.id(), null, null);
  }
}
