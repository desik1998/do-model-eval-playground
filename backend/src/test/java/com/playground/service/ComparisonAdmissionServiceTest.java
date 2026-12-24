package com.playground.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.playground.config.ExecutionProperties;
import com.playground.exception.ApiException;
import java.time.Duration;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.AsyncTaskExecutor;

class ComparisonAdmissionServiceTest {
  @Test
  void executorRejectionReleasesPermit() {
    var reject = new AtomicBoolean(true);
    AsyncTaskExecutor executor =
        task -> {
          if (reject.getAndSet(false)) {
            throw new RejectedExecutionException();
          }
          task.run();
        };
    var service = admission(executor);
    assertEquals(
        503,
        assertThrows(ApiException.class, () -> service.submit(() -> fail("rejected")))
            .status()
            .value());
    var ran = new AtomicBoolean();
    service.submit(() -> ran.set(true));
    assertTrue(ran.get());
  }

  @Test
  void rejectsOnlyWhileAllSlotsAreOccupied() {
    var service = admission(Runnable::run);
    service.submit(
        () ->
            assertEquals(
                429,
                assertThrows(ApiException.class, () -> service.submit(() -> fail("busy")))
                    .status()
                    .value()));
    service.submit(() -> {});
  }

  private ComparisonAdmissionService admission(AsyncTaskExecutor executor) {
    var second = Duration.ofSeconds(1);
    return new ComparisonAdmissionService(
        executor,
        new ExecutionProperties(1, 1, second, second, second, second, Duration.ofSeconds(10)));
  }
}
