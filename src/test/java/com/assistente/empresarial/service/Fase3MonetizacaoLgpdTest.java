package com.assistente.empresarial.service;

import com.assistente.empresarial.enuns.PlanoEmpresa;
import com.assistente.empresarial.enuns.StatusPedidoPagamento;
import com.assistente.empresarial.enuns.TipoPedidoPagamento;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.*;
import com.assistente.empresarial.repository.*;
import com.assistente.empresarial.security.TenantContext;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class Fase3MonetizacaoLgpdTest {

    @Mock
    private EmpresaRepository empresaRepository;

    @Mock
    private PedidoPagamentoRepository pedidoRepository;

    @Mock
    private CreditoTransacaoRepository creditoTransacaoRepository;

    @Mock
    private MercadoPagoBillingService.MercadoPagoGateway mpGateway;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private AssistenteRepository assistenteRepository;

    @Mock
    private DocumentoRepository documentoRepository;

    @Mock
    private ConversaRepository conversaRepository;

    @Mock
    private MensagemRepository mensagemRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private PromptCacheService promptCacheService;

    @Mock
    private EmbeddingStore<TextSegment> embeddingStore;

    @Mock
    private LgpdSolicitacaoLogRepository lgpdLogRepository;

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("[Fase 3 - Mercado Pago] Deve criar checkout com preço oficial do servidor, validar HMAC e garantir idempotência no webhook")
    void deveProcessarCheckoutEWebhookIdempotenteMercadoPago() {
        UUID empresaId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("Loja Teste");
        empresa.setEmail("dono@lojateste.com");
        empresa.setPlano(PlanoEmpresa.SIMPLES);
        empresa.setInteracoesDisponiveis(100L);

        MercadoPagoBillingService billing = new MercadoPagoBillingService(
                empresaRepository, pedidoRepository, creditoTransacaoRepository, mpGateway);
        ReflectionTestUtils.setField(billing, "accessToken", "APP_USR-valid-token-prod");
        ReflectionTestUtils.setField(billing, "webhookSecret", "segredo-webhook-mp-2026");

        // Pacote inexistente deve falhar
        assertThrows(BusinessException.class, () -> billing.criarCheckout("PACOTE_FALSO"));

        when(empresaRepository.findById(empresaId)).thenReturn(Optional.of(empresa));
        when(mpGateway.criarPreferencia(any(), any(), any(), any(), any()))
                .thenReturn(new MercadoPagoBillingService.CheckoutGatewayResult(
                        "pref-123", "https://www.mercadopago.com.br/checkout/v1/redirect?pref_id=pref-123"));
        when(pedidoRepository.save(any(PedidoPagamento.class))).thenAnswer(inv -> {
            PedidoPagamento p = inv.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            return p;
        });

        PedidoPagamento pedido = billing.criarCheckout("UPGRADE_EMPRESARIAL");
        assertEquals(StatusPedidoPagamento.PENDENTE, pedido.getStatus());
        assertEquals(TipoPedidoPagamento.UPGRADE_PLANO, pedido.getTipo());
        assertEquals(PlanoEmpresa.EMPRESARIAL, pedido.getPlanoAlvo());
        assertEquals(10_000L, pedido.getTokensCreditados());
        assertTrue(pedido.getCheckoutUrl().contains("mercadopago.com.br"));

        // Assinatura HMAC forjada deve ser bloqueada com HTTP 403 (AccessDeniedException)
        assertThrows(AccessDeniedException.class, () ->
                billing.processarNotificacaoPagamento("987654321", "ts=1700000000,v1=assinatura_invalida", "req-1"));

        // Assinatura HMAC válida conforme manifest do Mercado Pago
        String paymentId = "987654321";
        String reqId = "req-abc-123";
        String ts = "1700000000";
        String manifest = "id:" + paymentId + ";request-id:" + reqId + ";ts:" + ts + ";";
        String v1Valida = MercadoPagoBillingService.hmacSha256Hex(manifest, "segredo-webhook-mp-2026");
        String xSignature = "ts=" + ts + ",v1=" + v1Valida;

        when(pedidoRepository.findByMercadoPagoPaymentId(paymentId)).thenReturn(Optional.empty());
        when(mpGateway.consultarPagamento(paymentId, "APP_USR-valid-token-prod"))
                .thenReturn(new MercadoPagoBillingService.PaymentStatusSnapshot(
                        paymentId, "approved", pedido.getReferenciaExterna()));
        when(pedidoRepository.findByReferenciaExterna(pedido.getReferenciaExterna()))
                .thenReturn(Optional.of(pedido));

        Map<String, Object> firstCall = billing.processarNotificacaoPagamento(paymentId, xSignature, reqId);
        assertEquals(true, firstCall.get("processado"));
        assertEquals(false, firstCall.get("idempotente"));
        assertEquals(PlanoEmpresa.EMPRESARIAL, empresa.getPlano());
        assertEquals(10_100L, empresa.getInteracoesDisponiveis());
        assertEquals(StatusPedidoPagamento.APROVADO, pedido.getStatus());

        // Reenvio duplicado do mesmo webhook NÃO pode creditar novamente (idempotência)
        when(pedidoRepository.findByMercadoPagoPaymentId(paymentId)).thenReturn(Optional.of(pedido));
        Map<String, Object> secondCall = billing.processarNotificacaoPagamento(paymentId, xSignature, reqId);
        assertEquals(true, secondCall.get("idempotente"));
        assertEquals(10_100L, empresa.getInteracoesDisponiveis(), "Saldo não pode ser duplicado em webhook repetido");
        verify(creditoTransacaoRepository, times(1)).save(any(CreditoTransacao.class));
    }

    @Test
    @DisplayName("[Fase 3 - LGPD] Deve exportar dados do titular, aplicar direito ao esquecimento e encerrar conta apagando vetores e arquivos")
    void deveExecutarFluxosCompletosLgpd() {
        UUID empresaId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);

        LgpdService lgpdService = new LgpdService(
                empresaRepository, usuarioRepository, assistenteRepository, documentoRepository,
                conversaRepository, mensagemRepository, fileStorageService, promptCacheService,
                embeddingStore, lgpdLogRepository
        );

        UUID conversaId = UUID.randomUUID();
        Conversa conversa = new Conversa();
        conversa.setId(conversaId);
        conversa.setEmpresaId(empresaId);
        conversa.setClienteNome("Maria Silva");
        conversa.setClienteEmail("maria@cliente.com");
        conversa.setClienteIdentificador("sess-maria");

        Mensagem msg = new Mensagem(conversaId, "USUARIO", "Olá, meu pedido atrasou");

        when(conversaRepository.findByEmpresaIdAndClienteEmailIgnoreCase(empresaId, "maria@cliente.com"))
                .thenReturn(List.of(conversa));
        when(mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversaId))
                .thenReturn(List.of(msg));

        // 1. Portabilidade / Exportação
        Map<String, Object> export = lgpdService.exportarDadosTitular("maria@cliente.com", null);
        assertEquals(1, export.get("totalConversas"));

        // 2. Direito ao Esquecimento
        Map<String, Object> esquecimento = lgpdService.executarDireitoEsquecimento("maria@cliente.com", null);
        assertEquals(1, esquecimento.get("conversasAnonimizadas"));
        assertEquals("[ANONIMIZADO LGPD]", conversa.getClienteNome());
        assertNull(conversa.getClienteEmail());
        verify(mensagemRepository).deleteByConversaIdIn(List.of(conversaId));

        // 3. Política de Retenção (< 7 dias deve ser bloqueado)
        assertThrows(BusinessException.class, () -> lgpdService.expurgarConversasAntigas(3));
        when(conversaRepository.findByEmpresaIdAndUpdatedAtBefore(eq(empresaId), any(LocalDateTime.class)))
                .thenReturn(List.of(conversa));
        Map<String, Object> expurgo = lgpdService.expurgarConversasAntigas(180);
        assertEquals(1, expurgo.get("conversasRemovidas"));

        // 4. Encerramento completo de conta exige confirmação explícita
        assertThrows(BusinessException.class, () -> lgpdService.encerrarContaEmpresa("errado"));

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("Empresa Encerrada Ltda");
        empresa.setEmail("contato@empresa.com");
        empresa.setSlug("empresa-x");
        empresa.setStatus(true);

        Documento doc = new Documento();
        doc.setId(UUID.randomUUID());
        doc.setEmpresaId(empresaId);
        doc.setCaminhoArquivo("s3://aifast-docs/" + empresaId + "/manual.pdf");

        Usuario usuario = new Usuario();
        usuario.setId(UUID.randomUUID());
        usuario.setEmpresaId(empresaId);
        usuario.setNome("Dono");
        usuario.setEmail("dono@empresa.com");
        usuario.setStatus(true);

        when(empresaRepository.findById(empresaId)).thenReturn(Optional.of(empresa));
        when(documentoRepository.findByEmpresaId(empresaId)).thenReturn(List.of(doc));
        when(conversaRepository.findByEmpresaIdOrderByUpdatedAtDesc(empresaId)).thenReturn(Collections.emptyList());
        when(assistenteRepository.findByEmpresaId(empresaId)).thenReturn(Collections.emptyList());
        when(usuarioRepository.findByEmpresaId(empresaId)).thenReturn(List.of(usuario));

        Map<String, Object> encerramento = lgpdService.encerrarContaEmpresa("EXCLUIR CONTA");
        assertEquals(true, encerramento.get("sucesso"));
        assertFalse(empresa.isStatus());
        assertFalse(usuario.isStatus());
        verify(fileStorageService).excluir(doc.getCaminhoArquivo());
        verify(embeddingStore).removeAll(any(Filter.class));
        verify(promptCacheService).invalidate(empresaId, null);
    }

    @Test
    @DisplayName("[Controle de Vencimento] Deve bloquear renovação gratuita, alertar 5 dias antes e somar +30 dias na renovação paga antecipada")
    void deveTravarRenovacaoGratuitaEAvisar5DiasAntesDoVencimento() {
        // 1. Plano vencido NÃO pode renovar gratuitamente
        Empresa vencida = new Empresa();
        vencida.setPlano(PlanoEmpresa.EMPRESARIAL);
        vencida.setInteracoesDisponiveis(50L);
        vencida.setCicloRenovaEm(LocalDateTime.now().minusHours(2));

        assertFalse(vencida.verificarERenovarCicloSeVencido(), "Não deve renovar ciclo gratuitamente");
        assertEquals(50L, vencida.getInteracoesDisponiveis(), "Saldo não deve ser recarregado sem pagamento");
        assertTrue(vencida.isPlanoVencido());
        assertFalse(vencida.isAvisoVencimentoProximo());
        assertEquals("VENCIDO", vencida.getStatusVencimento());
        assertEquals(0L, vencida.calcularDiasParaVencimento());

        // 2. Plano vencendo em 4 dias deve disparar alerta preventivo (janela de 5 dias)
        Empresa vencendo = new Empresa();
        vencendo.setPlano(PlanoEmpresa.PROFISSIONAL);
        vencendo.setCicloRenovaEm(LocalDateTime.now().plusDays(4));

        assertFalse(vencendo.isPlanoVencido());
        assertTrue(vencendo.isAvisoVencimentoProximo());
        assertEquals("VENCENDO", vencendo.getStatusVencimento());
        assertTrue(vencendo.calcularDiasParaVencimento() <= 5L && vencendo.calcularDiasParaVencimento() >= 1L);

        // 3. Plano com 15 dias restantes deve ficar ATIVO sem aviso
        Empresa ativa = new Empresa();
        ativa.setPlano(PlanoEmpresa.START);
        ativa.setCicloRenovaEm(LocalDateTime.now().plusDays(15));

        assertFalse(ativa.isPlanoVencido());
        assertFalse(ativa.isAvisoVencimentoProximo());
        assertEquals("ATIVO", ativa.getStatusVencimento());

        // 4. Renovação paga antecipada via Mercado Pago deve somar +30 dias ao vencimento atual (sem perder os dias restantes)
        UUID empresaId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);
        LocalDateTime vencimentoAtual = LocalDateTime.now().plusDays(4);
        vencendo.setId(empresaId);
        vencendo.setNome("Clínica Renovação");
        vencendo.setEmail("financeiro@clinica.com");
        vencendo.setInteracoesDisponiveis(200L);
        vencendo.setCicloRenovaEm(vencimentoAtual);

        MercadoPagoBillingService billing = new MercadoPagoBillingService(
                empresaRepository, pedidoRepository, creditoTransacaoRepository, mpGateway);
        ReflectionTestUtils.setField(billing, "accessToken", "APP_USR-valid-token-prod");
        ReflectionTestUtils.setField(billing, "webhookSecret", "segredo-webhook-mp-2026");

        PedidoPagamento pedido = new PedidoPagamento();
        pedido.setId(UUID.randomUUID());
        pedido.setEmpresaId(empresaId);
        pedido.setCodigoPacote("PLANO_PROFISSIONAL");
        pedido.setTipo(TipoPedidoPagamento.UPGRADE_PLANO);
        pedido.setPlanoAlvo(PlanoEmpresa.PROFISSIONAL);
        pedido.setTokensCreditados(3_000L);
        pedido.setReferenciaExterna("REF-RENOVACAO-1");
        pedido.setStatus(StatusPedidoPagamento.PENDENTE);

        String paymentId = "555666777";
        String reqId = "req-renov-1";
        String ts = "1700000100";
        String manifest = "id:" + paymentId + ";request-id:" + reqId + ";ts:" + ts + ";";
        String sig = "ts=" + ts + ",v1=" + MercadoPagoBillingService.hmacSha256Hex(manifest, "segredo-webhook-mp-2026");

        when(pedidoRepository.findByMercadoPagoPaymentId(paymentId)).thenReturn(Optional.empty());
        when(mpGateway.consultarPagamento(paymentId, "APP_USR-valid-token-prod"))
                .thenReturn(new MercadoPagoBillingService.PaymentStatusSnapshot(paymentId, "approved", "REF-RENOVACAO-1"));
        when(pedidoRepository.findByReferenciaExterna("REF-RENOVACAO-1")).thenReturn(Optional.of(pedido));
        when(empresaRepository.findById(empresaId)).thenReturn(Optional.of(vencendo));

        billing.processarNotificacaoPagamento(paymentId, sig, reqId);
        assertEquals(vencimentoAtual.plusDays(30), vencendo.getCicloRenovaEm(),
                "Renovação antecipada deve somar +30 dias sobre o vencimento atual");
        assertFalse(vencendo.isPlanoVencido());
        assertFalse(vencendo.isAvisoVencimentoProximo());
    }
}
