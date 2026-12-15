package com.shraddha.job_scheduler.service;

import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.execution.JobExecutionWorker;
import com.shraddha.job_scheduler.repository.JobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobExecutionService {
    private final JobRepository jobRepository;
    private final ThreadPoolTaskExecutor jobTaskExecutor;
    private final JobExecutionWorker jobExecutionWorker;

    public void dispatchJobs(List<Job> jobs) {
        jobs.forEach(job -> {
            log.info("Dispatching job for execution. Job ID: {}", job.getId());

            try {
                jobTaskExecutor.execute(() -> jobExecutionWorker.executeJob(job.getId(), job.getWorkerId(), job.getFencingToken()));
            } catch (TaskRejectedException exception) {
                log.warn("Job execution rejected by executor. Job ID: {}", job.getId());

                try {
                    boolean released = jobRepository.releaseClaimedJob(job.getId(), job.getWorkerId(), job.getFencingToken());

                    if (released) {
                        log.info("Rejected job successfully released. Job ID: {}", job.getId());
                    } else {
                        log.warn("Could not release rejected job because job state or ownership did not match. Job ID: {}", job.getId());
                    }
                } catch (DataAccessException dataAccessException) {
                    log.error("Failed to release rejected job. Job ID: {}", job.getId(), dataAccessException);
                }
            }

        });
    }
}
