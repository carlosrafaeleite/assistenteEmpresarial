package com.assistente.empresarial.dto;

import java.math.BigDecimal;

public class CatalogoCategoriaResumoDTO {

    private String categoria;
    private long quantidadeItens;
    private long quantidadeDisponiveis;
    private BigDecimal menorPreco;
    private BigDecimal maiorPreco;

    public CatalogoCategoriaResumoDTO() {
    }

    public CatalogoCategoriaResumoDTO(String categoria, long quantidadeItens, long quantidadeDisponiveis,
                                      BigDecimal menorPreco, BigDecimal maiorPreco) {
        this.categoria = categoria;
        this.quantidadeItens = quantidadeItens;
        this.quantidadeDisponiveis = quantidadeDisponiveis;
        this.menorPreco = menorPreco;
        this.maiorPreco = maiorPreco;
    }

    public String getCategoria() {
        return categoria;
    }

    public void setCategoria(String categoria) {
        this.categoria = categoria;
    }

    public long getQuantidadeItens() {
        return quantidadeItens;
    }

    public void setQuantidadeItens(long quantidadeItens) {
        this.quantidadeItens = quantidadeItens;
    }

    public long getQuantidadeDisponiveis() {
        return quantidadeDisponiveis;
    }

    public void setQuantidadeDisponiveis(long quantidadeDisponiveis) {
        this.quantidadeDisponiveis = quantidadeDisponiveis;
    }

    public BigDecimal getMenorPreco() {
        return menorPreco;
    }

    public void setMenorPreco(BigDecimal menorPreco) {
        this.menorPreco = menorPreco;
    }

    public BigDecimal getMaiorPreco() {
        return maiorPreco;
    }

    public void setMaiorPreco(BigDecimal maiorPreco) {
        this.maiorPreco = maiorPreco;
    }
}
