package com.playground.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("execution")
public record ExecutionProperties(
    @Positive int maxComparisons,
    @Positive int maxInferences,
    @NotNull @DurationMin(millis = 1) Duration firstTokenTimeout,
    @NotNull @DurationMin(millis = 1) Duration reasoningFirstTokenTimeout,
    @NotNull @DurationMin(millis = 1) Duration modelTimeout,
    @NotNull @DurationMin(millis = 1) Duration judgeTimeout,
    @NotNull @DurationMin(millis = 1) Duration streamTimeout) {
  public static final Duration DELIVERY_GRACE = Duration.ofSeconds(1);

  public ExecutionProperties {
    if (firstTokenTimeout.compareTo(modelTimeout) > 0
        || reasoningFirstTokenTimeout.compareTo(modelTimeout) > 0) {
      throw new IllegalArgumentException("First token timeout exceeds model timeout.");
    }
    if (modelTimeout.plus(judgeTimeout).plus(DELIVERY_GRACE).compareTo(streamTimeout) >= 0) {
      throw new IllegalArgumentException(
          "MVC timeout must exceed the model and evaluator deadlines plus one second for delivery.");
    }
  }

  /**
   * Reasoning models think before writing visible text, so they get a longer first-token wait. TTFT
   * is still measured to the first visible text.
   */
  public Duration firstTokenTimeout(boolean reasoning) {
    return reasoning ? reasoningFirstTokenTimeout : firstTokenTimeout;
  }
}
