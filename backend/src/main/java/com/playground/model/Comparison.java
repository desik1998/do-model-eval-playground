package com.playground.model;

import java.util.List;

public record Comparison(String prompt, List<Choice> models, Evaluation evaluation) {
  public Comparison {
    models = List.copyOf(models);
  }

  public boolean evaluate() {
    return models.size() > 1 && evaluation != null && evaluation.enabled();
  }
}
