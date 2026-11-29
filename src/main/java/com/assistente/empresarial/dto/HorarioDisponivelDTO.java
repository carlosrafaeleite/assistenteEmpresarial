package com.assistente.empresarial.dto;

import java.time.LocalDateTime;

public class HorarioDisponivelDTO {

    private LocalDateTime inicio;
    private LocalDateTime fim;
    private String label;

    public HorarioDisponivelDTO() {
    }

    public HorarioDisponivelDTO(LocalDateTime inicio, LocalDateTime fim, String label) {
        this.inicio = inicio;
        this.fim = fim;
        this.label = label;
    }

    public LocalDateTime getInicio() {
        return inicio;
    }

    public void setInicio(LocalDateTime inicio) {
        this.inicio = inicio;
    }

    public LocalDateTime getFim() {
        return fim;
    }

    public void setFim(LocalDateTime fim) {
        this.fim = fim;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }
}
