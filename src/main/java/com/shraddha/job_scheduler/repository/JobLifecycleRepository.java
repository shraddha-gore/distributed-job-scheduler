package com.shraddha.job_scheduler.repository;

import com.shraddha.job_scheduler.entity.Job;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface JobLifecycleRepository {
  List<Job> claimDueJobs(UUID workerId, Duration leaseDuration, int batchSize);

  boolean releaseClaimedJob(UUID jobId, UUID workerId, long fencingToken);

  boolean startJobExecution(UUID jobId, UUID workerId, long fencingToken, Instant now);

  boolean renewJobLease(UUID jobId, UUID workerId, long fencingToken, Duration leaseDuration);

  List<Job> findExpiredJobsForRecovery(int batchSize);

  boolean recoverExpiredClaimedJob(UUID jobId);

  boolean recoverExpiredRunningJob(UUID jobId, Duration retryDelay);

  boolean markJobAsSucceeded(UUID jobId, UUID workerId, long fencingToken);

  boolean handleJobFailure(
      UUID jobId, UUID workerId, long fencingToken, Instant nextRunAt, String lastError);
}
