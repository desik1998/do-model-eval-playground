package com.playground.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.math.BigDecimal;

public record Metrics(
    long ttftMs,
    long responseTimeMs,
    @JsonIgnore Integer inputTokens,
    Integer outputTokens,
    BigDecimal estimatedCostUsd) {}
