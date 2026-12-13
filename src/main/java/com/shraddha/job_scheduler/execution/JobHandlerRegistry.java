package com.shraddha.job_scheduler.execution;

import com.shraddha.job_scheduler.entity.JobType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class JobHandlerRegistry {
    private final Map<JobType, JobHandler> handlers;

    public JobHandlerRegistry(List<JobHandler> jobHandlers) {
        this.handlers = jobHandlers.stream().collect(Collectors.toMap(JobHandler::getJobType, Function.identity()));
    }

    public JobHandler getHandler(JobType jobType) {
        JobHandler handler = handlers.get(jobType);

        if (handler == null) {
            throw new IllegalArgumentException("Handler not found for jobType: " + jobType);
        }

        return handler;
    }
}
