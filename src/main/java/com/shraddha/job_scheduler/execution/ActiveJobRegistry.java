package com.shraddha.job_scheduler.execution;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Component;

@Component
public class ActiveJobRegistry {
  public record ActiveJob(UUID jobId, UUID workerId, long fencingToken) {}

  private final ConcurrentMap<UUID, ActiveJob> activeJobs = new ConcurrentHashMap<>();

  public List<ActiveJob> getActiveJobs() {
    return List.copyOf(activeJobs.values());
  }

  public void register(UUID jobId, UUID workerId, long fencingToken) {
    activeJobs.put(jobId, new ActiveJob(jobId, workerId, fencingToken));
  }

  public void unregister(UUID jobId) {
    activeJobs.remove(jobId);
  }

  public boolean unregisterIfMatching(UUID jobId, UUID workerId, long fencingToken) {
    return activeJobs.remove(jobId, new ActiveJob(jobId, workerId, fencingToken));
  }
}
