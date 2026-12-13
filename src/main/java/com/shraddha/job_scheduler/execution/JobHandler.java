package com.shraddha.job_scheduler.execution;

import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.entity.JobType;

public interface JobHandler {
    JobType getJobType();

    void execute(Job job);
}
