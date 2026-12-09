CREATE TABLE application_resume_files (
    application_id BIGINT PRIMARY KEY REFERENCES job_applications(id) ON DELETE CASCADE,
    file_name VARCHAR(180) NOT NULL,
    content BYTEA NOT NULL,
    uploaded_at TIMESTAMP NOT NULL
);
