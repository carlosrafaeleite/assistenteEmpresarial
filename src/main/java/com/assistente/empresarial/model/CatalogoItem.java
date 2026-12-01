package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "catalogo_item")
public class CatalogoItem {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assistente_id", nullable = false)
    private Assistente assistente;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoItemCatalogo tipo = TipoItemCatalogo.PRODUTO;

    @Column(nullable = false, length = 180)
    private String nome;

    @Column(columnDefinition = "TEXT")
    private String descricao;

    @Column(length = 120)
    private String categoria;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal preco = BigDecimal.ZERO;

    @Column(name = "preco_promocional", precision = 12, scale = 2)
    private BigDecimal precoPromocional;

    @Column(name = "promocao_inicio")
    private LocalDateTime promocaoInicio;

    @Column(name = "promocao_fim")
    private LocalDateTime promocaoFim;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DisponibilidadeCatalogo disponibilidade = DisponibilidadeCatalogo.ATIVO;

    @Column(name = "duracao_minutos")
    private Integer duracaoMinutos;

    @Column(name = "regras_observacoes", columnDefinition = "TEXT")
    private String regrasObservacoes;

    @Column(length = 500)
    private String tags;

    @Column(nullable = false)
    private Boolean destaque = false;

    @Column(length = 80)
    private String sku;

    @Column(name = "controlar_estoque", nullable = false)
    private Boolean controlarEstoque = false;

    @Column(name = "estoque_atual")
    private Integer estoqueAtual;

    @Column(length = 160)
    private String fornecedor;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("nome ASC")
    private List<CatalogoItemVariacao> variacoes = new ArrayList<>();

    @OneToMany(mappedBy = "item", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("principal DESC, ordem ASC, createdAt ASC")
    private List<CatalogoItemImagem> imagens = new ArrayList<>();

    public CatalogoItem() {
    }

    public boolean isEmPromocao() {
        return isEmPromocao(LocalDateTime.now());
    }

    public boolean isEmPromocao(LocalDateTime referencia) {
        if (precoPromocional == null || precoPromocional.compareTo(BigDecimal.ZERO) < 0) {
            return false;
        }
        if (preco != null && precoPromocional.compareTo(preco) >= 0) {
            return false;
        }
        LocalDateTime agora = referencia != null ? referencia : LocalDateTime.now();
        if (promocaoInicio != null && agora.isBefore(promocaoInicio)) {
            return false;
        }
        if (promocaoFim != null && agora.isAfter(promocaoFim)) {
            return false;
        }
        return true;
    }

    public BigDecimal getPrecoVigente() {
        return isEmPromocao() ? precoPromocional : (preco != null ? preco : BigDecimal.ZERO);
    }

    public boolean isControlarEstoqueAtivo() {
        return Boolean.TRUE.equals(controlarEstoque);
    }

    public Integer calcularEstoqueTotal(List<CatalogoItemVariacao> variacoesCarregadas) {
        if (tipo == TipoItemCatalogo.SERVICO && !isControlarEstoqueAtivo()) {
            return null;
        }
        if (variacoesCarregadas != null && !variacoesCarregadas.isEmpty()) {
            int soma = 0;
            boolean algumaComEstoque = false;
            for (CatalogoItemVariacao v : variacoesCarregadas) {
                if (Boolean.TRUE.equals(v.getAtivo()) && v.getEstoqueAtual() != null) {
                    soma += Math.max(0, v.getEstoqueAtual());
                    algumaComEstoque = true;
                }
            }
            if (algumaComEstoque) {
                return soma;
            }
        }
        return estoqueAtual;
    }

    public boolean isDisponivelParaVenda(List<CatalogoItemVariacao> variacoesCarregadas) {
        if (disponibilidade != DisponibilidadeCatalogo.ATIVO) {
            return false;
        }
        if (isControlarEstoqueAtivo()) {
            Integer total = calcularEstoqueTotal(variacoesCarregadas);
            return total != null && total > 0;
        }
        return true;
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

    public Assistente getAssistente() {
        return assistente;
    }

    public void setAssistente(Assistente assistente) {
        this.assistente = assistente;
    }

    public TipoItemCatalogo getTipo() {
        return tipo;
    }

    public void setTipo(TipoItemCatalogo tipo) {
        this.tipo = tipo != null ? tipo : TipoItemCatalogo.PRODUTO;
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
        this.preco = preco != null ? preco : BigDecimal.ZERO;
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
        this.disponibilidade = disponibilidade != null ? disponibilidade : DisponibilidadeCatalogo.ATIVO;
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
        return Boolean.TRUE.equals(destaque);
    }

    public void setDestaque(Boolean destaque) {
        this.destaque = Boolean.TRUE.equals(destaque);
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public Boolean getControlarEstoque() {
        return Boolean.TRUE.equals(controlarEstoque);
    }

    public void setControlarEstoque(Boolean controlarEstoque) {
        this.controlarEstoque = Boolean.TRUE.equals(controlarEstoque);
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

    public List<CatalogoItemVariacao> getVariacoes() {
        return variacoes;
    }

    public void setVariacoes(List<CatalogoItemVariacao> variacoes) {
        this.variacoes = variacoes != null ? variacoes : new ArrayList<>();
    }

    public List<CatalogoItemImagem> getImagens() {
        return imagens;
    }

    public void setImagens(List<CatalogoItemImagem> imagens) {
        this.imagens = imagens != null ? imagens : new ArrayList<>();
    }
}
