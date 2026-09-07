-- Wipes candidates, resumes, applications, screening results, reports
-- and email logs - but keeps job_descriptions and users completely
-- intact this time.
-- RESTART IDENTITY also resets these tables' auto-increment ids back to 1.
-- CASCADE lets Postgres figure out the safe delete order across
-- foreign keys automatically.

TRUNCATE TABLE
    candidate_reports,
    email_logs,
    screening_results,
    candidate_job_applications,
    screening_batches,
    candidates
RESTART IDENTITY CASCADE;
