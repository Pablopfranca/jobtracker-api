-- Preserve o identificador da etapa inicial e suas referências em candidaturas e históricos.
UPDATE application_stages
SET name = 'Candidatura Enviada'
WHERE system_key = 'WAITING_RESPONSE';
