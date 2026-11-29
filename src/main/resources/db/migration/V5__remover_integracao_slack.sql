-- =============================================================================
-- Flyway Migration V5: Remoção das colunas/índices legados da integração Slack
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'conversas') THEN
        DROP INDEX IF EXISTS idx_conversas_slack_thread;
        ALTER TABLE conversas DROP COLUMN IF EXISTS slack_thread_ts;
        ALTER TABLE conversas DROP COLUMN IF EXISTS slack_channel_id;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa DROP COLUMN IF EXISTS slack_webhook_url;
        ALTER TABLE empresa DROP COLUMN IF EXISTS slack_bot_token;
        ALTER TABLE empresa DROP COLUMN IF EXISTS slack_channel_id;
        ALTER TABLE empresa DROP COLUMN IF EXISTS slack_signing_secret;
    END IF;
END $$;
