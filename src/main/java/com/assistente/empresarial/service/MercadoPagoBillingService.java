package com.assistente.empresarial.service;

import com.assistente.empresarial.enuns.PlanoEmpresa;
import com.assistente.empresarial.enuns.StatusPedidoPagamento;
import com.assistente.empresarial.enuns.TipoPedidoPagamento;
import com.assistente.empresarial.enuns.TipoTransacaoCredito;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.CreditoTransacao;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.PedidoPagamento;
import com.assistente.empresarial.repository.CreditoTransacaoRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.PedidoPagamentoRepository;
import com.assistente.empresarial.security.TenantContext;
import com.mercadopago.MercadoPagoConfig;
import com.mercadopago.client.payment.PaymentClient;
import com.mercadopago.client.preference.PreferenceBackUrlsRequest;
import com.mercadopago.client.preference.PreferenceClient;
import com.mercadopago.client.preference.PreferenceItemRequest;
import com.mercadopago.client.preference.PreferenceRequest;
import com.mercadopago.resources.payment.Payment;
import com.mercadopago.resources.preference.Preference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Serviço de Monetização via Mercado Pago (Checkout Pro + Webhook Idempotente com validação HMAC-SHA256).
 * - Tabela de preços controlada exclusivamente no servidor (nunca confia em valor enviado pelo cliente).
 * - Webhooks validados via assinatura HMAC (x-signature) + consulta ativa do pagamento na API do Mercado Pago.
 * - Idempotência estrita via mercadoPagoPaymentId único e verificação de status APROVADO.
 */
