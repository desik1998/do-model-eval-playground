package com.playground.service;

import com.playground.config.ExecutionProperties;
import com.playground.exception.ApiException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class ComparisonAdmissionService {
  private final AsyncTaskExecutor executor;
  private final Semaphore active;

  public ComparisonAdmissionService(
      @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor,
      ExecutionProperties limits) {
    this.executor = executor;
    active = new Semaphore(limits.maxComparisons());
  }

  public void submit(Runnable comparison) {
    if (!active.tryAcquire()) {
      throw new ApiException(
          HttpStatus.TOO_MANY_REQUESTS, "BUSY", "Too many active comparisons. Retry shortly.");
    }
    try {
      executor.execute(
          () -> {
            try {
              comparison.run();
            } finally {
              active.release();
            }
          });
    } catch (RejectedExecutionException rejected) {
      active.release();
      throw new ApiException(
          HttpStatus.SERVICE_UNAVAILABLE, "BUSY", "Service unavailable. Retry shortly.");
    }
  }
}
