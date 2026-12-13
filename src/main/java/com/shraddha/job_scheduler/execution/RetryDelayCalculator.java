package com.shraddha.job_scheduler.execution;

import com.shraddha.job_scheduler.config.SchedulerProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

@Component
@RequiredArgsConstructor
public class RetryDelayCalculator {
    private final SchedulerProperties schedulerProperties;

    public Duration calculateDelay(int attemptCount) {
        Duration initialDelay = schedulerProperties.getRetry().getInitialDelay();
        Duration maxDelay = schedulerProperties.getRetry().getMaxDelay();

        if (attemptCount < 1) {
            throw new IllegalArgumentException("Attempt count must be at least 1");
        }

        Duration upperBound = initialDelay.compareTo(maxDelay) > 0 ? maxDelay : initialDelay;

        for (int attempt = 1; attempt < attemptCount; attempt++) {
            if (upperBound.compareTo(maxDelay.dividedBy(2)) > 0) {
                upperBound = maxDelay;
                break;
            }

            upperBound = upperBound.multipliedBy(2);
        }

        long upperBoundMillis = upperBound.toMillis();
        long randomDelayMillis = ThreadLocalRandom.current().nextLong(upperBoundMillis + 1);

        return Duration.ofMillis(randomDelayMillis);
    }
}
