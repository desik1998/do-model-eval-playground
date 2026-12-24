package com.playground.exception;

public class InvalidComparisonException extends IllegalArgumentException {
  public InvalidComparisonException(String message) {
    super(message);
  }
}
