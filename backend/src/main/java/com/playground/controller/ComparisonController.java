package com.playground.controller;

import com.playground.dto.request.ComparisonRequest;
import com.playground.exception.InvalidComparisonException;
import com.playground.exception.StreamWriteException;
import com.playground.service.ComparisonAdmissionService;
import com.playground.service.ComparisonService;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/comparisons")
public class ComparisonController {
  private final ComparisonService service;
  private final ComparisonAdmissionService admission;
  private final AsyncTaskExecutor executor;

  public ComparisonController(
      ComparisonService service,
      ComparisonAdmissionService admission,
      @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor) {
    this.service = service;
    this.admission = admission;
    this.executor = executor;
  }

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<SseEmitter> compare(
      @Valid @RequestBody ComparisonRequest request, BindingResult validation) {
    if (validation.hasErrors()) {
      throw new InvalidComparisonException(
          validation.getAllErrors().getFirst().getDefaultMessage());
    }
    var comparison = request.toComparison();
    var previous = service.prepare(comparison);
    var emitter = new SseEmitter();
    admission.submit(
        () -> {
          try (var heartbeat =
              new SseHeartbeat(executor, SseHeartbeat.INTERVAL, () -> ping(emitter))) {
            service.run(comparison, previous, (event, payload) -> send(emitter, event, payload));
            heartbeat.close();
            emitter.complete();
          } catch (RuntimeException failure) {
            emitter.completeWithError(failure);
          }
        });
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_EVENT_STREAM)
        .header("Cache-Control", "no-store, no-transform")
        .header("X-Accel-Buffering", "no")
        .body(emitter);
  }

  private static void ping(SseEmitter emitter) {
    try {
      emitter.send(SseEmitter.event().comment("keep-alive"));
    } catch (IOException | IllegalStateException failure) {
      throw new StreamWriteException(failure);
    }
  }

  private void send(SseEmitter emitter, String event, Object payload) {
    try {
      emitter.send(SseEmitter.event().name(event).data(payload, MediaType.APPLICATION_JSON));
    } catch (IOException | IllegalStateException failure) {
      throw new StreamWriteException(failure);
    }
  }
}
