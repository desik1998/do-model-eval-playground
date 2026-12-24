package com.playground.config;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Reasoning effort sent with the judge request. Blank sends none, so the provider default applies
 * (max for Kimi K3.1 Pro).
 */
@ConfigurationProperties("evaluation")
public record EvaluationProperties(String judgeReasoningEffort) {
  private static final Set<String> LEVELS = Set.of("low", "medium", "high", "max");

  public EvaluationProperties {
    judgeReasoningEffort =
        judgeReasoningEffort == null || judgeReasoningEffort.isBlank()
            ? null
            : judgeReasoningEffort.strip();
    if (judgeReasoningEffort != null && !LEVELS.contains(judgeReasoningEffort)) {
      throw new IllegalStateException("JUDGE_REASONING_EFFORT must be low, medium, high or max.");
    }
  }
}
