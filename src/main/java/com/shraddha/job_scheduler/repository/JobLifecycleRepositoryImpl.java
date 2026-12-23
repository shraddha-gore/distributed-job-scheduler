package com.shraddha.job_scheduler.repository;

import com.shraddha.job_scheduler.entity.Job;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
public class JobLifecycleRepositoryImpl implements JobLifecycleRepository {
  private final EntityManager entityManager;

  private static final String CLAIM_DUE_JOBS_SQL =
      """
      WITH due_jobs AS (
          SELECT id
          FROM jobs
          WHERE status = 'PENDING'
            AND next_run_at <= statement_timestamp()
          ORDER BY next_run_at ASC, id ASC
          LIMIT :batchSize
          FOR UPDATE SKIP LOCKED
      ),
      claimed_jobs AS (
          UPDATE jobs AS j
          SET
              status = 'CLAIMED',
              worker_id = :workerId,
              lease_expires_at = statement_timestamp()
                  + (:leaseDurationMillis * INTERVAL '1 millisecond'),
              fencing_token = j.fencing_token + 1,
              claim_attempt_count = j.claim_attempt_count + 1,
              updated_at = statement_timestamp()
          FROM due_jobs AS d
          WHERE j.id = d.id
          RETURNING j.*
      )
      SELECT *
      FROM claimed_jobs;
      """;
  private static final String RELEASE_CLAIMED_JOB_SQL =
      """
      UPDATE jobs
      SET status = 'PENDING',
          worker_id = NULL,
          lease_expires_at = NULL,
          last_heartbeat_at = NULL,
          updated_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'CLAIMED'
          AND worker_id = :workerId
          AND fencing_token = :fencingToken
          AND lease_expires_at > statement_timestamp()
      """;
  private static final String START_JOB_EXECUTION_SQL =
      """
      UPDATE jobs
      SET status = 'RUNNING',
          attempt_count = attempt_count + 1,
          updated_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'CLAIMED'
          AND worker_id = :workerId
          AND fencing_token = :fencingToken
          AND lease_expires_at > statement_timestamp()
          AND attempt_count < max_attempts
      """;
  private static final String RENEW_JOB_LEASE_SQL =
      """
      UPDATE jobs
      SET lease_expires_at = statement_timestamp() + (:leaseDurationMillis * INTERVAL '1 millisecond'),
          last_heartbeat_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'RUNNING'
          AND worker_id = :workerId
          AND fencing_token = :fencingToken
          AND lease_expires_at > statement_timestamp()
      """;
  private static final String FIND_EXPIRED_JOBS_FOR_RECOVERY_SQL =
      """
      SELECT *
      FROM jobs
      WHERE status IN ('CLAIMED', 'RUNNING')
        AND lease_expires_at <= statement_timestamp()
      ORDER BY lease_expires_at ASC, id ASC
      LIMIT :batchSize
      FOR UPDATE SKIP LOCKED
      """;
  private static final String RECOVER_EXPIRED_CLAIMED_JOB_SQL =
      """
      UPDATE jobs
      SET status = 'PENDING',
          worker_id = NULL,
          lease_expires_at = NULL,
          last_heartbeat_at = NULL,
          updated_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'CLAIMED'
          AND lease_expires_at <= statement_timestamp()
      """;
  private static final String RECOVER_EXPIRED_RUNNING_JOB_SQL =
      """
      UPDATE jobs
      SET status = CASE
          WHEN attempt_count < max_attempts THEN 'PENDING'
          ELSE 'FAILED'
          END,
          next_run_at = CASE
          WHEN attempt_count < max_attempts THEN statement_timestamp() + (:retryDelayMillis * INTERVAL '1 millisecond')
          ELSE next_run_at
          END,
          worker_id = NULL,
          lease_expires_at = NULL,
          last_heartbeat_at = NULL,
          updated_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'RUNNING'
          AND lease_expires_at <= statement_timestamp()
      """;
  private static final String MARK_JOB_AS_SUCCEEDED_SQL =
      """
      UPDATE jobs
      SET status = 'SUCCEEDED',
          worker_id = NULL,
          lease_expires_at = NULL,
          last_heartbeat_at = NULL,
          updated_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'RUNNING'
          AND worker_id = :workerId
          AND fencing_token = :fencingToken
          AND lease_expires_at > statement_timestamp()
      """;
  private static final String HANDLE_JOB_FAILURE_SQL =
      """
      UPDATE jobs
      SET status = CASE
          WHEN attempt_count < max_attempts THEN 'PENDING'
          ELSE 'FAILED'
          END,
          next_run_at = CASE
          WHEN attempt_count < max_attempts THEN statement_timestamp() + (:retryDelayMillis * INTERVAL '1 millisecond')
          ELSE next_run_at
          END,
          last_error = :lastError,
          worker_id = NULL,
          lease_expires_at = NULL,
          last_heartbeat_at = NULL,
          updated_at = statement_timestamp()
      WHERE id = :jobId
          AND status = 'RUNNING'
          AND worker_id = :workerId
          AND fencing_token = :fencingToken
          AND lease_expires_at > statement_timestamp()
      """;

