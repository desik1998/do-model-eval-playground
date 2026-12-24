package com.playground.model;

public record Choice(String modelId, Params parameters, Result previousResult) {
  public Params settings() {
    return parameters == null ? new Params(null, null, null, null, null) : parameters;
  }
}
