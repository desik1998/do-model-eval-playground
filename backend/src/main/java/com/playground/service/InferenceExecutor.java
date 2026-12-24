package com.playground.service;

import com.playground.config.ExecutionProperties;
import com.playground.exception.InferenceError;
import com.playground.exception.InferenceException;
import com.playground.exception.StreamWriteException;
import com.playground.model.Answer;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.stereotype.Component;

@Component
public class InferenceExecutor {

  private final AsyncTaskExecutor executor;
  private final ExecutionProperties limits;
  private final Semaphore inferencePermits;

  public InferenceExecutor(
      @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor,
      ExecutionProperties limits) {
    this.executor = executor;
    this.limits = limits;
    inferencePermits = new Semaphore(limits.maxInferences());
  }

  public Answer generate(
      boolean reasoning, Function<Consumer<String>, Answer> generate, Consumer<String> onToken) {
    var stream = new TokenStream(onToken, limits.firstTokenTimeout(reasoning));
    return supervise(() -> generate.apply(stream), limits.modelTimeout(), stream);
  }

  private static final class TokenStream implements Consumer<String> {
    private final Consumer<String> downstream;
    private final CountDownLatch firstOrFinished = new CountDownLatch(1);
    private final ReentrantLock delivery = new ReentrantLock();
    private final Duration firstTokenTimeout;
    private volatile boolean open = true;

    TokenStream(Consumer<String> downstream, Duration firstTokenTimeout) {
      this.downstream = downstream;
      this.firstTokenTimeout = firstTokenTimeout;
    }

    @Override
    public void accept(String part) {
      if (!part.isBlank()) {
        firstOrFinished.countDown();
      }
      delivery.lock();
      try {
        if (open) {
          downstream.accept(part);
        }
      } finally {
        delivery.unlock();
      }
    }

    // Only drain a callback already in progress. A stalled transport must not hold the supervisor
    // forever.
    void awaitDelivery() {
      try {
        if (!delivery.tryLock()
            && !delivery.tryLock(
                ExecutionProperties.DELIVERY_GRACE.toMillis(), TimeUnit.MILLISECONDS)) {
          throw new StreamWriteException(new TimeoutException("Stream write stalled"));
        }
        delivery.unlock();
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
        throw new StreamWriteException(interrupted);
      }
    }
  }

  public <T> T evaluate(Callable<T> evaluation) {
    return supervise(evaluation, limits.judgeTimeout(), null);
  }

  private <T> T supervise(Callable<T> work, Duration timeout, TokenStream stream) {
    long start = System.nanoTime();
    long deadline = start + timeout.toNanos();
    Future<T> task = submit(work, stream);
    try {
      if (stream != null) {
        long firstDeadline =
            start + Math.min(timeout.toNanos(), stream.firstTokenTimeout.toNanos());
        if (!stream.firstOrFinished.await(remaining(firstDeadline), TimeUnit.NANOSECONDS)) {
          throw new InferenceException(
              InferenceError.MODEL_TIMEOUT,
              "Timed out waiting for the first token. Retry when ready.");
        }
      }
      return task.get(remaining(deadline), TimeUnit.NANOSECONDS);
    } catch (TimeoutException e) {
      throw new InferenceException(
          InferenceError.MODEL_TIMEOUT, "Request timed out. Retry when ready.");
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new InferenceException(InferenceError.INTERRUPTED, "Request interrupted.");
    } catch (ExecutionException e) {
      if (e.getCause() instanceof StreamWriteException transport) {
        throw transport;
      }
      if (e.getCause() instanceof InferenceException failure) {
        throw failure;
      }
      if (e.getCause() instanceof Error fatal) {
        throw fatal;
      }
      throw new InferenceException(
          InferenceError.INFERENCE, "Inference failed. Check the model or settings.", e.getCause());
    } finally {
      if (stream != null) {
        stream.open = false;
      }
      if (!task.isDone()) {
        task.cancel(true);
      }
      if (stream != null) {
        stream.awaitDelivery();
      }
    }
  }

  private static long remaining(long deadline) {
    return Math.max(0, deadline - System.nanoTime());
  }

  private <T> Future<T> submit(Callable<T> work, TokenStream stream) {
    try {
      return executor.submit(
          () -> {
            try {
              return withPermit(work);
            } finally {
              // Failures before the first token (including BUSY) must wake the supervisor.
              if (stream != null) {
                stream.firstOrFinished.countDown();
              }
            }
          });
    } catch (RejectedExecutionException rejected) {
      throw new InferenceException(InferenceError.BUSY, "At capacity. Retry shortly.", rejected);
    }
  }

  private <T> T withPermit(Callable<T> work) throws Exception {
    if (!inferencePermits.tryAcquire()) {
      throw busy();
    }
    try {
      return work.call();
    } finally {
      // Cancellation can return before a blocking provider call actually stops.
      inferencePermits.release();
    }
  }

  private static InferenceException busy() {
    return new InferenceException(InferenceError.BUSY, "At capacity. Retry shortly.");
  }
}