  @Override
  @Transactional
  public List<Job> claimDueJobs(UUID workerId, Duration leaseDuration, int batchSize) {
    long leaseDurationMillis = leaseDuration.toMillis();

    Query query = entityManager.createNativeQuery(CLAIM_DUE_JOBS_SQL, Job.class);

    query.setParameter("workerId", workerId);
    query.setParameter("leaseDurationMillis", leaseDurationMillis);
    query.setParameter("batchSize", batchSize);

    return (List<Job>) query.getResultList();
  }

  @Override
  @Transactional
  public boolean releaseClaimedJob(UUID jobId, UUID workerId, long fencingToken) {
    Query query = entityManager.createNativeQuery(RELEASE_CLAIMED_JOB_SQL);

    query.setParameter("jobId", jobId);
    query.setParameter("workerId", workerId);
    query.setParameter("fencingToken", fencingToken);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }

  @Override
  @Transactional
  public boolean startJobExecution(UUID jobId, UUID workerId, long fencingToken) {
    Query query = entityManager.createNativeQuery(START_JOB_EXECUTION_SQL);

    query.setParameter("jobId", jobId);
    query.setParameter("workerId", workerId);
    query.setParameter("fencingToken", fencingToken);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }

  @Override
  @Transactional
  public boolean renewJobLease(
      UUID jobId, UUID workerId, long fencingToken, Duration leaseDuration) {
    long leaseDurationMillis = leaseDuration.toMillis();

    Query query = entityManager.createNativeQuery(RENEW_JOB_LEASE_SQL);

    query.setParameter("leaseDurationMillis", leaseDurationMillis);
    query.setParameter("jobId", jobId);
    query.setParameter("workerId", workerId);
    query.setParameter("fencingToken", fencingToken);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }

  @Override
  @Transactional
  public List<Job> findExpiredJobsForRecovery(int batchSize) {
    Query query = entityManager.createNativeQuery(FIND_EXPIRED_JOBS_FOR_RECOVERY_SQL, Job.class);

    query.setParameter("batchSize", batchSize);

    return (List<Job>) query.getResultList();
  }

  @Override
  @Transactional
  public boolean recoverExpiredClaimedJob(UUID jobId) {
    Query query = entityManager.createNativeQuery(RECOVER_EXPIRED_CLAIMED_JOB_SQL);

    query.setParameter("jobId", jobId);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }

  @Override
  @Transactional
  public boolean recoverExpiredRunningJob(UUID jobId, Duration retryDelay) {
    long retryDelayMillis = retryDelay.toMillis();

    Query query = entityManager.createNativeQuery(RECOVER_EXPIRED_RUNNING_JOB_SQL);

    query.setParameter("retryDelayMillis", retryDelayMillis);
    query.setParameter("jobId", jobId);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }

  @Override
  @Transactional
  public boolean markJobAsSucceeded(UUID jobId, UUID workerId, long fencingToken) {
    Query query = entityManager.createNativeQuery(MARK_JOB_AS_SUCCEEDED_SQL);

    query.setParameter("jobId", jobId);
    query.setParameter("workerId", workerId);
    query.setParameter("fencingToken", fencingToken);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }

  @Override
  @Transactional
  public boolean handleJobFailure(
      UUID jobId, UUID workerId, long fencingToken, Duration retryDelay, String lastError) {
    long retryDelayMillis = retryDelay.toMillis();

    Query query = entityManager.createNativeQuery(HANDLE_JOB_FAILURE_SQL);

    query.setParameter("retryDelayMillis", retryDelayMillis);
    query.setParameter("lastError", lastError);
    query.setParameter("jobId", jobId);
    query.setParameter("workerId", workerId);
    query.setParameter("fencingToken", fencingToken);

    int updatedRows = query.executeUpdate();

    return updatedRows == 1;
  }
}
