package com.playground.model;

import java.util.HashSet;
import java.util.List;

public record ModelCatalog(List<Model> models) {
  public ModelCatalog {
    models = List.copyOf(models);
    var ids = new HashSet<String>();
    for (var model : models) {
      if (!ids.add(model.id())) {
        throw new IllegalArgumentException("Duplicate model ID " + model.id());
      }
    }
    if (models.size() < 2) {
      throw new IllegalArgumentException("At least two models are required.");
    }
  }
}
