package com.playground.controller;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.core.task.AsyncTaskExecutor;

/**
 * Sends an SSE comment while a comparison is quiet, such as during evaluation or model reasoning.
 * Proxies and load balancers can close idle streams before the model and judge deadlines.
 */
final class SseHeartbeat implements AutoCloseable {
  static final Duration INTERVAL = Duration.ofSeconds(15);

  private volatile boolean open = true;
  private final Future<?> task;

  SseHeartbeat(AsyncTaskExecutor executor, Duration interval, Runnable ping) {
    Future<?> started;
    try {
      started = executor.submit(() -> beat(interval, ping));
    } catch (RejectedExecutionException rejected) {
      // The comparison still runs. It only loses protection against idle proxy timeouts.
      started = CompletableFuture.completedFuture(null);
    }
    task = started;
  }

  private void beat(Duration interval, Runnable ping) {
    try {
      while (open) {
        Thread.sleep(interval);
        if (open) {
          ping.run();
        }
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    } catch (RuntimeException streamClosed) {
      // The comparison's own writes report transport failures. A heartbeat only stops.
    }
  }

  /**
   * Stops future pings without interrupting one already writing, so a write is never cut short. The
   * sleeping thread exits at its next wake-up.
   */
  @Override
  public void close() {
    open = false;
  }

  Future<?> task() {
    return task;
  }
}
