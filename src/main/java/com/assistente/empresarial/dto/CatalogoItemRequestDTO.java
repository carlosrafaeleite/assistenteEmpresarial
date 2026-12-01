package com.assistente.empresarial.dto;

import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class CatalogoItemRequestDTO {

    private TipoItemCatalogo tipo = TipoItemCatalogo.PRODUTO;

    @NotBlank(message = "O nome do produto ou serviço é obrigatório.")
    @Size(max = 180, message = "O nome deve ter no máximo 180 caracteres.")
    private String nome;

    private String descricao;

    @Size(max = 120, message = "A categoria deve ter no máximo 120 caracteres.")
    private String categoria;

    @NotNull(message = "O preço é obrigatório.")
    @DecimalMin(value = "0.00", message = "O preço não pode ser negativo.")
    private BigDecimal preco;

    @DecimalMin(value = "0.00", message = "O preço promocional não pode ser negativo.")
    private BigDecimal precoPromocional;

    private LocalDateTime promocaoInicio;

    private LocalDateTime promocaoFim;

    private DisponibilidadeCatalogo disponibilidade = DisponibilidadeCatalogo.ATIVO;

    @Min(value = 1, message = "A duração deve ser de pelo menos 1 minuto.")
    @Max(value = 1440, message = "A duração máxima permitida é 1440 minutos.")
    private Integer duracaoMinutos;

    private String regrasObservacoes;

    @Size(max = 500, message = "As tags devem ter no máximo 500 caracteres.")
    private String tags;

    private Boolean destaque = false;

    @Size(max = 80, message = "O código/SKU deve ter no máximo 80 caracteres.")
    private String sku;

    private Boolean controlarEstoque = false;

    @Min(value = 0, message = "O estoque não pode ser negativo.")
    private Integer estoqueAtual;

    @Size(max = 160, message = "O fornecedor deve ter no máximo 160 caracteres.")
    private String fornecedor;

    @Valid
    private List<CatalogoVariacaoRequestDTO> variacoes;

    private List<String> imagensExternas;

    public CatalogoItemRequestDTO() {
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

    public DisponibilidadeCatalogo getDisponibilidade() {
        return disponibilidade;
    }

    public void setDisponibilidade(DisponibilidadeCatalogo disponibilidade) {
        this.disponibilidade = disponibilidade;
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

    public Boolean getDestaque() {
        return destaque;
    }

    public void setDestaque(Boolean destaque) {
        this.destaque = destaque;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public Boolean getControlarEstoque() {
        return controlarEstoque;
    }

    public void setControlarEstoque(Boolean controlarEstoque) {
        this.controlarEstoque = controlarEstoque;
    }

    public Integer getEstoqueAtual() {
        return estoqueAtual;
    }

    public void setEstoqueAtual(Integer estoqueAtual) {
        this.estoqueAtual = estoqueAtual;
    }

    public String getFornecedor() {
        return fornecedor;
    }

    public void setFornecedor(String fornecedor) {
        this.fornecedor = fornecedor;
    }

    public List<CatalogoVariacaoRequestDTO> getVariacoes() {
        return variacoes;
    }

    public void setVariacoes(List<CatalogoVariacaoRequestDTO> variacoes) {
        this.variacoes = variacoes;
    }

    public List<String> getImagensExternas() {
        return imagensExternas;
    }

    public void setImagensExternas(List<String> imagensExternas) {
        this.imagensExternas = imagensExternas;
    }
}
