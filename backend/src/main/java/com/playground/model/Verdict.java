package com.playground.model;

import java.util.List;

public record Verdict(
    List<String> similarities,
    List<String> differences,
    List<String> contradictions,
    List<Assessment> assessments,
    String qualityWinner,
    String qualityReason,
    String recommended,
    String reason,
    List<Alternative> alternatives) {}
