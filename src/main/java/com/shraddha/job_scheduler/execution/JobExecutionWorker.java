package com.shraddha.job_scheduler.execution;

import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.repository.JobRepository;
import com.shraddha.job_scheduler.service.JobLifecycleService;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class JobExecutionWorker {
  private final JobRepository jobRepository;
  private final JobHandlerRegistry jobHandlerRegistry;
  private final JobLifecycleService jobLifecycleService;
  private final ActiveJobRegistry activeJobRegistry;

  public void executeJob(UUID jobId, UUID workerId, long fencingToken) {
    boolean executionStarted =
        jobRepository.startJobExecution(jobId, workerId, fencingToken, Instant.now());

    if (!executionStarted) {
      log.warn(
          "Job execution could not start because job state, ownership, lease, or retry eligibility did not match. Job ID: {}",
          jobId);
      return;
    }

    activeJobRegistry.register(jobId, workerId, fencingToken);

    try {
      Job job;

      try {
        job =
            jobRepository
                .findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Job not found. Job ID: " + jobId));
      } catch (Exception exception) {
        log.error("Failed to load job after execution started. Job ID: {}", jobId, exception);
        throw exception;
      }

      log.info("Job execution started. Job ID: {}", jobId);

      try {
        JobHandler jobHandler = jobHandlerRegistry.getHandler(job.getJobType());
        jobHandler.execute(job);
      } catch (Exception exception) {
        log.error("Job execution failed. Job ID: {}", jobId, exception);
        jobLifecycleService.handleJobFailure(
            jobId, workerId, fencingToken, job.getAttemptCount(), job.getMaxAttempts(), exception);
        return;
      }

      jobLifecycleService.markJobAsSucceeded(jobId, workerId, fencingToken);
    } finally {
      activeJobRegistry.unregisterIfMatching(jobId, workerId, fencingToken);
    }
  }
}
