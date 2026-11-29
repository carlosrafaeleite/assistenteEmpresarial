-- =============================================================================
-- Flyway Migration V1: Fluxo de Conta (Auth Tokens & Verificação de E-mail),
-- Whitelist de Domínios no Widget e Índices de Performance Multi-Tenant
-- =============================================================================

-- 1. Tabela de tokens de autenticação (Refresh Token, Verificação de E-mail e Reset de Senha)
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

-- 2. Novas colunas em tabelas existentes (idempotente para bancos já populados)
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS dominios_permitidos VARCHAR(1000);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'usuario') THEN
        ALTER TABLE usuario ADD COLUMN IF NOT EXISTS email_verificado BOOLEAN NOT NULL DEFAULT TRUE;
    END IF;
END $$;

-- 3. Índices de performance para consultas multi-tenant em tabelas operacionais
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'assistente') THEN
        CREATE INDEX IF NOT EXISTS idx_assistente_empresa_slug ON assistente (empresa_id, slug);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'documento') THEN
        CREATE INDEX IF NOT EXISTS idx_documento_empresa_assistente ON documento (empresa_id, assistente_id);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'conversa') THEN
        CREATE INDEX IF NOT EXISTS idx_conversa_empresa_status_updated ON conversa (empresa_id, status, updated_at DESC);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'mensagem') THEN
        CREATE INDEX IF NOT EXISTS idx_mensagem_conversa_created ON mensagem (conversa_id, created_at ASC);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'chat_traces') THEN
        CREATE INDEX IF NOT EXISTS idx_chat_traces_empresa_ts ON chat_traces (empresa_id, timestamp DESC);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'credito_transacao') THEN
        CREATE INDEX IF NOT EXISTS idx_credito_tx_empresa_created ON credito_transacao (empresa_id, created_at DESC);
    END IF;
END $$;
