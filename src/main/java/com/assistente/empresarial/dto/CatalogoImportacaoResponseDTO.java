package com.assistente.empresarial.dto;

import java.util.ArrayList;
import java.util.List;

public class CatalogoImportacaoResponseDTO {

    private int totalLinhas;
    private int criados;
    private int atualizados;
    private int ignorados;
    private List<String> erros = new ArrayList<>();

    public CatalogoImportacaoResponseDTO() {
    }

    public int getTotalLinhas() {
        return totalLinhas;
    }

    public void setTotalLinhas(int totalLinhas) {
        this.totalLinhas = totalLinhas;
    }

    public int getCriados() {
        return criados;
    }

    public void setCriados(int criados) {
        this.criados = criados;
    }

    public int getAtualizados() {
        return atualizados;
    }

    public void setAtualizados(int atualizados) {
        this.atualizados = atualizados;
    }

    public int getIgnorados() {
        return ignorados;
    }

    public void setIgnorados(int ignorados) {
        this.ignorados = ignorados;
    }

    public List<String> getErros() {
        return erros;
    }

    public void setErros(List<String> erros) {
        this.erros = erros != null ? erros : new ArrayList<>();
    }
}
