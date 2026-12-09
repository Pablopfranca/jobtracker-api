UPDATE resume_versions SET approved_at = created_at WHERE approved_at IS NULL;
