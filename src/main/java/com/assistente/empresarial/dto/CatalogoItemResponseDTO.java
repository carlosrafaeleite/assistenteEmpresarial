package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.enuns.TipoItemCatalogo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class CatalogoItemResponseDTO {

    private UUID id;
    private UUID assistenteId;
    private TipoItemCatalogo tipo;
    private String nome;
    private String descricao;
    private String categoria;
    private BigDecimal preco;
    private BigDecimal precoPromocional;
    private LocalDateTime promocaoInicio;
    private LocalDateTime promocaoFim;
    private BigDecimal precoVigente;
    private boolean emPromocao;
    private DisponibilidadeCatalogo disponibilidade;
    private boolean disponivelParaVenda;
    private Integer duracaoMinutos;
    private String regrasObservacoes;
    private String tags;
    private boolean destaque;
    private String sku;
    private boolean controlarEstoque;
    private Integer estoqueAtual;
    private Integer estoqueTotal;
    private String fornecedor;
    private String imagemPrincipalUrl;
    private List<CatalogoVariacaoResponseDTO> variacoes = new ArrayList<>();
    private List<CatalogoImagemResponseDTO> imagens = new ArrayList<>();
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public CatalogoItemResponseDTO() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getAssistenteId() {
        return assistenteId;
    }

    public void setAssistenteId(UUID assistenteId) {
        this.assistenteId = assistenteId;
    }

    public TipoItemCatalogo getTipo() {
        return tipo;
    }

    public void setTipo(TipoItemCatalogo tipo) {
        this.tipo = tipo;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getDescricao() {
        return descricao;
    }

    public void setDescricao(String descricao) {
        this.descricao = descricao;
    }

    public String getCategoria() {
        return categoria;
    }

    public void setCategoria(String categoria) {
        this.categoria = categoria;
    }

    public BigDecimal getPreco() {
        return preco;
    }

    public void setPreco(BigDecimal preco) {
        this.preco = preco;
    }

    public BigDecimal getPrecoPromocional() {
        return precoPromocional;
    }

    public void setPrecoPromocional(BigDecimal precoPromocional) {
        this.precoPromocional = precoPromocional;
    }

    public LocalDateTime getPromocaoInicio() {
        return promocaoInicio;
    }

    public void setPromocaoInicio(LocalDateTime promocaoInicio) {
        this.promocaoInicio = promocaoInicio;
    }

    public LocalDateTime getPromocaoFim() {
        return promocaoFim;
    }

    public void setPromocaoFim(LocalDateTime promocaoFim) {
        this.promocaoFim = promocaoFim;
    }

    public BigDecimal getPrecoVigente() {
        return precoVigente;
    }

    public void setPrecoVigente(BigDecimal precoVigente) {
        this.precoVigente = precoVigente;
    }

    public boolean isEmPromocao() {
        return emPromocao;
    }

    public void setEmPromocao(boolean emPromocao) {
        this.emPromocao = emPromocao;
    }

    public DisponibilidadeCatalogo getDisponibilidade() {
        return disponibilidade;
    }

    public void setDisponibilidade(DisponibilidadeCatalogo disponibilidade) {
        this.disponibilidade = disponibilidade;
    }

    public boolean isDisponivelParaVenda() {
        return disponivelParaVenda;
    }

    public void setDisponivelParaVenda(boolean disponivelParaVenda) {
        this.disponivelParaVenda = disponivelParaVenda;
    }

    public Integer getDuracaoMinutos() {
        return duracaoMinutos;
    }

    public void setDuracaoMinutos(Integer duracaoMinutos) {
        this.duracaoMinutos = duracaoMinutos;
    }

    public String getRegrasObservacoes() {
        return regrasObservacoes;
    }

    public void setRegrasObservacoes(String regrasObservacoes) {
        this.regrasObservacoes = regrasObservacoes;
    }

    public String getTags() {
        return tags;
    }

    public void setTags(String tags) {
        this.tags = tags;
    }

    public boolean isDestaque() {
        return destaque;
    }

    public void setDestaque(boolean destaque) {
        this.destaque = destaque;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public boolean isControlarEstoque() {
        return controlarEstoque;
    }

    public void setControlarEstoque(boolean controlarEstoque) {
        this.controlarEstoque = controlarEstoque;
    }

    public Integer getEstoqueAtual() {
        return estoqueAtual;
    }

    public void setEstoqueAtual(Integer estoqueAtual) {
        this.estoqueAtual = estoqueAtual;
    }

    public Integer getEstoqueTotal() {
        return estoqueTotal;
    }

    public void setEstoqueTotal(Integer estoqueTotal) {
        this.estoqueTotal = estoqueTotal;
    }

    public String getFornecedor() {
        return fornecedor;
    }

    public void setFornecedor(String fornecedor) {
        this.fornecedor = fornecedor;
    }

    public String getImagemPrincipalUrl() {
        return imagemPrincipalUrl;
    }

    public void setImagemPrincipalUrl(String imagemPrincipalUrl) {
        this.imagemPrincipalUrl = imagemPrincipalUrl;
    }

    public List<CatalogoVariacaoResponseDTO> getVariacoes() {
        return variacoes;
    }

    public void setVariacoes(List<CatalogoVariacaoResponseDTO> variacoes) {
        this.variacoes = variacoes != null ? variacoes : new ArrayList<>();
    }

    public List<CatalogoImagemResponseDTO> getImagens() {
        return imagens;
    }

    public void setImagens(List<CatalogoImagemResponseDTO> imagens) {
        this.imagens = imagens != null ? imagens : new ArrayList<>();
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
