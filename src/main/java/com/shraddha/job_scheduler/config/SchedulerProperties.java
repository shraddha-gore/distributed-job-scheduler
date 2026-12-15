package com.shraddha.job_scheduler.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Component
@ConfigurationProperties(prefix = "scheduler")
@Validated
@Getter
@Setter
public class SchedulerProperties {
    @Min(value = 1, message = "Batch size must be greater than 0")
    private int batchSize;

    @NotNull
    private Duration leaseDuration;

    @NotNull
    private Duration fixedDelay;

    @Valid
    @NotNull
    private Execution execution;

    @Valid
    @NotNull
    private Retry retry = new Retry();

    @AssertTrue(message = "Lease duration must be at least 1 second")
    public boolean isLeaseDurationValid() {
        return leaseDuration != null && leaseDuration.compareTo(Duration.ofSeconds(1)) >= 0;
    }

    @AssertTrue(message = "Fixed delay must be at least 1 millisecond")
    public boolean isFixedDelayValid() {
        return fixedDelay != null && fixedDelay.compareTo(Duration.ofMillis(1)) >= 0;
    }

    @Getter
    @Setter
    public static class Execution {
        @Min(value = 1, message = "Core pool size must be greater than 0")
        private int corePoolSize;

        @Min(value = 1, message = "Max pool size must be greater than 0")
        private int maxPoolSize;

        @Min(value = 0, message = "Queue capacity cannot be negative")
        private int queueCapacity;

        @AssertTrue(message = "Max pool size must be greater than or equal to core pool size")
        public boolean isPoolSizeValid() {
            return maxPoolSize >= corePoolSize;
        }
    }

    @Getter
    @Setter
    public static class Retry {
        @NotNull
        private Duration initialDelay = Duration.ofSeconds(30);

        @NotNull
        private Duration maxDelay = Duration.ofMinutes(5);

        @AssertTrue(message = "Retry initial delay must be at least 1 millisecond")
        public boolean isInitialDelayValid() {
            return initialDelay != null && initialDelay.compareTo(Duration.ofMillis(1)) >= 0;
        }

        @AssertTrue(message = "Retry max delay must be greater than or equal to initial delay and must fit in milliseconds")
        public boolean isMaxDelayValid() {
            return initialDelay != null && maxDelay != null && maxDelay.compareTo(initialDelay) >= 0 && maxDelay.toMillis() < Long.MAX_VALUE;
        }
    }
}