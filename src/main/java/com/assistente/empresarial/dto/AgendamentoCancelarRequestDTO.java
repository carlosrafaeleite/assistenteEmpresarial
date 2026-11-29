package com.assistente.empresarial.dto;

public class AgendamentoCancelarRequestDTO {

    private String motivo;
    private String sessaoChatId;

    public AgendamentoCancelarRequestDTO() {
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
