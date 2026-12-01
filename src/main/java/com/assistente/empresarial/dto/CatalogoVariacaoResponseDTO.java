package com.assistente.empresarial.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public class CatalogoVariacaoResponseDTO {

    private UUID id;
    private String nome;
    private String atributosJson;
    private String sku;
    private BigDecimal precoOverride;
    private BigDecimal precoPromocionalOverride;
    private BigDecimal precoVigente;
    private Integer estoqueAtual;
    private boolean ativo;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public CatalogoVariacaoResponseDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getAtributosJson() {
        return atributosJson;
    }

    public void setAtributosJson(String atributosJson) {
        this.atributosJson = atributosJson;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public BigDecimal getPrecoOverride() {
        return precoOverride;
    }

    public void setPrecoOverride(BigDecimal precoOverride) {
        this.precoOverride = precoOverride;
    }

    public BigDecimal getPrecoPromocionalOverride() {
        return precoPromocionalOverride;
    }

    public void setPrecoPromocionalOverride(BigDecimal precoPromocionalOverride) {
        this.precoPromocionalOverride = precoPromocionalOverride;
    }

    public BigDecimal getPrecoVigente() {
        return precoVigente;
    }

    public void setPrecoVigente(BigDecimal precoVigente) {
        this.precoVigente = precoVigente;
    }

    public Integer getEstoqueAtual() {
        return estoqueAtual;
    }

    public void setEstoqueAtual(Integer estoqueAtual) {
        this.estoqueAtual = estoqueAtual;
    }

    public boolean isAtivo() {
        return ativo;
    }

    public void setAtivo(boolean ativo) {
        this.ativo = ativo;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
