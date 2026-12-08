ALTER TABLE users ADD COLUMN deletion_requested_at TIMESTAMP;
ALTER TABLE users ADD COLUMN deletion_cancel_hash VARCHAR(64);
CREATE UNIQUE INDEX uk_users_deletion_cancel_hash ON users(deletion_cancel_hash);

-- Empresas aprovadas permanecem no catálogo após a exclusão do criador.
ALTER TABLE companies ALTER COLUMN created_by DROP NOT NULL;

-- Registro mínimo (somente identificador e data) para reaplicar exclusões após restaurar um backup.
CREATE TABLE account_erasures (
    user_id BIGINT PRIMARY KEY,
    erased_at TIMESTAMP NOT NULL
);
CREATE INDEX idx_account_erasures_erased_at ON account_erasures(erased_at);
