ALTER TABLE application_stages ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE application_stages ADD COLUMN system_key VARCHAR(40);
ALTER TABLE application_stages ADD CONSTRAINT uk_stage_system_key UNIQUE (system_key);

INSERT INTO application_stages (name, position, color, is_final, is_active, created_at, system_key) VALUES
('Aguardando Resposta', 0, '#64748b', false, true, CURRENT_TIMESTAMP, 'WAITING_RESPONSE'),
('Entrevista com RH', 1, '#2563eb', false, true, CURRENT_TIMESTAMP, 'HR_INTERVIEW'),
('Entrevista Técnica', 2, '#7c3aed', false, true, CURRENT_TIMESTAMP, 'TECH_INTERVIEW'),
('Teste Técnico', 3, '#d97706', false, true, CURRENT_TIMESTAMP, 'TECH_TEST'),
('Envio de documentação para contratação', 4, '#0891b2', false, true, CURRENT_TIMESTAMP, 'DOCUMENTATION'),
('Encerrada', 5, '#16a34a', true, true, CURRENT_TIMESTAMP, 'CLOSED');

CREATE TABLE stage_migration_mapping AS
SELECT old_stage.id AS old_id, shared.id AS shared_id
FROM application_stages old_stage
JOIN application_stages shared ON shared.system_key IS NOT NULL
    AND (LOWER(old_stage.name) = LOWER(shared.name)
        OR (shared.system_key = 'DOCUMENTATION'
            AND LOWER(old_stage.name) = LOWER('Envio de documentação para contratação')))
WHERE old_stage.system_key IS NULL;

UPDATE job_applications SET stage_id =
    (SELECT shared_id FROM stage_migration_mapping WHERE old_id = job_applications.stage_id)
WHERE stage_id IN (SELECT old_id FROM stage_migration_mapping);
UPDATE application_history SET previous_stage_id =
    (SELECT shared_id FROM stage_migration_mapping WHERE old_id = application_history.previous_stage_id)
WHERE previous_stage_id IN (SELECT old_id FROM stage_migration_mapping);
UPDATE application_history SET new_stage_id =
    (SELECT shared_id FROM stage_migration_mapping WHERE old_id = application_history.new_stage_id)
WHERE new_stage_id IN (SELECT old_id FROM stage_migration_mapping);

DELETE FROM application_stages WHERE id IN (SELECT old_id FROM stage_migration_mapping);
DROP TABLE stage_migration_mapping;

-- Etapas personalizadas antigas permanecem apenas para consultas históricas.
UPDATE application_stages SET is_active = false WHERE system_key IS NULL;
ALTER TABLE application_stages DROP CONSTRAINT uk_stage_user_name;
ALTER TABLE application_stages DROP COLUMN user_id;
