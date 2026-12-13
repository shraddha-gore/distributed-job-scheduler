package com.shraddha.job_scheduler.execution;

import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.entity.JobType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class ReportJobHandler implements JobHandler {
    @Override
    public JobType getJobType() {
        return JobType.GENERATE_REPORT;
    }

    @Override
    public void execute(Job job) {
        log.info("Report job execution started. Job ID: {}", job.getId());
    }
}
