-- =============================================================================
-- Flyway Migration V11: Planos Comerciais por Interações Mensais
-- - Adiciona controle de interações por ciclo mensal na tabela empresa
-- - Mantém tokens_consumidos e chat_traces para telemetria interna de custo
-- - Inicializa empresas existentes conforme o plano atual
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'empresa') THEN
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS interacoes_disponiveis BIGINT NOT NULL DEFAULT 100;
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS interacoes_consumidas_ciclo BIGINT NOT NULL DEFAULT 0;
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS interacoes_consumidas_total BIGINT NOT NULL DEFAULT 0;
        ALTER TABLE empresa ADD COLUMN IF NOT EXISTS ciclo_renova_em TIMESTAMP;

        -- Remove eventual CHECK antigo sobre plano para aceitar START e PROFISSIONAL
        ALTER TABLE empresa DROP CONSTRAINT IF EXISTS empresa_plano_check;

        -- Inicializa ciclo mensal e franquia para registros pré-existentes sem data de ciclo
        UPDATE empresa
        SET interacoes_disponiveis = CASE plano
                WHEN 'EMPRESARIAL' THEN 10000
                WHEN 'PROFISSIONAL' THEN 3000
                WHEN 'START' THEN 1000
                ELSE 100
            END,
            ciclo_renova_em = COALESCE(ciclo_renova_em, NOW() + INTERVAL '30 days')
        WHERE ciclo_renova_em IS NULL;
    END IF;
END $$;
