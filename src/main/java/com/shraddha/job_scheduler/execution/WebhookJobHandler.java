package com.shraddha.job_scheduler.execution;

import com.shraddha.job_scheduler.entity.Job;
import com.shraddha.job_scheduler.entity.JobType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class WebhookJobHandler implements JobHandler {
    @Override
    public JobType getJobType() {
        return JobType.WEBHOOK_DELIVERY;
    }

    @Override
    public void execute(Job job) {
        log.info("Webhook job execution started. Job ID: {}", job.getId());
    }
}
