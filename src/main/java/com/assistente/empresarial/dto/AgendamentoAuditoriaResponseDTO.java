package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import java.time.LocalDateTime;
import java.util.UUID;

public class AgendamentoAuditoriaResponseDTO {

    private UUID id;
    private UUID agendamentoId;
    private String protocolo;
    private UUID assistenteId;
    private UUID profissionalId;
    private String profissionalNome;
    private String sessaoChatId;
    private OrigemAgendamento origem;
    private AcaoAuditoriaAgendamento acao;
    private String googleEventId;
    private LocalDateTime dataHoraAnteriorInicio;
    private LocalDateTime dataHoraAnteriorFim;
    private LocalDateTime dataHoraNovaInicio;
    private LocalDateTime dataHoraNovaFim;
    private String detalhesJson;
    private LocalDateTime registradoEm;

    public AgendamentoAuditoriaResponseDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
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
