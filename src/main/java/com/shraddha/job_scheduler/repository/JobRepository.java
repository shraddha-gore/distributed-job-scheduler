package com.shraddha.job_scheduler.repository;

import com.shraddha.job_scheduler.entity.Job;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRepository extends JpaRepository<Job, UUID>, JobLifecycleRepository {}
