package com.assistente.empresarial.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "catalogo_item_variacao")
public class CatalogoItemVariacao {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private CatalogoItem item;

    @Column(nullable = false, length = 160)
    private String nome;

    @Column(name = "atributos_json", columnDefinition = "TEXT")
    private String atributosJson;

    @Column(length = 80)
    private String sku;

    @Column(name = "preco_override", precision = 12, scale = 2)
    private BigDecimal precoOverride;

    @Column(name = "preco_promocional_override", precision = 12, scale = 2)
    private BigDecimal precoPromocionalOverride;

    @Column(name = "estoque_atual")
    private Integer estoqueAtual;

    @Column(nullable = false)
    private Boolean ativo = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public CatalogoItemVariacao() {
    }

    public BigDecimal resolverPrecoVigente(CatalogoItem itemPai) {
        if (precoPromocionalOverride != null && precoPromocionalOverride.compareTo(BigDecimal.ZERO) >= 0) {
            BigDecimal base = precoOverride != null ? precoOverride : (itemPai != null ? itemPai.getPreco() : null);
            if (base == null || precoPromocionalOverride.compareTo(base) < 0) {
                return precoPromocionalOverride;
            }
        }
        if (precoOverride != null) {
            return precoOverride;
        }
        return itemPai != null ? itemPai.getPrecoVigente() : BigDecimal.ZERO;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getEmpresaId() {
        return empresaId;
    }

    public void setEmpresaId(UUID empresaId) {
        this.empresaId = empresaId;
    }

    public CatalogoItem getItem() {
        return item;
    }

    public void setItem(CatalogoItem item) {
        this.item = item;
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
        return Boolean.TRUE.equals(ativo);
    }

    public void setAtivo(Boolean ativo) {
        this.ativo = Boolean.TRUE.equals(ativo);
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
