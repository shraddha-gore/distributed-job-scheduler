ALTER TABLE jobs
    ADD COLUMN claim_attempt_count INTEGER NOT NULL DEFAULT 0;

ALTER TABLE jobs
    ADD CONSTRAINT chk_jobs_claim_attempt_count
    CHECK (claim_attempt_count >=0);