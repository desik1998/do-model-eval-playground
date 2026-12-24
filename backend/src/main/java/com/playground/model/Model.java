package com.playground.model;

import java.math.BigDecimal;
import java.util.List;

public record Model(
    String id,
    String name,
    String provider,
    BigDecimal inputUsdPerMillionTokens,
    BigDecimal outputUsdPerMillionTokens,
    int contextWindow,
    Integer maxOutputTokens,
    List<String> supportedParameters,
    boolean exclusiveSampling,
    Boolean reasoning,
    List<String> reasoningEfforts,
    String reference) {
  public Model {
    // Optional in models.json. Omitted means the model answers without a thinking phase.
    reasoning = Boolean.TRUE.equals(reasoning);
    if (blank(id) || !id.equals(id.strip()) || blank(name) || blank(provider) || blank(reference)) {
      throw new IllegalArgumentException(
          "Model metadata requires an ID, name, provider and description.");
    }
    if (inputUsdPerMillionTokens == null
        || inputUsdPerMillionTokens.signum() < 0
        || outputUsdPerMillionTokens == null
        || outputUsdPerMillionTokens.signum() < 0) {
      throw new IllegalArgumentException("Missing or negative price for " + id);
    }
    if (contextWindow <= Params.DEFAULT_OUTPUT_TOKENS
        || (maxOutputTokens != null
            && (maxOutputTokens < Params.DEFAULT_OUTPUT_TOKENS
                || maxOutputTokens > contextWindow))) {
      throw new IllegalArgumentException("Invalid context or output limit for " + id);
    }
    supportedParameters = List.copyOf(supportedParameters);
    // Levels the provider accepts for this model. DigitalOcean rejects other values with HTTP 400.
    reasoningEfforts = reasoningEfforts == null ? List.of() : List.copyOf(reasoningEfforts);
    ParameterConstraints.checkSupport(id, supportedParameters, exclusiveSampling, reasoningEfforts);
  }

  /** The provider's published output maximum, or the context window when none is published. */
  public int publishedOutputLimit() {
    return maxOutputTokens == null ? contextWindow : maxOutputTokens;
  }

  /** The largest output budget a candidate may request: the playground ceiling or less. */
  public int outputTokenLimit() {
    return Math.min(Params.OUTPUT_TOKEN_CEILING, publishedOutputLimit());
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  public BigDecimal price(Integer inputTokens, Integer outputTokens) {
    if (inputTokens == null || outputTokens == null) {
      return null;
    }
    return inputUsdPerMillionTokens
        .multiply(BigDecimal.valueOf(inputTokens))
        .add(outputUsdPerMillionTokens.multiply(BigDecimal.valueOf(outputTokens)))
        .movePointLeft(6);
  }
}
