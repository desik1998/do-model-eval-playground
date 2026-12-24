package com.playground.dto.response;

import com.playground.model.Model;
import com.playground.model.ParameterConstraints;
import java.math.BigDecimal;
import java.util.List;

public record PlaygroundResponse(
    ParameterConstraints parameterConstraints, List<ModelResponse> models) {
  public PlaygroundResponse {
    models = List.copyOf(models);
  }

  public record ModelResponse(
      String id,
      String name,
      String provider,
      BigDecimal inputUsdPerMillionTokens,
      BigDecimal outputUsdPerMillionTokens,
      int contextWindow,
      int maxOutputTokens,
      List<String> supportedParameters,
      boolean exclusiveSampling,
      boolean reasoning,
      List<String> reasoningEfforts,
      String reference) {
    public static ModelResponse from(Model model) {
      return new ModelResponse(
          model.id(),
          model.name(),
          model.provider(),
          model.inputUsdPerMillionTokens(),
          model.outputUsdPerMillionTokens(),
          model.contextWindow(),
          model.outputTokenLimit(),
          model.supportedParameters(),
          model.exclusiveSampling(),
          model.reasoning(),
          model.reasoningEfforts(),
          model.reference());
    }
  }
}
