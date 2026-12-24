package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.playground.config.ExecutionProperties;
import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.model.Answer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

@Timeout(8)
class InferenceExecutorTest {
  private static final Duration LONG = Duration.ofSeconds(5);
  private static final Duration SHORT = Duration.ofMillis(300);
  private final SimpleAsyncTaskExecutor threads = new SimpleAsyncTaskExecutor();

  @BeforeEach
  void start() {
    threads.setVirtualThreads(true);
  }

  @AfterEach
  void stop() {
    threads.close();
  }

  private InferenceExecutor executor(Duration first, Duration model, Duration judge) {
    return new InferenceExecutor(
        threads, new ExecutionProperties(1, 1, first, model, model, judge, Duration.ofSeconds(20)));
  }

  @Test
  void streamsOnADistinctVirtualThread() throws Exception {
    var inference = executor(LONG, LONG, LONG);
    var supervisor = new AtomicReference<Thread>();
    var worker = new AtomicReference<Thread>();
    var chunks = new CopyOnWriteArrayList<String>();
    var task =
        threads.submit(
            () -> {
              supervisor.set(Thread.currentThread());
              return inference.generate(
                  false,
                  send -> {
                    worker.set(Thread.currentThread());
                    send.accept("hello");
                    send.accept(" world");
                    return new Answer("hello world", null);
                  },
                  chunks::add);
            });
    assertEquals("hello world", task.get(2, TimeUnit.SECONDS).text());
    assertEquals(List.of("hello", " world"), chunks);
    assertTrue(supervisor.get().isVirtual());
    assertTrue(worker.get().isVirtual());
    assertNotSame(supervisor.get(), worker.get());
  }

  @Test
  void capacityFailureWakesSupervisorBeforeFirstTokenDeadline() throws Exception {
    var inference = executor(LONG, LONG, LONG);
    var started = new CountDownLatch(1);
    var finish = new CountDownLatch(1);
    var occupying =
        threads.submit(
            () ->
                inference.evaluate(
                    () -> {
                      started.countDown();
                      finish.await();
                      return "done";
                    }));
    try {
      assertTrue(started.await(2, TimeUnit.SECONDS));
      var rejected =
          threads.submit(
              () -> inference.generate(false, send -> fail("Over capacity"), part -> {}));
      var failure = assertThrows(ExecutionException.class, () -> rejected.get(2, TimeUnit.SECONDS));
      assertEquals("BUSY", assertInstanceOf(InferenceException.class, failure.getCause()).code());
    } finally {
      finish.countDown();
    }
    assertEquals("done", occupying.get(2, TimeUnit.SECONDS));
    assertEquals("available", inference.evaluate(() -> "available"));
  }

  @Test
  void earlyProviderErrorPreservesItsCodeAndReleasesCapacity() {
    var inference = executor(LONG, LONG, LONG);
    var denied = new InferenceException(InferenceError.ACCESS, "denied");
    assertSame(
        denied,
        assertThrows(
            InferenceException.class,
            () ->
                inference.generate(
                    false,
                    send -> {
                      throw denied;
                    },
                    part -> {})));
    assertEquals("available", inference.evaluate(() -> "available"));
  }

  @Test
  void reasoningModelOutlastsTheStandardFirstTokenDeadline() throws Exception {
    var inference =
        new InferenceExecutor(
            threads,
            new ExecutionProperties(1, 1, SHORT, LONG, LONG, LONG, Duration.ofSeconds(20)));
    var release = new CountDownLatch(1);
    var task =
        threads.submit(
            () ->
                inference.generate(
                    true,
                    send -> {
                      awaitQuietly(release);
                      send.accept("thought first");
                      return new Answer("thought first", null);
                    },
                    part -> {}));
    // Still waiting after twice the standard deadline, because reasoning models get longer.
    assertThrows(
        TimeoutException.class, () -> task.get(SHORT.toMillis() * 2, TimeUnit.MILLISECONDS));
    release.countDown();
    assertEquals("thought first", task.get(2, TimeUnit.SECONDS).text());
  }

  @Test
  void standardModelStillFailsAtTheStandardFirstTokenDeadline() {
    var inference =
        new InferenceExecutor(
            threads,
            new ExecutionProperties(1, 1, SHORT, LONG, LONG, LONG, Duration.ofSeconds(20)));
    var interrupted = new CountDownLatch(1);
    var error =
        assertThrows(
            InferenceException.class,
            () ->
                inference.generate(false, send -> blockUntilInterrupted(interrupted), part -> {}));
    assertTrue(error.getMessage().contains("first token"));
  }

