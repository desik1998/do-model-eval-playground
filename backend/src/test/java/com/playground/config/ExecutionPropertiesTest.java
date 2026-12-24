package com.playground.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class ExecutionPropertiesTest {
  private static ExecutionProperties limits(
      int firstSeconds, int reasoningSeconds, int modelSeconds, int judgeSeconds, int mvcSeconds) {
    return new ExecutionProperties(
        8,
        32,
        Duration.ofSeconds(firstSeconds),
        Duration.ofSeconds(reasoningSeconds),
        Duration.ofSeconds(modelSeconds),
        Duration.ofSeconds(judgeSeconds),
        Duration.ofSeconds(mvcSeconds));
  }

  @Test
  void firstTokenCannotOutlastGeneration() {
    assertThrows(IllegalArgumentException.class, () -> limits(60, 20, 30, 120, 260));
  }

  @Test
  void reasoningFirstTokenCannotOutlastGeneration() {
    assertThrows(IllegalArgumentException.class, () -> limits(20, 301, 300, 300, 620));
  }

  @Test
  void streamMustAllowEvaluationAndDelivery() {
    assertThrows(IllegalArgumentException.class, () -> limits(30, 30, 180, 120, 260));
    assertThrows(IllegalArgumentException.class, () -> limits(20, 120, 300, 300, 601));
  }

  @Test
  void defaultsFitAndSelectTheFirstTokenDeadlineByModelType() {
    var defaults = limits(20, 120, 300, 300, 620);
    assertEquals(Duration.ofSeconds(20), defaults.firstTokenTimeout(false));
    assertEquals(Duration.ofSeconds(120), defaults.firstTokenTimeout(true));
  }
}
