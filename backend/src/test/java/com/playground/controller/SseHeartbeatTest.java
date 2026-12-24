package com.playground.controller;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

@Timeout(5)
class SseHeartbeatTest {
  private static final Duration INTERVAL = Duration.ofMillis(20);
  private final SimpleAsyncTaskExecutor threads = new SimpleAsyncTaskExecutor();

  @AfterEach
  void stop() {
    threads.close();
  }

  @Test
  void pingsWhileOpenAndStopsAfterClose() throws Exception {
    var pings = new AtomicInteger();
    var twoPings = new CountDownLatch(2);
    var heartbeat =
        new SseHeartbeat(
            threads,
            INTERVAL,
            () -> {
              pings.incrementAndGet();
              twoPings.countDown();
            });
    assertTrue(twoPings.await(2, TimeUnit.SECONDS));
    heartbeat.close();
    // The task finishes, so no further pings can be written after the stream completes.
    heartbeat.task().get(2, TimeUnit.SECONDS);
    assertTrue(pings.get() >= 2);
  }

  @Test
  void writeFailureEndsTheHeartbeatQuietly() throws Exception {
    var heartbeat =
        new SseHeartbeat(
            threads,
            INTERVAL,
            () -> {
              throw new IllegalStateException("stream closed");
            });
    heartbeat.task().get(2, TimeUnit.SECONDS);
    heartbeat.close();
  }
}
