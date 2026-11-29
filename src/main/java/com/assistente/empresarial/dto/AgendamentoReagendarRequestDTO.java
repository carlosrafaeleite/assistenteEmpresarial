package com.assistente.empresarial.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public class AgendamentoReagendarRequestDTO {

    @NotNull(message = "A nova data e hora de início são obrigatórias.")
    private LocalDateTime novaDataHoraInicio;

    private LocalDateTime novaDataHoraFim;

    private String motivo;

    private String sessaoChatId;

    public AgendamentoReagendarRequestDTO() {
    }

    public LocalDateTime getNovaDataHoraInicio() {
        return novaDataHoraInicio;
    }

    public void setNovaDataHoraInicio(LocalDateTime novaDataHoraInicio) {
        this.novaDataHoraInicio = novaDataHoraInicio;
    }

    public LocalDateTime getNovaDataHoraFim() {
        return novaDataHoraFim;
    }

    public void setNovaDataHoraFim(LocalDateTime novaDataHoraFim) {
        this.novaDataHoraFim = novaDataHoraFim;
    }

    public String getMotivo() {
        return motivo;
    }

    public void setMotivo(String motivo) {
        this.motivo = motivo;
    }

    public String getSessaoChatId() {
        return sessaoChatId;
    }

    public void setSessaoChatId(String sessaoChatId) {
        this.sessaoChatId = sessaoChatId;
    }
}
