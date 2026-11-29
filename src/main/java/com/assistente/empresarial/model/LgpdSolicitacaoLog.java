package com.assistente.empresarial.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Registro de auditoria de solicitações LGPD (exportação, esquecimento, retenção e encerramento de conta).
 */
@Entity
@Table(name = "lgpd_solicitacao_log")
public class LgpdSolicitacaoLog {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "tipo_operacao", nullable = false, length = 50)
    private String tipoOperacao;

    @Column(name = "titular_referencia", length = 200)
    private String titularReferencia;

    @Column(name = "executado_por_email", length = 200)
    private String executadoPorEmail;

    @Column(name = "registros_afetados", nullable = false)
    private long registrosAfetados;

    @Column(name = "detalhes", length = 500)
    private String detalhes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public LgpdSolicitacaoLog() {
    }

    public LgpdSolicitacaoLog(UUID empresaId, String tipoOperacao, String titularReferencia,
                              String executadoPorEmail, long registrosAfetados, String detalhes) {
        this.empresaId = empresaId;
        this.tipoOperacao = tipoOperacao;
        this.titularReferencia = titularReferencia;
        this.executadoPorEmail = executadoPorEmail;
        this.registrosAfetados = registrosAfetados;
        this.detalhes = detalhes;
        this.createdAt = LocalDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getEmpresaId() {
        return empresaId;
    }

    public String getTipoOperacao() {
        return tipoOperacao;
    }

    public String getTitularReferencia() {
        return titularReferencia;
    }

    public String getExecutadoPorEmail() {
        return executadoPorEmail;
    }

    public long getRegistrosAfetados() {
        return registrosAfetados;
    }

    public String getDetalhes() {
        return detalhes;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
