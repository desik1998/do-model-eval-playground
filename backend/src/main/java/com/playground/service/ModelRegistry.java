package com.playground.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.playground.exception.InvalidComparisonException;
import com.playground.model.Model;
import com.playground.model.ModelCatalog;
import java.io.IOException;
import org.springframework.stereotype.Service;

@Service
public class ModelRegistry {
  private final ModelCatalog catalog;

  public ModelRegistry(ObjectMapper mapper) throws IOException {
    try (var in = getClass().getResourceAsStream("/models.json")) {
      if (in == null) {
        throw new IOException("Missing models.json");
      }
      catalog = mapper.readValue(in, ModelCatalog.class);
      if (catalog == null) {
        throw new IOException("Empty model catalog");
      }
    }
  }

  public ModelCatalog catalog() {
    return catalog;
  }

  public Model get(String id) {
    return catalog.models().stream()
        .filter(model -> model.id().equals(id))
        .findFirst()
        .orElseThrow(() -> new InvalidComparisonException("Select a supported model."));
  }
}
