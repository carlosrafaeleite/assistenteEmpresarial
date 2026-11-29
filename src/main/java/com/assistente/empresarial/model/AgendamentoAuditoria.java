package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "agendamento_auditoria")
public class AgendamentoAuditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "agendamento_id")
    private UUID agendamentoId;

    @Column(length = 40)
    private String protocolo;

    @Column(name = "assistente_id", nullable = false)
    private UUID assistenteId;

    @Column(name = "profissional_id")
    private UUID profissionalId;

    @Column(name = "profissional_nome", length = 160)
    private String profissionalNome;

    @Column(name = "sessao_chat_id", length = 120)
    private String sessaoChatId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrigemAgendamento origem;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private AcaoAuditoriaAgendamento acao;

    @Column(name = "google_event_id", length = 255)
    private String googleEventId;

    @Column(name = "data_hora_anterior_inicio")
    private LocalDateTime dataHoraAnteriorInicio;

    @Column(name = "data_hora_anterior_fim")
    private LocalDateTime dataHoraAnteriorFim;

    @Column(name = "data_hora_nova_inicio")
    private LocalDateTime dataHoraNovaInicio;

    @Column(name = "data_hora_nova_fim")
    private LocalDateTime dataHoraNovaFim;

    @Column(name = "detalhes_json", columnDefinition = "TEXT")
    private String detalhesJson;

    @Column(name = "registrado_em", nullable = false, updatable = false)
    private LocalDateTime registradoEm = LocalDateTime.now();

    public AgendamentoAuditoria() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getEmpresaId() {
        return empresaId;
    }

    public void setEmpresaId(UUID empresaId) {
        this.empresaId = empresaId;
    }

    public UUID getAgendamentoId() {
        return agendamentoId;
    }

    public void setAgendamentoId(UUID agendamentoId) {
        this.agendamentoId = agendamentoId;
    }

    public String getProtocolo() {
        return protocolo;
    }

    public void setProtocolo(String protocolo) {
        this.protocolo = protocolo;
    }

    public UUID getAssistenteId() {
        return assistenteId;
    }

    public void setAssistenteId(UUID assistenteId) {
        this.assistenteId = assistenteId;
    }

    public UUID getProfissionalId() {
        return profissionalId;
    }

    public void setProfissionalId(UUID profissionalId) {
        this.profissionalId = profissionalId;
    }

    public String getProfissionalNome() {
        return profissionalNome;
    }

    public void setProfissionalNome(String profissionalNome) {
        this.profissionalNome = profissionalNome;
    }

    public String getSessaoChatId() {
        return sessaoChatId;
    }

    public void setSessaoChatId(String sessaoChatId) {
        this.sessaoChatId = sessaoChatId;
    }

    public OrigemAgendamento getOrigem() {
        return origem;
    }

    public void setOrigem(OrigemAgendamento origem) {
        this.origem = origem;
    }

    public AcaoAuditoriaAgendamento getAcao() {
        return acao;
    }

    public void setAcao(AcaoAuditoriaAgendamento acao) {
        this.acao = acao;
    }

    public String getGoogleEventId() {
        return googleEventId;
    }

    public void setGoogleEventId(String googleEventId) {
        this.googleEventId = googleEventId;
    }

    public LocalDateTime getDataHoraAnteriorInicio() {
        return dataHoraAnteriorInicio;
    }

    public void setDataHoraAnteriorInicio(LocalDateTime dataHoraAnteriorInicio) {
        this.dataHoraAnteriorInicio = dataHoraAnteriorInicio;
    }

    public LocalDateTime getDataHoraAnteriorFim() {
        return dataHoraAnteriorFim;
    }

    public void setDataHoraAnteriorFim(LocalDateTime dataHoraAnteriorFim) {
        this.dataHoraAnteriorFim = dataHoraAnteriorFim;
    }

    public LocalDateTime getDataHoraNovaInicio() {
        return dataHoraNovaInicio;
    }

    public void setDataHoraNovaInicio(LocalDateTime dataHoraNovaInicio) {
        this.dataHoraNovaInicio = dataHoraNovaInicio;
    }

    public LocalDateTime getDataHoraNovaFim() {
        return dataHoraNovaFim;
    }

    public void setDataHoraNovaFim(LocalDateTime dataHoraNovaFim) {
        this.dataHoraNovaFim = dataHoraNovaFim;
    }

    public String getDetalhesJson() {
        return detalhesJson;
    }

    public void setDetalhesJson(String detalhesJson) {
        this.detalhesJson = detalhesJson;
    }

    public LocalDateTime getRegistradoEm() {
        return registradoEm;
    }

    public void setRegistradoEm(LocalDateTime registradoEm) {
        this.registradoEm = registradoEm;
    }
}
