-- =============================================================================
-- Flyway Migration V7: Transbordo Humano via WhatsApp (wa.me) com Liga/Desliga
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS whatsapp_transbordo VARCHAR(30);
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS whatsapp_ativo BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;
END $$;
