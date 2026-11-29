-- =============================================================================
-- Flyway Migration V10: Canais e Transbordo Individual por Assistente
-- (Prevalece sobre a configuração geral da Empresa quando ativo)
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'assistente') THEN
        -- WhatsApp (wa.me) individual
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS whatsapp_transbordo VARCHAR(30);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS whatsapp_ativo BOOLEAN NOT NULL DEFAULT FALSE;

        -- Alertas Telegram individual
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS telegram_bot_token VARCHAR(255);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS telegram_chat_id VARCHAR(100);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS telegram_ativo BOOLEAN NOT NULL DEFAULT FALSE;

        -- Chatwoot (Equipes) individual
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_url VARCHAR(500);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_account_id VARCHAR(50);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_inbox_id VARCHAR(50);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_api_token VARCHAR(255);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_team_id VARCHAR(50);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_webhook_secret VARCHAR(120);
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS chatwoot_ativo BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;
END $$;
