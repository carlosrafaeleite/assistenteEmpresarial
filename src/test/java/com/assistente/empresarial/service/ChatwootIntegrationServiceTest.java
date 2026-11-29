package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.EmpresaResponseDTO;
import com.assistente.empresarial.enuns.StatusConversa;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Mensagem;
import com.assistente.empresarial.repository.ConversaRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.MensagemRepository;
import com.assistente.empresarial.repository.UsuarioRepository;
import com.assistente.empresarial.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatwootIntegrationServiceTest {

    @Mock
    private EmpresaRepository empresaRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private ConversaRepository conversaRepository;
    @Mock
    private MensagemRepository mensagemRepository;
    @Mock
    private TelegramNotificationService telegramNotificationService;

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("[Chatwoot] Deve validar e normalizar URL, extrair protocolo e testar conexão listando Inboxes e Teams")
    void deveValidarUrlExtrairProtocoloETestarConexao() {
        List<String> urlsChamadas = new ArrayList<>();
        ChatwootIntegrationService.ChatwootTransport fakeTransport = new ChatwootIntegrationService.ChatwootTransport() {
            @Override
            public ChatwootIntegrationService.ChatwootApiResult get(String fullUrl, String apiToken) {
                urlsChamadas.add(fullUrl);
                if (fullUrl.endsWith("/inboxes")) {
                    return new ChatwootIntegrationService.ChatwootApiResult(
                            true, 200,
                            "{\"payload\":[{\"id\":7,\"name\":\"WhatsApp Oficial\",\"channel_type\":\"Channel::Whatsapp\"}]}",
                            "OK");
                }
                if (fullUrl.endsWith("/teams")) {
                    return new ChatwootIntegrationService.ChatwootApiResult(
                            true, 200,
                            "[{\"id\":3,\"name\":\"Comercial\"}]",
                            "OK");
                }
                return new ChatwootIntegrationService.ChatwootApiResult(false, 404, "", "Not Found");
            }

            @Override
            public ChatwootIntegrationService.ChatwootApiResult postJson(String fullUrl, String apiToken, String jsonBody) {
                return new ChatwootIntegrationService.ChatwootApiResult(true, 200, "{}", "OK");
            }
        };

        ChatwootIntegrationService service = new ChatwootIntegrationService(
                fakeTransport, empresaRepository, conversaRepository, mensagemRepository, telegramNotificationService);

        assertEquals("https://chat.minhaempresa.com.br",
                service.validarENormalizarUrl("https://chat.minhaempresa.com.br/app/accounts/1/dashboard"));
        assertEquals("https://app.chatwoot.com", service.validarENormalizarUrl("app.chatwoot.com/"));
        assertThrows(BusinessException.class, () -> service.validarIdNumerico("abc", "Account ID", true));

        assertEquals(Optional.of("07ca9238"),
                service.extrairProtocolo("Olá! Vim do atendimento online. (Protocolo #07ca9238)"));
        assertEquals(Optional.of("a1b2c3d4"),
                service.extrairProtocolo("Quero ajuda #A1B2C3D4"));
        assertTrue(service.extrairProtocolo("Oi, tudo bem?").isEmpty());

        var teste = service.testarConexao("https://app.chatwoot.com/", "1", "token-super-valido-123");
        assertTrue(teste.sucesso());
        assertEquals(1, teste.inboxes().size());
        assertEquals("7", teste.inboxes().get(0).id());
        assertEquals("WhatsApp Oficial", teste.inboxes().get(0).nome());
        assertEquals(1, teste.teams().size());
        assertEquals("3", teste.teams().get(0).id());
        assertEquals(2, urlsChamadas.size());
    }

    @Test
    @DisplayName("[Chatwoot] Webhook deve publicar histórico completo do Widget em Nota Privada (com idempotência) e encerrar ao resolver")
    void deveProcessarWebhookPublicarHistoricoCompletoEEncerrarAoResolver() {
        UUID empresaId = UUID.randomUUID();
        UUID conversaId = UUID.fromString("07ca9238-1111-2222-3333-444444444444");

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("MandesTech");
        empresa.setSlug("mandestech");
        empresa.setChatwootUrl("https://chat.mandestech.com.br");
        empresa.setChatwootAccountId("2");
        empresa.setChatwootInboxId("7");
        empresa.setChatwootApiToken("cw-token-1234567890");
        empresa.setChatwootTeamId("4");
        empresa.setChatwootWebhookSecret("segredo-super-forte-123");
        empresa.setChatwootAtivo(true);

        Conversa conversa = new Conversa();
        conversa.setId(conversaId);
        conversa.setEmpresaId(empresaId);
        conversa.setClienteNome("Rafael");
        conversa.setClienteEmail("rafael@empresa.com");
        conversa.setCanal("WIDGET");
        conversa.setStatus(StatusConversa.TRANSFERIDO_WHATSAPP);
        conversa.setResumoTransbordo("Cliente Rafael perguntou sobre planos e solicitou falar com humano.");

        List<Mensagem> historico = List.of(
                new Mensagem(conversaId, "USUARIO", "Oi, quais planos vocês têm?"),
                new Mensagem(conversaId, "ASSISTENTE", "Temos os planos Simples e Empresarial."),
                new Mensagem(conversaId, "USUARIO", "Quero falar com um atendente")
        );

        Map<String, String> postsRecebidos = new LinkedHashMap<>();
        ChatwootIntegrationService.ChatwootTransport fakeTransport = new ChatwootIntegrationService.ChatwootTransport() {
            @Override
            public ChatwootIntegrationService.ChatwootApiResult get(String fullUrl, String apiToken) {
                return new ChatwootIntegrationService.ChatwootApiResult(true, 200, "{}", "OK");
            }

            @Override
            public ChatwootIntegrationService.ChatwootApiResult postJson(String fullUrl, String apiToken, String jsonBody) {
                postsRecebidos.put(fullUrl, jsonBody);
                return new ChatwootIntegrationService.ChatwootApiResult(true, 200, "{\"id\":1}", "OK");
            }
        };

        when(empresaRepository.findBySlug("mandestech")).thenReturn(Optional.of(empresa));
        when(conversaRepository.findByEmpresaIdOrderByUpdatedAtDesc(empresaId)).thenReturn(List.of(conversa));
        when(mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversaId)).thenReturn(historico);
        when(conversaRepository.save(any(Conversa.class))).thenAnswer(inv -> inv.getArgument(0));

        ChatwootIntegrationService service = new ChatwootIntegrationService(
                fakeTransport, empresaRepository, conversaRepository, mensagemRepository, telegramNotificationService);

        String payloadMessageCreated = """
                {
                  "event": "message_created",
                  "message_type": "incoming",
                  "private": false,
                  "content": "Olá! Vim do atendimento online e gostaria de continuar com um atendente. (Protocolo #07ca9238)",
                  "inbox": { "id": 7 },
                  "conversation": { "id": 991, "inbox_id": 7 }
                }
                """;

        // 1. Token inválido deve ser recusado
        assertThrows(SecurityException.class, () ->
                service.processarWebhook("mandestech", "token-errado", payloadMessageCreated));

        // 2. Token válido -> publica Nota Privada com TODO o histórico + labels + equipe + custom attributes
        var res = service.processarWebhook("mandestech", "segredo-super-forte-123", payloadMessageCreated);
        assertTrue(res.processado());
        assertEquals("HISTORICO_ENVIADO", res.acao());
        assertEquals(conversaId, res.conversaId());
        assertEquals(991L, res.chatwootConversationId());
        assertEquals(1, res.notasEnviadas());
        assertEquals(StatusConversa.EM_ATENDIMENTO_HUMANO, conversa.getStatus());
        assertTrue(conversa.isChatwootHistoricoEnviado());
        assertEquals(991L, conversa.getChatwootConversationId());

        String noteBody = postsRecebidos.get("https://chat.mandestech.com.br/api/v1/accounts/2/conversations/991/messages");
        assertNotNull(noteBody);
        assertTrue(noteBody.contains("\"private\":true"));
        assertTrue(noteBody.contains("Oi, quais planos vocês têm?"));
        assertTrue(noteBody.contains("Temos os planos Simples e Empresarial."));
        assertTrue(noteBody.contains("Quero falar com um atendente"));
        assertTrue(noteBody.contains("Cliente Rafael perguntou sobre planos"));
        assertTrue(postsRecebidos.containsKey("https://chat.mandestech.com.br/api/v1/accounts/2/conversations/991/labels"));
        assertTrue(postsRecebidos.containsKey("https://chat.mandestech.com.br/api/v1/accounts/2/conversations/991/assignments"));

        // 3. Idempotência: se o cliente reenviar o mesmo protocolo, não duplica nota privada
        postsRecebidos.clear();
        var resDuplicado = service.processarWebhook("mandestech", "segredo-super-forte-123", payloadMessageCreated);
        assertFalse(resDuplicado.processado());
        assertEquals("JA_SINCRONIZADO", resDuplicado.acao());
        assertTrue(postsRecebidos.isEmpty());

        // 4. Evento conversation_status_changed=resolved -> marca conversa como FINALIZADA
        when(conversaRepository.findByEmpresaIdAndChatwootConversationId(empresaId, 991L))
                .thenReturn(Optional.of(conversa));
        String payloadResolved = """
                {
                  "event": "conversation_status_changed",
                  "id": 991,
                  "status": "resolved"
                }
                """;
        var resResolved = service.processarWebhook("mandestech", "segredo-super-forte-123", payloadResolved);
        assertTrue(resResolved.processado());
        assertEquals("CONVERSA_FINALIZADA", resResolved.acao());
        assertEquals(StatusConversa.FINALIZADA, conversa.getStatus());
    }

    @Test
    @DisplayName("[Chatwoot] Deve particionar históricos muito longos em múltiplas Notas Privadas sem perder nenhuma mensagem")
    void deveParticionarHistoricoLongoEmMultiplasNotas() {
        Empresa empresa = new Empresa();
        empresa.setNome("Empresa Longa");
        Conversa conversa = new Conversa();
        conversa.setId(UUID.fromString("abcdef12-0000-0000-0000-000000000000"));
        conversa.setClienteNome("Maria");

        List<Mensagem> muitasMensagens = new ArrayList<>();
        for (int i = 1; i <= 40; i++) {
            muitasMensagens.add(new Mensagem(conversa.getId(), i % 2 == 1 ? "USUARIO" : "ASSISTENTE",
                    "Mensagem número " + i + " — " + "conteudo detalhado do atendimento no widget ".repeat(4)));
        }

        ChatwootIntegrationService service = new ChatwootIntegrationService();
        List<String> notas = service.montarNotasHistoricoCompleto(empresa, conversa, muitasMensagens, "Resumo geral.");

        assertTrue(notas.size() >= 2, "Deve dividir em múltiplas notas para não ultrapassar o limite");
        String tudoJunto = String.join("\n", notas);
        assertTrue(tudoJunto.contains("Mensagem número 1 —"));
        assertTrue(tudoJunto.contains("Mensagem número 40 —"));
    }

    @Test
    @DisplayName("[Chatwoot] EmpresaService deve gerenciar Liga/Desliga do Chatwoot preservando credenciais e gerando Webhook Secret")
    void deveGerenciarLigaDesligaChatwootNoEmpresaService() {
        UUID empresaId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("MandesTech");
        empresa.setSlug("mandestech");
        empresa.setEmail("admin@mandestech.com");

        when(empresaRepository.findById(empresaId)).thenReturn(Optional.of(empresa));
        lenient().when(empresaRepository.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));

        EmpresaService empresaService = new EmpresaService(
                empresaRepository, usuarioRepository, new BCryptPasswordEncoder(), new ModelMapper()
        );

        // Bloqueia ativação sem credenciais
        assertThrows(BusinessException.class, () ->
                empresaService.atualizarConfiguracaoChatwoot(null, null, null, null, null, true, false, false));

        // Salva credenciais e ativa (gera secret + webhookUrl automaticamente)
        EmpresaResponseDTO ativo = empresaService.atualizarConfiguracaoChatwoot(
                "https://app.chatwoot.com/", "1", "7", "token-chatwoot-valido", "3", true, false, false);
        assertEquals("https://app.chatwoot.com", ativo.getChatwootUrl());
        assertEquals("1", ativo.getChatwootAccountId());
        assertEquals("7", ativo.getChatwootInboxId());
        assertEquals("3", ativo.getChatwootTeamId());
        assertTrue(ativo.isChatwootTokenConfigurado());
        assertTrue(ativo.isChatwootAtivo());
        assertNotNull(ativo.getChatwootWebhookSecret());
        assertTrue(ativo.getChatwootWebhookUrl().contains("/api/webhooks/chatwoot/mandestech?token="));

        // Desliga preservando credenciais
        EmpresaResponseDTO pausado = empresaService.atualizarConfiguracaoChatwoot(
                null, null, null, null, null, false, false, false);
        assertFalse(pausado.isChatwootAtivo());
        assertTrue(pausado.isChatwootTokenConfigurado());
        assertEquals("https://app.chatwoot.com", pausado.getChatwootUrl());

        // Limpa credenciais
        EmpresaResponseDTO limpo = empresaService.atualizarConfiguracaoChatwoot(
                null, null, null, null, null, null, true, false);
        assertFalse(limpo.isChatwootAtivo());
        assertFalse(limpo.isChatwootTokenConfigurado());
        assertNull(limpo.getChatwootUrl());
    }
}
