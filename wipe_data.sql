-- Wipes all job description / candidate / resume / screening data,
-- but keeps the "users" table (your recruiter accounts) intact.
-- RESTART IDENTITY also resets auto-increment ids back to 1.
-- CASCADE lets Postgres figure out the safe delete order across
-- foreign keys automatically.

TRUNCATE TABLE
    candidate_reports,
    email_logs,
    screening_results,
    candidate_job_applications,
    screening_batches,
    candidates,
    job_descriptions,
    audit_logs
RESTART IDENTITY CASCADE;
