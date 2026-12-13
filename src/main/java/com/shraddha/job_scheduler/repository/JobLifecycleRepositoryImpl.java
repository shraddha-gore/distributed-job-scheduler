package com.shraddha.job_scheduler.repository;

import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.entity.JobStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RequiredArgsConstructor
public class JobLifecycleRepositoryImpl implements JobLifecycleRepository {
    private final EntityManager entityManager;

    private static final String SELECT_DUE_JOBS_FOR_CLAIM_SQL = """
            SELECT *
            FROM jobs
            WHERE status = 'PENDING'
                AND next_run_at <= :now
            ORDER BY next_run_at ASC
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """;
    private static final String RELEASE_CLAIMED_JOB_SQL = """
            UPDATE jobs
            SET status = 'PENDING',
                worker_id = NULL,
                lease_expires_at = NULL
            WHERE id = :jobId
                AND status = 'CLAIMED'
                AND worker_id = :workerId
                AND fencing_token = :fencingToken
            """;
    private static final String START_JOB_EXECUTION_SQL = """
            UPDATE jobs
            SET status = 'RUNNING',
                attempt_count = attempt_count + 1
            WHERE id = :jobId
                AND status = 'CLAIMED'
                AND worker_id = :workerId
                AND fencing_token = :fencingToken
                AND lease_expires_at > :now
                AND attempt_count < max_attempts
            """;
    private static final String MARK_JOB_AS_SUCCEEDED_SQL = """
            UPDATE jobs
            SET status = 'SUCCEEDED',
                worker_id = NULL,
                lease_expires_at = NULL
            WHERE id = :jobId
                AND status = 'RUNNING'
                AND worker_id = :workerId
                AND fencing_token = :fencingToken
            """;
    private static final String HANDLE_JOB_FAILURE_SQL = """
            UPDATE jobs
            SET status = CASE
                WHEN attempt_count < max_attempts THEN 'PENDING'
                ELSE 'FAILED'
            END,
            next_run_at = CASE
                WHEN attempt_count < max_attempts THEN :nextRunAt
                ELSE next_run_at
            END,
            last_error = :lastError,
            worker_id = NULL,
            lease_expires_at = NULL,
            last_heartbeat_at = NULL
            WHERE id = :jobId
                AND status = 'RUNNING'
                AND worker_id = :workerId
                AND fencing_token = :fencingToken
            """;

    @Override
    @Transactional
    public List<Job> claimDueJobs(UUID workerId, Instant now, Instant leaseExpiresAt, int batchSize) {
        Query query = entityManager.createNativeQuery(SELECT_DUE_JOBS_FOR_CLAIM_SQL, Job.class);

        query.setParameter("now", now);
        query.setParameter("batchSize", batchSize);

        List<Job> jobs = query.getResultList()
                .stream()
                .map(Job.class::cast)
                .toList();

        for (Job job : jobs) {
            job.setStatus(JobStatus.CLAIMED);
            job.setWorkerId(workerId);
            job.setLeaseExpiresAt(leaseExpiresAt);
            job.setFencingToken(job.getFencingToken() + 1);
        }

        return jobs;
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
    public boolean startJobExecution(UUID jobId, UUID workerId, long fencingToken, Instant now) {
        Query query = entityManager.createNativeQuery(START_JOB_EXECUTION_SQL);

        query.setParameter("jobId", jobId);
        query.setParameter("workerId", workerId);
        query.setParameter("fencingToken", fencingToken);
        query.setParameter("now", now);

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
    public boolean handleJobFailure(UUID jobId, UUID workerId, long fencingToken, Instant nextRunAt, String lastError) {
        Query query = entityManager.createNativeQuery(HANDLE_JOB_FAILURE_SQL);

        query.setParameter("nextRunAt", nextRunAt);
        query.setParameter("lastError", lastError);
        query.setParameter("jobId", jobId);
        query.setParameter("workerId", workerId);
        query.setParameter("fencingToken", fencingToken);

        int updatedRows = query.executeUpdate();

        return updatedRows == 1;
    }
}
