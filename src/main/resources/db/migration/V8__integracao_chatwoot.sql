-- =============================================================================
-- Flyway Migration V8: Integração Chatwoot (Multiatendimento via WhatsApp Cloud API)
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_url VARCHAR(500);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_account_id VARCHAR(50);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_inbox_id VARCHAR(50);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_api_token VARCHAR(255);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_team_id VARCHAR(50);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_webhook_secret VARCHAR(120);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS chatwoot_ativo BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'conversas') THEN
        ALTER TABLE conversas ADD COLUMN IF NOT EXISTS chatwoot_conversation_id BIGINT;
        ALTER TABLE conversas ADD COLUMN IF NOT EXISTS chatwoot_historico_enviado BOOLEAN NOT NULL DEFAULT FALSE;
        ALTER TABLE conversas ADD COLUMN IF NOT EXISTS resumo_transbordo TEXT;
        CREATE INDEX IF NOT EXISTS idx_conversas_empresa_chatwoot_conv
            ON conversas (empresa_id, chatwoot_conversation_id)
            WHERE chatwoot_conversation_id IS NOT NULL;
    END IF;
END $$;
