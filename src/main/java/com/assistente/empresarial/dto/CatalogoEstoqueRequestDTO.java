package com.assistente.empresarial.dto;

import java.util.UUID;

public class CatalogoEstoqueRequestDTO {

    private UUID variacaoId;
    private Integer estoqueAtual;
    private Integer delta;
    private Boolean controlarEstoque;

    public CatalogoEstoqueRequestDTO() {
    }

    public UUID getVariacaoId() {
        return variacaoId;
    }

    public void setVariacaoId(UUID variacaoId) {
        this.variacaoId = variacaoId;
    }

    public Integer getEstoqueAtual() {
        return estoqueAtual;
    }

    public void setEstoqueAtual(Integer estoqueAtual) {
        this.estoqueAtual = estoqueAtual;
    }

    public Integer getDelta() {
        return delta;
    }

    public void setDelta(Integer delta) {
        this.delta = delta;
    }

    public Boolean getControlarEstoque() {
        return controlarEstoque;
    }

    public void setControlarEstoque(Boolean controlarEstoque) {
        this.controlarEstoque = controlarEstoque;
    }
}
