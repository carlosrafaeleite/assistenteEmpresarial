package com.assistente.empresarial.model;

import com.assistente.empresarial.enuns.PlanoEmpresa;
import com.assistente.empresarial.enuns.StatusPedidoPagamento;
import com.assistente.empresarial.enuns.TipoPedidoPagamento;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "pedido_pagamento")
public class PedidoPagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 40)
    private TipoPedidoPagamento tipo;

    @Column(name = "codigo_pacote", nullable = false, length = 50)
    private String codigoPacote;

    @Enumerated(EnumType.STRING)
    @Column(name = "plano_alvo", length = 40)
    private PlanoEmpresa planoAlvo;

    @Column(name = "tokens_creditados", nullable = false)
    private long tokensCreditados;

    @Column(name = "valor_brl", nullable = false, precision = 12, scale = 2)
    private BigDecimal valorBrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private StatusPedidoPagamento status = StatusPedidoPagamento.PENDENTE;

    @Column(name = "referencia_externa", nullable = false, unique = true, length = 120)
    private String referenciaExterna;

    @Column(name = "mercado_pago_preference_id", length = 120)
    private String mercadoPagoPreferenceId;

    @Column(name = "mercado_pago_payment_id", unique = true, length = 120)
    private String mercadoPagoPaymentId;

    @Column(name = "checkout_url", length = 600)
    private String checkoutUrl;

    @Column(name = "solicitado_por_email", length = 200)
    private String solicitadoPorEmail;

    @Column(name = "aprovado_em")
    private LocalDateTime aprovadoEm;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public PedidoPagamento() {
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

    public TipoPedidoPagamento getTipo() {
        return tipo;
    }

    public void setTipo(TipoPedidoPagamento tipo) {
        this.tipo = tipo;
    }

    public String getCodigoPacote() {
        return codigoPacote;
    }

    public void setCodigoPacote(String codigoPacote) {
        this.codigoPacote = codigoPacote;
    }

    public PlanoEmpresa getPlanoAlvo() {
        return planoAlvo;
    }

    public void setPlanoAlvo(PlanoEmpresa planoAlvo) {
        this.planoAlvo = planoAlvo;
    }

    public long getTokensCreditados() {
        return tokensCreditados;
    }

    public void setTokensCreditados(long tokensCreditados) {
        this.tokensCreditados = tokensCreditados;
    }

    public BigDecimal getValorBrl() {
        return valorBrl;
    }

    public void setValorBrl(BigDecimal valorBrl) {
        this.valorBrl = valorBrl;
    }

    public StatusPedidoPagamento getStatus() {
        return status;
    }

    public void setStatus(StatusPedidoPagamento status) {
        this.status = status;
    }

    public String getReferenciaExterna() {
        return referenciaExterna;
    }

    public void setReferenciaExterna(String referenciaExterna) {
        this.referenciaExterna = referenciaExterna;
    }

    public String getMercadoPagoPreferenceId() {
        return mercadoPagoPreferenceId;
    }

    public void setMercadoPagoPreferenceId(String mercadoPagoPreferenceId) {
        this.mercadoPagoPreferenceId = mercadoPagoPreferenceId;
    }

    public String getMercadoPagoPaymentId() {
        return mercadoPagoPaymentId;
    }

    public void setMercadoPagoPaymentId(String mercadoPagoPaymentId) {
        this.mercadoPagoPaymentId = mercadoPagoPaymentId;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public void setCheckoutUrl(String checkoutUrl) {
        this.checkoutUrl = checkoutUrl;
    }

    public String getSolicitadoPorEmail() {
        return solicitadoPorEmail;
    }

    public void setSolicitadoPorEmail(String solicitadoPorEmail) {
        this.solicitadoPorEmail = solicitadoPorEmail;
    }

    public LocalDateTime getAprovadoEm() {
        return aprovadoEm;
    }

    public void setAprovadoEm(LocalDateTime aprovadoEm) {
        this.aprovadoEm = aprovadoEm;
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
