package com.playground.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DigitalOceanClientConfigTest {
  private final ExecutionProperties limits =
      new ExecutionProperties(
          8,
          32,
          Duration.ofSeconds(20),
          Duration.ofSeconds(120),
          Duration.ofSeconds(300),
          Duration.ofSeconds(240),
          Duration.ofSeconds(620));

  @Test
  void readTimeoutShorterThanTheModelDeadlineFailsStartup() {
    assertThrows(
        IllegalStateException.class,
        () -> DigitalOceanClientConfig.requireReadTimeoutCovers(Duration.ofSeconds(120), limits));
  }

  @Test
  void readTimeoutCoveringTheLongestDeadlineIsAccepted() {
    assertDoesNotThrow(
        () -> DigitalOceanClientConfig.requireReadTimeoutCovers(Duration.ofSeconds(300), limits));
  }
}
