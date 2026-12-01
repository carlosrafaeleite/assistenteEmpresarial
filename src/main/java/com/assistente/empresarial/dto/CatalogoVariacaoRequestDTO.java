package com.assistente.empresarial.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public class CatalogoVariacaoRequestDTO {

    @NotBlank(message = "O nome da variação é obrigatório.")
    @Size(max = 160, message = "O nome da variação deve ter no máximo 160 caracteres.")
    private String nome;

    private String atributosJson;

    @Size(max = 80, message = "O SKU da variação deve ter no máximo 80 caracteres.")
    private String sku;

    @DecimalMin(value = "0.00", message = "O preço da variação não pode ser negativo.")
    private BigDecimal precoOverride;

    @DecimalMin(value = "0.00", message = "O preço promocional da variação não pode ser negativo.")
    private BigDecimal precoPromocionalOverride;

    @Min(value = 0, message = "O estoque da variação não pode ser negativo.")
    private Integer estoqueAtual;

    private Boolean ativo = true;

    public CatalogoVariacaoRequestDTO() {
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

    public Integer getEstoqueAtual() {
        return estoqueAtual;
    }

    public void setEstoqueAtual(Integer estoqueAtual) {
        this.estoqueAtual = estoqueAtual;
    }

    public Boolean getAtivo() {
        return ativo;
    }

    public void setAtivo(Boolean ativo) {
        this.ativo = ativo;
    }
}
