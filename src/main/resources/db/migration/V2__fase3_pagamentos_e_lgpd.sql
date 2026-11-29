-- =============================================================================
-- Flyway Migration V2: Monetização (Mercado Pago) e Auditoria LGPD
-- =============================================================================

CREATE TABLE IF NOT EXISTS pedido_pagamento (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    tipo VARCHAR(40) NOT NULL,
    codigo_pacote VARCHAR(50) NOT NULL,
    plano_alvo VARCHAR(40),
    tokens_creditados BIGINT NOT NULL DEFAULT 0,
    valor_brl NUMERIC(12, 2) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDENTE',
    referencia_externa VARCHAR(120) NOT NULL UNIQUE,
    mercado_pago_preference_id VARCHAR(120),
    mercado_pago_payment_id VARCHAR(120) UNIQUE,
    checkout_url VARCHAR(600),
    solicitado_por_email VARCHAR(200),
    aprovado_em TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_pedido_pagamento_empresa_created
    ON pedido_pagamento (empresa_id, created_at DESC);

CREATE TABLE IF NOT EXISTS lgpd_solicitacao_log (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    tipo_operacao VARCHAR(50) NOT NULL,
    titular_referencia VARCHAR(200),
    executado_por_email VARCHAR(200),
    registros_afetados BIGINT NOT NULL DEFAULT 0,
    detalhes VARCHAR(500),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_lgpd_log_empresa_created
    ON lgpd_solicitacao_log (empresa_id, created_at DESC);
