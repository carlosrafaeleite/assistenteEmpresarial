-- =============================================================================
-- Flyway Migration V4: Slack Bidirecional por Thread (Bot API + Events API)
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS slack_bot_token VARCHAR(255);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS slack_channel_id VARCHAR(100);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS slack_signing_secret VARCHAR(255);
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'conversas') THEN
        ALTER TABLE conversas ADD COLUMN IF NOT EXISTS slack_thread_ts VARCHAR(64);
        ALTER TABLE conversas ADD COLUMN IF NOT EXISTS slack_channel_id VARCHAR(100);
        CREATE INDEX IF NOT EXISTS idx_conversas_slack_thread ON conversas (slack_channel_id, slack_thread_ts);
    END IF;
END $$;
