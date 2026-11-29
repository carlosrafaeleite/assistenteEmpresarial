-- =============================================================================
-- Flyway Migration V3: Garantia idempotente das colunas/tabelas da Fase 2
-- (para bancos já existentes onde o baseline inicial do Flyway marcou versão 1)
-- =============================================================================

CREATE TABLE IF NOT EXISTS auth_token (
    id UUID PRIMARY KEY,
    usuario_id UUID NOT NULL,
    empresa_id UUID NOT NULL,
    tipo VARCHAR(40) NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expira_em TIMESTAMP NOT NULL,
    revogado BOOLEAN NOT NULL DEFAULT FALSE,
    usado_em TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_auth_token_usuario_tipo ON auth_token (usuario_id, tipo);
CREATE INDEX IF NOT EXISTS idx_auth_token_expira_em ON auth_token (expira_em);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS dominios_permitidos VARCHAR(1000);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'usuario') THEN
        ALTER TABLE usuario ADD COLUMN IF NOT EXISTS email_verificado BOOLEAN NOT NULL DEFAULT TRUE;
    END IF;
END $$;
