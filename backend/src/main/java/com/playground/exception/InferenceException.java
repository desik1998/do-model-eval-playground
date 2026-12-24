package com.playground.exception;

public final class InferenceException extends RuntimeException {
  private final InferenceError error;

  public InferenceException(InferenceError error, String message) {
    this(error, message, null);
  }

  public InferenceException(InferenceError error, String message, Throwable cause) {
    super(message, cause);
    this.error = error;
  }

  public String code() {
    return error.name();
  }
}
