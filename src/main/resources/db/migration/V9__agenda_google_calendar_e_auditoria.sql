-- =============================================================================
-- Flyway Migration V9: Agenda Google Calendar Multi-Profissionais e Auditoria
-- =============================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_name = 'assistente') THEN
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS agenda_ativa BOOLEAN NOT NULL DEFAULT FALSE;
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS fuso_horario VARCHAR(64) NOT NULL DEFAULT 'America/Sao_Paulo';
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS google_access_token TEXT;
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS google_refresh_token TEXT;
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS google_token_expira_em TIMESTAMP;
        ALTER TABLE assistente ADD COLUMN IF NOT EXISTS google_email_conectado VARCHAR(255);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS profissional_agenda (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    assistente_id UUID NOT NULL,
    nome VARCHAR(160) NOT NULL,
    especialidade VARCHAR(160),
    google_calendar_id VARCHAR(255) NOT NULL DEFAULT 'primary',
    cor_evento_google VARCHAR(10) NOT NULL DEFAULT '1',
    duracao_minutos INTEGER NOT NULL DEFAULT 30,
    horario_inicio TIME NOT NULL DEFAULT '08:00:00',
    horario_fim TIME NOT NULL DEFAULT '18:00:00',
    intervalo_inicio TIME,
    intervalo_fim TIME,
    dias_atendimento VARCHAR(60) NOT NULL DEFAULT 'MON,TUE,WED,THU,FRI',
    ativo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_profissional_agenda_assistente
        FOREIGN KEY (assistente_id) REFERENCES assistente(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_profissional_agenda_tenant_assistente
    ON profissional_agenda (empresa_id, assistente_id);

CREATE TABLE IF NOT EXISTS agendamento (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    assistente_id UUID NOT NULL,
    profissional_id UUID NOT NULL,
    google_event_id VARCHAR(255),
    protocolo VARCHAR(40) NOT NULL UNIQUE,
    cliente_nome VARCHAR(180) NOT NULL,
    cliente_telefone VARCHAR(40) NOT NULL,
    cliente_email VARCHAR(180),
    observacoes TEXT,
    sessao_chat_id VARCHAR(120),
    data_hora_inicio TIMESTAMP NOT NULL,
    data_hora_fim TIMESTAMP NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'CONFIRMADO',
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_agendamento_assistente
        FOREIGN KEY (assistente_id) REFERENCES assistente(id) ON DELETE CASCADE,
    CONSTRAINT fk_agendamento_profissional
        FOREIGN KEY (profissional_id) REFERENCES profissional_agenda(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_agendamento_tenant_assistente_inicio
    ON agendamento (empresa_id, assistente_id, data_hora_inicio DESC);

CREATE INDEX IF NOT EXISTS idx_agendamento_profissional_periodo
    ON agendamento (profissional_id, data_hora_inicio, data_hora_fim);

CREATE INDEX IF NOT EXISTS idx_agendamento_protocolo
    ON agendamento (protocolo);

CREATE TABLE IF NOT EXISTS agendamento_auditoria (
    id UUID PRIMARY KEY,
    empresa_id UUID NOT NULL,
    agendamento_id UUID,
    protocolo VARCHAR(40),
    assistente_id UUID NOT NULL,
    profissional_id UUID,
    profissional_nome VARCHAR(160),
    sessao_chat_id VARCHAR(120),
    origem VARCHAR(30) NOT NULL,
    acao VARCHAR(30) NOT NULL,
    google_event_id VARCHAR(255),
    data_hora_anterior_inicio TIMESTAMP,
    data_hora_anterior_fim TIMESTAMP,
    data_hora_nova_inicio TIMESTAMP,
    data_hora_nova_fim TIMESTAMP,
    detalhes_json TEXT,
    registrado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_agendamento_auditoria_tenant_assistente
    ON agendamento_auditoria (empresa_id, assistente_id, registrado_em DESC);

CREATE INDEX IF NOT EXISTS idx_agendamento_auditoria_protocolo
    ON agendamento_auditoria (protocolo);
