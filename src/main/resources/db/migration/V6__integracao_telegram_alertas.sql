-- =============================================================================
-- Flyway Migration V6: Notificações Opcionais via Telegram (Alerta de Transbordo)
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS telegram_bot_token VARCHAR(255);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS telegram_chat_id VARCHAR(100);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS telegram_ativo BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;
END $$;