@Service
public class MercadoPagoBillingService {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoBillingService.class);

    public record PacoteComercial(
            String codigo,
            String titulo,
            String descricao,
            TipoPedidoPagamento tipo,
            PlanoEmpresa planoAlvo,
            long tokensCreditados,
            BigDecimal valorBrl
    ) {}

    public record CheckoutGatewayResult(String preferenceId, String checkoutUrl) {}

    public record PaymentStatusSnapshot(String paymentId, String status, String externalReference) {}

    public interface MercadoPagoGateway {
        CheckoutGatewayResult criarPreferencia(PedidoPagamento pedido, PacoteComercial pacote,
                                               String accessToken, String frontendUrl, String webhookUrl);
        PaymentStatusSnapshot consultarPagamento(String paymentId, String accessToken);
    }

    private static final Map<String, PacoteComercial> CATALOGO = new LinkedHashMap<>();

    static {
        CATALOGO.put("PLANO_START", new PacoteComercial(
                "PLANO_START",
                "Plano Start — 1.000 interações/mês",
                "Até 1.000 interações/mês (~150 atendimentos), 1 assistente, até 3 documentos (30 MB) e transbordo humano",
                TipoPedidoPagamento.UPGRADE_PLANO,
                PlanoEmpresa.START,
                PlanoEmpresa.START.getLimiteInteracoesMensal(),
                PlanoEmpresa.START.getPrecoMensalBrl()
        ));
        CATALOGO.put("PLANO_PROFISSIONAL", new PacoteComercial(
                "PLANO_PROFISSIONAL",
                "Plano Profissional — 3.000 interações/mês",
                "Até 3.000 interações/mês (~450 atendimentos), até 3 assistentes, 10 documentos (100 MB), Agenda + Google Calendar e todos os canais",
                TipoPedidoPagamento.UPGRADE_PLANO,
                PlanoEmpresa.PROFISSIONAL,
                PlanoEmpresa.PROFISSIONAL.getLimiteInteracoesMensal(),
                PlanoEmpresa.PROFISSIONAL.getPrecoMensalBrl()
        ));
        CATALOGO.put("PLANO_EMPRESARIAL", new PacoteComercial(
                "PLANO_EMPRESARIAL",
                "Plano Empresarial — 10.000 interações/mês",
                "Até 10.000 interações/mês (~1.500 atendimentos), até 10 assistentes, 30 documentos (300 MB) e suporte prioritário",
                TipoPedidoPagamento.UPGRADE_PLANO,
                PlanoEmpresa.EMPRESARIAL,
                PlanoEmpresa.EMPRESARIAL.getLimiteInteracoesMensal(),
                PlanoEmpresa.EMPRESARIAL.getPrecoMensalBrl()
        ));
        CATALOGO.put("EXTRA_1000", new PacoteComercial(
                "EXTRA_1000",
                "Pacote Extra +1.000 Interações",
                "Adiciona +1.000 interações extras imediatamente ao saldo da sua empresa",
                TipoPedidoPagamento.RECARGA_CREDITOS,
                null,
                1_000L,
                new BigDecimal("39.90")
        ));
        CATALOGO.put("EXTRA_3000", new PacoteComercial(
                "EXTRA_3000",
                "Pacote Extra +3.000 Interações",
                "Adiciona +3.000 interações extras imediatamente ao saldo da sua empresa",
                TipoPedidoPagamento.RECARGA_CREDITOS,
                null,
                3_000L,
                new BigDecimal("99.90")
        ));
    }

    private final EmpresaRepository empresaRepository;
    private final PedidoPagamentoRepository pedidoRepository;
    private final CreditoTransacaoRepository creditoTransacaoRepository;
    private final MercadoPagoGateway gateway;

    @Value("${mercadopago.access-token:}")
    private String accessToken = "";

    @Value("${mercadopago.webhook-secret:}")
    private String webhookSecret = "";

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl = "http://localhost:5173";

    @Value("${app.public-api.url:}")
    private String publicApiUrl = "";

    @Autowired
    public MercadoPagoBillingService(EmpresaRepository empresaRepository,
                                     PedidoPagamentoRepository pedidoRepository,
                                     @Autowired(required = false) CreditoTransacaoRepository creditoTransacaoRepository) {
        this(empresaRepository, pedidoRepository, creditoTransacaoRepository, new SdkMercadoPagoGateway());
    }

    public MercadoPagoBillingService(EmpresaRepository empresaRepository,
                                     PedidoPagamentoRepository pedidoRepository,
                                     CreditoTransacaoRepository creditoTransacaoRepository,
                                     MercadoPagoGateway gateway) {
        this.empresaRepository = empresaRepository;
        this.pedidoRepository = pedidoRepository;
        this.creditoTransacaoRepository = creditoTransacaoRepository;
        this.gateway = gateway;
    }

    private String normalizarCodigoPacote(String codigo) {
        String norm = codigo.trim().toUpperCase();
        return switch (norm) {
            case "UPGRADE_EMPRESARIAL", "EMPRESARIAL" -> "PLANO_EMPRESARIAL";
            case "START" -> "PLANO_START";
            case "PROFISSIONAL", "PRO" -> "PLANO_PROFISSIONAL";
            case "PACK_100K" -> "EXTRA_1000";
            case "PACK_500K", "PACK_2M" -> "EXTRA_3000";
            default -> norm;
        };
    }

    public List<PacoteComercial> listarCatalogoComercial() {
        return List.copyOf(CATALOGO.values());
    }

    public List<PedidoPagamento> listarPedidosEmpresaAtual() {
        UUID empresaId = exigirTenantAtual();
        return pedidoRepository.findByEmpresaIdOrderByCreatedAtDesc(empresaId);
    }

    @Transactional
    public PedidoPagamento criarCheckout(String codigoPacote) {
        if (codigoPacote == null || codigoPacote.isBlank()) {
            throw new BusinessException("Informe o código do pacote desejado (ex: PLANO_START, PLANO_PROFISSIONAL, PLANO_EMPRESARIAL, EXTRA_1000, EXTRA_3000).");
        }
        String codigoNormalizado = normalizarCodigoPacote(codigoPacote);
        PacoteComercial pacote = CATALOGO.get(codigoNormalizado);
        if (pacote == null) {
            throw new BusinessException("Código de pacote inválido: " + codigoPacote);
        }

        if (accessToken == null || accessToken.isBlank() || accessToken.contains("seu-token")) {
            throw new BusinessException("Gateway Mercado Pago não configurado no servidor (defina MERCADOPAGO_ACCESS_TOKEN).");
        }

        UUID empresaId = exigirTenantAtual();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        PedidoPagamento pedido = new PedidoPagamento();
        pedido.setEmpresaId(empresa.getId());
        pedido.setTipo(pacote.tipo());
        pedido.setCodigoPacote(pacote.codigo());
        pedido.setPlanoAlvo(pacote.planoAlvo());
        pedido.setTokensCreditados(pacote.tokensCreditados());
        pedido.setValorBrl(pacote.valorBrl());
        pedido.setStatus(StatusPedidoPagamento.PENDENTE);
        pedido.setReferenciaExterna("aifast-" + empresa.getId() + "-" + UUID.randomUUID());
        pedido.setSolicitadoPorEmail(obterEmailAtual(empresa.getEmail()));

        String webhookUrl = (publicApiUrl != null && !publicApiUrl.isBlank())
                ? publicApiUrl.replaceAll("/+$", "") + "/api/billing/webhook/mercadopago"
                : null;

        CheckoutGatewayResult result = gateway.criarPreferencia(pedido, pacote, accessToken.trim(), frontendUrl, webhookUrl);
        pedido.setMercadoPagoPreferenceId(result.preferenceId());
        pedido.setCheckoutUrl(result.checkoutUrl());

        return pedidoRepository.save(pedido);
    }

    /**
     * Valida a assinatura HMAC-SHA256 enviada pelo Mercado Pago no header x-signature.
     * Formato padrão MP: "ts=1700000000,v1=<hex>" sobre o manifest "id:<dataId>;request-id:<xRequestId>;ts:<ts>;".
     */
    public void validarAssinaturaWebhook(String xSignature, String xRequestId, String dataId) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            log.warn("mercadopago.webhook-secret não configurado; validação HMAC ignorada (configure em produção!).");
            return;
        }
        if (xSignature == null || xSignature.isBlank()) {
            throw new AccessDeniedException("Assinatura x-signature ausente no webhook do Mercado Pago.");
        }

        String ts = null;
        String v1 = null;
        for (String part : xSignature.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2) {
                if ("ts".equalsIgnoreCase(kv[0].trim())) ts = kv[1].trim();
                if ("v1".equalsIgnoreCase(kv[0].trim())) v1 = kv[1].trim();
            }
        }
        if (ts == null || v1 == null) {
            throw new AccessDeniedException("Formato inválido do header x-signature.");
        }

        StringBuilder manifest = new StringBuilder();
        if (dataId != null && !dataId.isBlank()) {
            manifest.append("id:").append(dataId.trim().toLowerCase()).append(";");
        }
        if (xRequestId != null && !xRequestId.isBlank()) {
            manifest.append("request-id:").append(xRequestId.trim()).append(";");
        }
        manifest.append("ts:").append(ts).append(";");

        String esperado = hmacSha256Hex(manifest.toString(), webhookSecret.trim());
        boolean valido = MessageDigest.isEqual(
                esperado.getBytes(StandardCharsets.UTF_8),
                v1.toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
        if (!valido) {
            throw new AccessDeniedException("Assinatura HMAC do webhook do Mercado Pago inválida.");
        }
    }

    /**
     * Processa notificação de pagamento de forma 100% idempotente.
     */
    @Transactional
    public Map<String, Object> processarNotificacaoPagamento(String paymentId, String xSignature, String xRequestId) {
        if (paymentId == null || paymentId.isBlank()) {
            return Map.of("processado", false, "motivo", "paymentId ausente");
        }
        validarAssinaturaWebhook(xSignature, xRequestId, paymentId);

        // Idempotência 1: já processamos exatamente este paymentId do Mercado Pago?
        Optional<PedidoPagamento> jaProcessadoOpt = pedidoRepository.findByMercadoPagoPaymentId(paymentId.trim());
        if (jaProcessadoOpt.isPresent() && jaProcessadoOpt.get().getStatus() == StatusPedidoPagamento.APROVADO) {
            return Map.of(
                    "processado", true,
                    "idempotente", true,
                    "pedidoId", jaProcessadoOpt.get().getId(),
                    "status", StatusPedidoPagamento.APROVADO.name()
            );
        }

        if (accessToken == null || accessToken.isBlank() || accessToken.contains("seu-token")) {
            throw new BusinessException("MERCADOPAGO_ACCESS_TOKEN não configurado para consultar pagamento.");
        }

        // Consulta ativa na API oficial do Mercado Pago (nunca confia apenas no payload do webhook)
        PaymentStatusSnapshot payment = gateway.consultarPagamento(paymentId.trim(), accessToken.trim());
        if (payment == null || payment.externalReference() == null || payment.externalReference().isBlank()) {
            return Map.of("processado", false, "motivo", "Pagamento sem external_reference");
        }

        PedidoPagamento pedido = pedidoRepository.findByReferenciaExterna(payment.externalReference())
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado para referência: " + payment.externalReference()));

        // Idempotência 2: o pedido já estava aprovado?
        if (pedido.getStatus() == StatusPedidoPagamento.APROVADO) {
            return Map.of(
                    "processado", true,
                    "idempotente", true,
                    "pedidoId", pedido.getId(),
                    "status", StatusPedidoPagamento.APROVADO.name()
            );
        }

        String mpStatus = payment.status() != null ? payment.status().trim().toLowerCase() : "";
        pedido.setMercadoPagoPaymentId(payment.paymentId());
        pedido.setUpdatedAt(LocalDateTime.now());

        switch (mpStatus) {
            case "approved" -> {
                Empresa empresa = empresaRepository.findById(pedido.getEmpresaId())
                        .orElseThrow(() -> new ResourceNotFoundException("Empresa do pedido não encontrada."));

                long saldoAnterior = empresa.getInteracoesDisponiveis();
                if (pedido.getTipo() == TipoPedidoPagamento.UPGRADE_PLANO && pedido.getPlanoAlvo() != null) {
                    LocalDateTime agora = LocalDateTime.now();
                    boolean renovacaoAntecipada = empresa.getCicloRenovaEm() != null
                            && empresa.getCicloRenovaEm().isAfter(agora);
                    LocalDateTime novoVencimento = renovacaoAntecipada
                            ? empresa.getCicloRenovaEm().plusDays(30)
                            : agora.plusDays(30);
                    empresa.setPlano(pedido.getPlanoAlvo());
                    empresa.setLimiteAssistentes(Math.max(empresa.getLimiteAssistentes(), pedido.getPlanoAlvo().getMaxAssistentes()));
                    empresa.setInteracoesConsumidasCiclo(0L);
                    empresa.setCicloRenovaEm(novoVencimento);
                }
                if (pedido.getTokensCreditados() > 0) {
                    empresa.setInteracoesDisponiveis(saldoAnterior + pedido.getTokensCreditados());
                }
                empresa.setUpdatedAt(LocalDateTime.now());
                empresaRepository.save(empresa);

                pedido.setStatus(StatusPedidoPagamento.APROVADO);
                pedido.setAprovadoEm(LocalDateTime.now());
                pedidoRepository.save(pedido);

                if (creditoTransacaoRepository != null) {
                    TipoTransacaoCredito tipoTx = pedido.getTipo() == TipoPedidoPagamento.UPGRADE_PLANO
                            ? TipoTransacaoCredito.PLANO_UPGRADE
                            : TipoTransacaoCredito.RECARGA_CLIENTE;
                    creditoTransacaoRepository.save(new CreditoTransacao(
                            empresa.getId(),
                            empresa.getNome(),
                            tipoTx,
                            pedido.getTokensCreditados(),
                            saldoAnterior,
                            empresa.getCreditosTokens(),
                            "Pagamento Mercado Pago aprovado (#" + payment.paymentId() + " - " + pedido.getCodigoPacote() + ")",
                            pedido.getSolicitadoPorEmail() != null ? pedido.getSolicitadoPorEmail() : "mercadopago-webhook"
                    ));
                }

                log.info("Pagamento MP aprovado e creditado: empresa={} pacote={} tokens={} mpPaymentId={}",
                        empresa.getId(), pedido.getCodigoPacote(), pedido.getTokensCreditados(), payment.paymentId());
            }
            case "rejected" -> {
                pedido.setStatus(StatusPedidoPagamento.REJEITADO);
                pedidoRepository.save(pedido);
            }
            case "cancelled" -> {
                pedido.setStatus(StatusPedidoPagamento.CANCELADO);
                pedidoRepository.save(pedido);
            }
            case "refunded", "charged_back" -> {
                pedido.setStatus(StatusPedidoPagamento.REEMBOLSADO);
                pedidoRepository.save(pedido);
            }
            default -> {
                pedidoRepository.save(pedido);
            }
        }

        return Map.of(
                "processado", true,
                "idempotente", false,
                "pedidoId", pedido.getId(),
                "status", pedido.getStatus().name()
        );
    }

    public static String hmacSha256Hex(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao calcular HMAC-SHA256", e);
        }
    }

    private UUID exigirTenantAtual() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto da empresa não identificado.");
        }
        return tenantId;
    }

    private String obterEmailAtual(String fallback) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null) {
            return auth.getName();
        }
        return fallback;
    }

    /**
     * Implementação real usando o SDK oficial do Mercado Pago (com.mercadopago:sdk-java).
     */
    private static class SdkMercadoPagoGateway implements MercadoPagoGateway {

        @Override
        public CheckoutGatewayResult criarPreferencia(PedidoPagamento pedido, PacoteComercial pacote,
                                                      String accessToken, String frontendUrl, String webhookUrl) {
            try {
                MercadoPagoConfig.setAccessToken(accessToken);

                PreferenceItemRequest item = PreferenceItemRequest.builder()
                        .id(pacote.codigo())
                        .title(pacote.titulo())
                        .description(pacote.descricao())
                        .quantity(1)
                        .currencyId("BRL")
                        .unitPrice(pacote.valorBrl())
                        .build();

                String baseFront = (frontendUrl != null && !frontendUrl.isBlank())
                        ? frontendUrl.replaceAll("/+$", "")
                        : "http://localhost:5173";

                PreferenceBackUrlsRequest backUrls = PreferenceBackUrlsRequest.builder()
                        .success(baseFront + "/dashboard/plano?pagamento=sucesso")
                        .pending(baseFront + "/dashboard/plano?pagamento=pendente")
                        .failure(baseFront + "/dashboard/plano?pagamento=falha")
                        .build();

                PreferenceRequest.PreferenceRequestBuilder reqBuilder = PreferenceRequest.builder()
                        .items(List.of(item))
                        .externalReference(pedido.getReferenciaExterna())
                        .backUrls(backUrls)
                        .autoReturn("approved");

                if (webhookUrl != null && !webhookUrl.isBlank()) {
                    reqBuilder.notificationUrl(webhookUrl);
                }

                Preference preference = new PreferenceClient().create(reqBuilder.build());
                String url = preference.getInitPoint() != null ? preference.getInitPoint() : preference.getSandboxInitPoint();
                return new CheckoutGatewayResult(preference.getId(), url);
            } catch (Exception e) {
                throw new BusinessException("Erro ao criar checkout no Mercado Pago: " + e.getMessage());
            }
        }

        @Override
        public PaymentStatusSnapshot consultarPagamento(String paymentId, String accessToken) {
            try {
                MercadoPagoConfig.setAccessToken(accessToken);
                Payment payment = new PaymentClient().get(Long.parseLong(paymentId));
                if (payment == null) {
                    return null;
                }
                return new PaymentStatusSnapshot(
                        String.valueOf(payment.getId()),
                        payment.getStatus(),
                        payment.getExternalReference()
                );
            } catch (Exception e) {
                throw new BusinessException("Erro ao consultar pagamento no Mercado Pago: " + e.getMessage());
            }
        }
    }
}
