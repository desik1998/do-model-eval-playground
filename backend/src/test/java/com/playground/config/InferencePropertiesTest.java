package com.playground.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.playground.config.InferenceProperties.Mode;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class InferencePropertiesTest {
  private static final Duration CONNECT = Duration.ofSeconds(5);
  private static final Duration READ = Duration.ofSeconds(120);

  @Test
  void mockWorksWithoutCredentials() {
    assertFalse(new InferenceProperties(Mode.MOCK, "", CONNECT, READ).live());
  }

  @Test
  void rejectsMissingMode() {
    assertThrows(
        IllegalStateException.class, () -> new InferenceProperties(null, "", CONNECT, READ));
  }

  @Test
  void liveRequiresProviderKey() {
    assertThrows(
        IllegalStateException.class, () -> new InferenceProperties(Mode.LIVE, " ", CONNECT, READ));
  }

  @Test
  void rejectsInvalidTimeouts() {
    assertThrows(
        IllegalStateException.class,
        () -> new InferenceProperties(Mode.MOCK, "", Duration.ZERO, READ));
    assertThrows(
        IllegalStateException.class,
        () -> new InferenceProperties(Mode.MOCK, "", CONNECT, READ.negated()));
  }

  @Test
  void diagnosticsExcludeProviderKey() {
    var settings = new InferenceProperties(Mode.LIVE, "fixture-key", CONNECT, READ);
    assertFalse(settings.toString().contains("fixture-key"));
  }
}
