package com.playground.model;

import com.playground.exception.InvalidComparisonException;
import java.util.List;
import java.util.Set;

public record ParameterConstraints(
    int minOutputTokens,
    int defaultMaxOutputTokens,
    Range temperature,
    Range topP,
    Range topK,
    List<String> reasoningEfforts) {
  private static final List<String> STANDARD_EFFORTS = List.of("low", "medium", "high", "max");

  public static final ParameterConstraints STANDARD =
      new ParameterConstraints(
          1,
          Params.DEFAULT_OUTPUT_TOKENS,
          new Range(0, 1, false),
          new Range(0, 1, true),
          new Range(1, 100, false),
          STANDARD_EFFORTS);

  public ParameterConstraints {
    reasoningEfforts = List.copyOf(reasoningEfforts);
  }

  public record Range(int min, int max, boolean exclusiveMin) {
    boolean contains(double value) {
      return (exclusiveMin ? value > min : value >= min) && value <= max;
    }
  }

  static void checkSupport(
      String id, List<String> supported, boolean exclusiveSampling, List<String> efforts) {
    var known = Set.of("temperature", "topP", "topK", "reasoningEffort");
    if (!known.containsAll(supported) || Set.copyOf(supported).size() != supported.size()) {
      throw new IllegalArgumentException("Unknown or duplicate parameter for " + id);
    }
    if (supported.contains("reasoningEffort") == efforts.isEmpty()
        || !STANDARD_EFFORTS.containsAll(efforts)
        || Set.copyOf(efforts).size() != efforts.size()) {
      throw new IllegalArgumentException("Reasoning effort levels must match support for " + id);
    }
    if (exclusiveSampling && !(supported.contains("temperature") && supported.contains("topP"))) {
      throw new IllegalArgumentException(
          "Exclusive sampling requires temperature and Top P for " + id);
    }
  }

  public void validate(Model model, Params params) {
    int maximum = model.outputTokenLimit();
    if (params.limit() < minOutputTokens || params.limit() > maximum) {
      throw new InvalidComparisonException(
          model.name()
              + " accepts an output budget between "
              + minOutputTokens
              + " and "
              + maximum
              + " tokens.");
    }
    var supported = model.supportedParameters();
    checkNumber("temperature", params.temperature(), temperature, supported);
    checkNumber("topP", params.topP(), topP, supported);
    checkNumber("topK", params.topK(), topK, supported);
    if (params.reasoningEffort() != null
        && !model.reasoningEfforts().contains(params.reasoningEffort())) {
      throw new InvalidComparisonException("Invalid reasoning effort.");
    }
    if (model.exclusiveSampling() && params.temperature() != null && params.topP() != null) {
      throw new InvalidComparisonException("Choose either temperature or Top P.");
    }
  }

  private static void checkNumber(String name, Number value, Range range, List<String> supported) {
    if (value == null) {
      return;
    }
    if (!supported.contains(name) || !range.contains(value.doubleValue())) {
      throw new InvalidComparisonException("Invalid " + name + ".");
    }
  }
}
