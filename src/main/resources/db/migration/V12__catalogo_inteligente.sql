-- =============================================================================
-- Flyway Migration V12: Catálogo Inteligente de Produtos e Serviços
-- - Ativação opcional por assistente (assistente.catalogo_ativa)
-- - Cadastro estruturado de produtos físicos e serviços
-- - Suporte a variações (cor, tamanho, pacote, etc.), estoque e preço promocional
-- - Suporte a múltiplas imagens (upload local/S3 ou URL externa)
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'assistente') THEN
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS catalogo_ativa BOOLEAN NOT NULL DEFAULT FALSE;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS catalogo_item (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    assistente_id UUID NOT NULL,
    tipo VARCHAR(20) NOT NULL DEFAULT 'PRODUTO',
    nome VARCHAR(180) NOT NULL,
    descricao TEXT,
    categoria VARCHAR(120),
    preco NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    preco_promocional NUMERIC(12, 2),
    promocao_inicio TIMESTAMP,
    promocao_fim TIMESTAMP,
    disponibilidade VARCHAR(30) NOT NULL DEFAULT 'ATIVO',
    duracao_minutos INTEGER,
    regras_observacoes TEXT,
    tags VARCHAR(500),
    destaque BOOLEAN NOT NULL DEFAULT FALSE,
    sku VARCHAR(80),
    controlar_estoque BOOLEAN NOT NULL DEFAULT FALSE,
    estoque_atual INTEGER,
    fornecedor VARCHAR(160),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_catalogo_item_assistente
        FOREIGN KEY (assistente_id) REFERENCES assistente(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_catalogo_item_tenant_assistente
    ON catalogo_item (empresa_id, assistente_id);

CREATE INDEX IF NOT EXISTS idx_catalogo_item_disponibilidade
    ON catalogo_item (empresa_id, assistente_id, disponibilidade);

CREATE INDEX IF NOT EXISTS idx_catalogo_item_categoria
    ON catalogo_item (empresa_id, assistente_id, categoria);

CREATE INDEX IF NOT EXISTS idx_catalogo_item_sku
    ON catalogo_item (empresa_id, assistente_id, sku);

CREATE TABLE IF NOT EXISTS catalogo_item_variacao (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    item_id UUID NOT NULL,
    nome VARCHAR(160) NOT NULL,
    atributos_json TEXT,
    sku VARCHAR(80),
    preco_override NUMERIC(12, 2),
    preco_promocional_override NUMERIC(12, 2),
    estoque_atual INTEGER,
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_catalogo_variacao_item
        FOREIGN KEY (item_id) REFERENCES catalogo_item(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_catalogo_variacao_item
    ON catalogo_item_variacao (item_id);

CREATE INDEX IF NOT EXISTS idx_catalogo_variacao_sku
    ON catalogo_item_variacao (empresa_id, sku);

CREATE TABLE IF NOT EXISTS catalogo_item_imagem (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    item_id UUID NOT NULL,
    nome_original VARCHAR(255),
    content_type VARCHAR(100),
    caminho_arquivo VARCHAR(500),
    url_externa VARCHAR(1000),
    ordem INTEGER NOT NULL DEFAULT 0,
    principal BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_catalogo_imagem_item
        FOREIGN KEY (item_id) REFERENCES catalogo_item(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_catalogo_imagem_item_ordem
    ON catalogo_item_imagem (item_id, principal DESC, ordem ASC);
