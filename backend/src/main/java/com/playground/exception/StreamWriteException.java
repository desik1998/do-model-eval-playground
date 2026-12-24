package com.playground.exception;

public final class StreamWriteException extends RuntimeException {
  public StreamWriteException(Throwable cause) {
    super("Unable to deliver comparison events.", cause);
  }
}
