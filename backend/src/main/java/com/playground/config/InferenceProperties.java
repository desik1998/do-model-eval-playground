package com.playground.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("inference")
public record InferenceProperties(
    Mode mode, String modelKey, Duration connectTimeout, Duration readTimeout) {
  public enum Mode {
    MOCK,
    LIVE
  }

  public InferenceProperties {
    if (mode == null) {
      throw new IllegalStateException("INFERENCE_MODE must be mock or live.");
    }

    if (connectTimeout == null
        || readTimeout == null
        || !connectTimeout.isPositive()
        || !readTimeout.isPositive()) {
      throw new IllegalStateException("HTTP timeouts must be positive.");
    }
    if (mode == Mode.LIVE && (modelKey == null || modelKey.isBlank())) {
      throw new IllegalStateException("Set MODEL_ACCESS_KEY before enabling live mode.");
    }
  }

  public boolean live() {
    return mode == Mode.LIVE;
  }

  @Override
  public String toString() {
    return "InferenceProperties[mode=" + mode + "]";
  }
}