  private static void awaitQuietly(CountDownLatch latch) {
    try {
      if (!latch.await(4, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test did not release the worker");
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  @Test
  void whitespaceDoesNotSatisfyFirstTokenDeadline() throws Exception {
    var inference = executor(SHORT, LONG, LONG);
    var interrupted = new CountDownLatch(1);
    var error =
        assertThrows(
            InferenceException.class,
            () ->
                inference.generate(
                    false,
                    send -> {
                      send.accept(" ");
                      return blockUntilInterrupted(interrupted);
                    },
                    part -> {}));
    assertEquals("MODEL_TIMEOUT", error.code());
    assertTrue(error.getMessage().contains("first token"));
    assertTrue(interrupted.await(2, TimeUnit.SECONDS));
  }

  @Test
  void totalDeadlineCancelsAfterFirstTokenAndIgnoresLateOutput() throws Exception {
    var inference = executor(SHORT, SHORT, LONG);
    var interrupted = new CountDownLatch(1);
    var finish = new CountDownLatch(1);
    var lateAttempted = new CountDownLatch(1);
    var chunks = new CopyOnWriteArrayList<String>();
    try {
      var error =
          assertThrows(
              InferenceException.class,
              () ->
                  inference.generate(
                      false,
                      send -> {
                        send.accept("first");
                        blockUntilInterrupted(interrupted);
                        send.accept("late");
                        lateAttempted.countDown();
                        // Simulate a provider still unwinding after cancellation.
                        try {
                          finish.await();
                        } catch (InterruptedException ex) {
                          Thread.currentThread().interrupt();
                        }
                        return new Answer("ignored", null);
                      },
                      chunks::add));
      assertEquals("MODEL_TIMEOUT", error.code());
      assertTrue(lateAttempted.await(2, TimeUnit.SECONDS));
      assertEquals(List.of("first"), chunks);
      assertEquals(
          "BUSY",
          assertThrows(InferenceException.class, () -> inference.evaluate(() -> "unexpected"))
              .code());
    } finally {
      finish.countDown();
    }
  }

  @Test
  void evaluatorUsesItsOwnDeadline() throws Exception {
    var inference = executor(LONG, LONG, SHORT);
    var interrupted = new CountDownLatch(1);
    var result = threads.submit(() -> inference.evaluate(() -> blockUntilInterrupted(interrupted)));
    var failure = assertThrows(ExecutionException.class, () -> result.get(2, TimeUnit.SECONDS));
    assertEquals(
        "MODEL_TIMEOUT", assertInstanceOf(InferenceException.class, failure.getCause()).code());
    assertTrue(interrupted.await(2, TimeUnit.SECONDS));
  }

  private static Answer blockUntilInterrupted(CountDownLatch interrupted) {
    try {
      new CountDownLatch(1).await();
    } catch (InterruptedException expected) {
      interrupted.countDown();
    }
    return new Answer("ignored", null);
  }

  @Test
  void timeoutCannotOvertakeAnInFlightToken() throws Exception {
    var inference = executor(SHORT, SHORT, LONG);
    var events = new CopyOnWriteArrayList<String>();
    var interrupted = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var task =
        threads.submit(
            () -> {
              try {
                inference.generate(
                    false,
                    send -> {
                      send.accept("chunk");
                      return new Answer("chunk", null);
                    },
                    part -> {
                      blockUntilInterrupted(interrupted);
                      try {
                        release.await(3, TimeUnit.SECONDS);
                      } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                      }
                      events.add(part);
                    });
              } catch (InferenceException failure) {
                events.add(failure.code());
              }
            });
    try {
      assertTrue(interrupted.await(2, TimeUnit.SECONDS));
      assertThrows(TimeoutException.class, () -> task.get(100, TimeUnit.MILLISECONDS));
    } finally {
      release.countDown();
    }
    task.get(2, TimeUnit.SECONDS);
    assertEquals(List.of("chunk", "MODEL_TIMEOUT"), events);
  }

  @Test
  void interruptionPreservesSupervisorFlagAndCancelsWorker() throws Exception {
    var inference = executor(LONG, LONG, LONG);
    var started = new CountDownLatch(1);
    var cancelled = new CountDownLatch(1);
    var supervisor = new AtomicReference<Thread>();
    var result =
        threads.submit(
            () -> {
              supervisor.set(Thread.currentThread());
              var failure =
                  assertThrows(
                      InferenceException.class,
                      () ->
                          inference.generate(
                              false,
                              send -> {
                                started.countDown();
                                return blockUntilInterrupted(cancelled);
                              },
                              part -> {}));
              assertTrue(Thread.currentThread().isInterrupted());
              return failure.code();
            });
    assertTrue(started.await(2, TimeUnit.SECONDS));
    supervisor.get().interrupt();
    assertEquals("INTERRUPTED", result.get(2, TimeUnit.SECONDS));
    assertTrue(cancelled.await(2, TimeUnit.SECONDS));
  }
}
