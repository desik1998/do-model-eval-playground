package com.playground.exception;

import com.playground.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ErrorResponse> malformed() {
    return ResponseEntity.badRequest()
        .body(new ErrorResponse("INVALID_JSON", "Check the request body and field types."));
  }

  @ExceptionHandler(InvalidComparisonException.class)
  public ResponseEntity<ErrorResponse> invalidComparison(InvalidComparisonException error) {
    return ResponseEntity.unprocessableEntity()
        .body(new ErrorResponse("INVALID_COMPARISON", error.getMessage()));
  }

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<ErrorResponse> apiError(ApiException error) {
    return ResponseEntity.status(error.status())
        .body(new ErrorResponse(error.code(), error.getMessage()));
  }

  @ExceptionHandler(RuntimeException.class)
  public ResponseEntity<ErrorResponse> unexpected(
      RuntimeException error, HttpServletResponse response) {
    // A committed stream can no longer be replaced by an HTTP error document.
    if (response.isCommitted() || error instanceof org.springframework.web.ErrorResponse) {
      throw error;
    }
    org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class)
        .atError()
        .addKeyValue("causeType", error.getClass().getSimpleName())
        .log("Request failed");
    return ResponseEntity.internalServerError()
        .body(new ErrorResponse("INTERNAL_ERROR", "Could not complete the request."));
  }
}
