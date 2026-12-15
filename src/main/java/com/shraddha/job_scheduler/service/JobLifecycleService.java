package com.shraddha.job_scheduler.service;

import com.shraddha.job_scheduler.execution.RetryDelayCalculator;
import com.shraddha.job_scheduler.repository.JobRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobLifecycleService {
  private static final int MAX_ERROR_LENGTH = 2000;

  private final JobRepository jobRepository;
  private final RetryDelayCalculator retryDelayCalculator;

  public void markJobAsSucceeded(UUID jobId, UUID workerId, long fencingToken) {
    boolean succeeded = jobRepository.markJobAsSucceeded(jobId, workerId, fencingToken);

    if (succeeded) {
      log.info("Job execution completed successfully. Job ID: {}", jobId);
    } else {
      log.warn(
          "Could not mark job as SUCCEEDED because job state or ownership did not match. Job ID: {}",
          jobId);
    }
  }

  public void handleJobFailure(
      UUID jobId,
      UUID workerId,
      long fencingToken,
      int attemptCount,
      int maxAttempts,
      Exception exception) {
    boolean retryAvailable = attemptCount < maxAttempts;
    Instant nextRunAt = null;

    if (retryAvailable) {
      Duration retryDelay = retryDelayCalculator.calculateDelay(attemptCount);
      nextRunAt = Instant.now().plus(retryDelay);
    }

    String lastError = buildLastError(exception);

    boolean updated =
        jobRepository.handleJobFailure(jobId, workerId, fencingToken, nextRunAt, lastError);

    if (!updated) {
      log.warn(
          "Could not update failed job because job state or ownership did not match. Job ID: {}",
          jobId);
      return;
    }

    if (retryAvailable) {
      log.warn(
          "Job execution failed and will be retried. Job ID: {}, attempt: {}, next run at: {}",
          jobId,
          attemptCount,
          nextRunAt,
          exception);
    } else {
      log.error(
          "Job permanently failed after exhausting attempts. Job ID: {}, attempts: {}",
          jobId,
          attemptCount,
          exception);
    }
  }

  private String buildLastError(Exception exception) {
    String message = exception.getMessage();
    String error = exception.getClass().getSimpleName();

    if (message != null && !message.isBlank()) {
      error += ": " + message;
    }

    return error.length() > MAX_ERROR_LENGTH ? error.substring(0, MAX_ERROR_LENGTH) : error;
  }
}
