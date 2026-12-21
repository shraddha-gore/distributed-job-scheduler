package com.shraddha.job_scheduler.service;

import com.shraddha.job_scheduler.config.SchedulerProperties;
import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.entity.JobStatus;
import com.shraddha.job_scheduler.execution.ActiveJobRegistry;
import com.shraddha.job_scheduler.execution.ActiveJobRegistry.ActiveJob;
import com.shraddha.job_scheduler.execution.RetryDelayCalculator;
import com.shraddha.job_scheduler.repository.JobRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobLifecycleService {
  private static final int MAX_ERROR_LENGTH = 2000;

  private final JobRepository jobRepository;
  private final RetryDelayCalculator retryDelayCalculator;
  private final ActiveJobRegistry activeJobRegistry;
  private final SchedulerProperties schedulerProperties;

  @Scheduled(fixedDelayString = "${scheduler.heartbeat.interval}")
  public void renewActiveJobLeases() {
    List<ActiveJob> activeJobs = activeJobRegistry.getActiveJobs();

    if (activeJobs.isEmpty()) {
      return;
    }

    Duration leaseDuration = schedulerProperties.getLeaseDuration();

    for (ActiveJob activeJob : activeJobs) {
      UUID jobId = activeJob.jobId();
      UUID workerId = activeJob.workerId();
      long fencingToken = activeJob.fencingToken();

      try {
        boolean renewed = jobRepository.renewJobLease(jobId, workerId, fencingToken, leaseDuration);

        if (!renewed) {
          activeJobRegistry.unregisterIfMatching(jobId, workerId, fencingToken);
          log.warn(
              "Could not renew job lease because job state or ownership did not match. Job ID: {}",
              jobId);
        }
      } catch (DataAccessException exception) {
        log.error("Database error while renewing job lease. Job ID: {}", jobId, exception);
      }
    }
  }

  @Scheduled(fixedDelayString = "${scheduler.recovery.interval}")
  @Transactional
  public void recoverExpiredJobs() {
    int batchSize = schedulerProperties.getRecovery().getBatchSize();
    List<Job> expiredJobs = jobRepository.findExpiredJobsForRecovery(batchSize);

    if (expiredJobs.isEmpty()) {
      return;
    }

    int recoveredClaimedJobs = 0;
    int retriedRunningJobs = 0;
    int permanentlyFailedJobs = 0;

    for (Job job : expiredJobs) {
      UUID jobId = job.getId();

      if (job.getStatus() == JobStatus.CLAIMED) {
        boolean recovered = jobRepository.recoverExpiredClaimedJob(jobId);

        if (recovered) {
          recoveredClaimedJobs++;
        }
      } else if (job.getStatus() == JobStatus.RUNNING) {
        boolean retryAvailable = job.getAttemptCount() < job.getMaxAttempts();
        Duration retryDelay = Duration.ZERO;

        if (retryAvailable) {
          retryDelay = retryDelayCalculator.calculateDelay(job.getAttemptCount());
        }

        boolean recovered = jobRepository.recoverExpiredRunningJob(jobId, retryDelay);

        if (recovered) {
          if (retryAvailable) {
            retriedRunningJobs++;
          } else {
            permanentlyFailedJobs++;
          }
        }
      }
    }

    log.info(
        "Expired job recovery completed. CLAIMED recovered: {}, RUNNING scheduled for retry: {}, RUNNING permanently failed: {}",
        recoveredClaimedJobs,
        retriedRunningJobs,
        permanentlyFailedJobs);
  }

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
