package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.EmpresaResponseDTO;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.repository.EmpresaRepository;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TelegramNotificationServiceTest {

    private static final String VALID_TOKEN = "123456789:AAH_ExemploTokenValidoParaTestesUnitarios2026";
    private static final String VALID_CHAT_ID = "-1001987654321";

    @Mock
    private TelegramNotificationService.TelegramTransport transport;

    @Mock
    private EmpresaRepository empresaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("[Telegram] Deve validar formato de Bot Token e Chat ID e enviar alerta apenas quando ativo")
    void deveValidarCredenciaisERespeitarLigaDesliga() throws Exception {
        TelegramNotificationService service = new TelegramNotificationService(transport);

        assertThrows(BusinessException.class, () -> service.validarBotToken("token-invalido"));
        assertThrows(BusinessException.class, () -> service.validarChatId("chat invalido!!"));
        assertEquals(VALID_TOKEN, service.validarBotToken("  " + VALID_TOKEN + "  "));
        assertEquals(VALID_CHAT_ID, service.validarChatId("  " + VALID_CHAT_ID + "  "));

        Empresa empresa = new Empresa();
        empresa.setId(UUID.randomUUID());
        empresa.setNome("Loja Exemplo");
        empresa.setTelegramBotToken(VALID_TOKEN);
        empresa.setTelegramChatId(VALID_CHAT_ID);
        empresa.setTelegramAtivo(false); // Configurado, porém DESLIGADO

        Conversa conversa = new Conversa();
        conversa.setId(UUID.randomUUID());
        conversa.setEmpresaId(empresa.getId());
        conversa.setClienteNome("João Silva");
        conversa.setClienteEmail("joao@cliente.com");

        // Desligado: NÃO deve disparar nenhuma chamada ao Telegram
        service.notificarTransbordoAssincrono(empresa, conversa, "Quero falar com um atendente");
        Thread.sleep(150);
        verifyNoInteractions(transport);

        // Ligado (localhost): DEVE enviar mensagem curta e SEM botão/link localhost
        empresa.setTelegramAtivo(true);
        when(transport.sendMessage(eq(VALID_TOKEN), eq(VALID_CHAT_ID), anyString(), any(), any()))
                .thenReturn(new TelegramNotificationService.TelegramDeliveryResult(true, 200, "OK"));

        service.notificarTransbordoAssincrono(empresa, conversa, "Preciso falar com suporte humano");
        verify(transport, timeout(2000)).sendMessage(
                eq(VALID_TOKEN),
                eq(VALID_CHAT_ID),
                argThat(html -> html.contains("Novo atendimento — João Silva")
                        && html.contains("Preciso falar com suporte humano")
                        && !html.contains("localhost")),
                isNull(),
                isNull()
        );

        // Nova mensagem do cliente já na fila humana também deve alertar com formato limpo
        service.notificarTransbordoAssincrono(empresa, conversa, "a legal", false);
        verify(transport, timeout(2000)).sendMessage(
                eq(VALID_TOKEN),
                eq(VALID_CHAT_ID),
                argThat(html -> html.contains("Nova mensagem — João Silva")
                        && html.contains("a legal")
                        && !html.contains("localhost")),
                isNull(),
                isNull()
        );

        // Em produção (domínio https://): DEVE incluir botão clicável apontando para a conversa no portal
        ReflectionTestUtils.setField(service, "frontendUrl", "https://app.aifast.com.br");
        service.notificarTransbordoAssincrono(empresa, conversa, "Oi, preciso de ajuda");
        verify(transport, timeout(2000)).sendMessage(
                eq(VALID_TOKEN),
                eq(VALID_CHAT_ID),
                argThat(html -> html.contains("Novo atendimento — João Silva")),
                eq("🎧 Abrir atendimento no portal"),
                eq("https://app.aifast.com.br/dashboard/atendimento?conversaId=" + conversa.getId())
        );

        // Quando atendente assume e quando encerra no portal, deve sinalizar o status no Telegram
        service.notificarAtendimentoAssumidoAssincrono(empresa, conversa);
        verify(transport, timeout(2000)).sendMessage(
                eq(VALID_TOKEN),
                eq(VALID_CHAT_ID),
                argThat(html -> html.contains("Atendimento assumido — João Silva")),
                isNull(),
                isNull()
        );

        service.notificarAtendimentoEncerradoAssincrono(empresa, conversa, true);
        verify(transport, timeout(2000)).sendMessage(
                eq(VALID_TOKEN),
                eq(VALID_CHAT_ID),
                argThat(html -> html.contains("Atendimento concluído — João Silva")),
                isNull(),
                isNull()
        );
    }

    @Test
    @DisplayName("[Telegram] Deve descobrir chats recentes via getUpdates")
    void deveDescobrirChatsRecentes() throws Exception {
        TelegramNotificationService service = new TelegramNotificationService(transport);
        String mockUpdates = """
                {
                  "ok": true,
                  "result": [
                    {
                      "update_id": 100,
                      "message": {
                        "chat": {
                          "id": 987654321,
                          "first_name": "Rafael",
                          "last_name": "Rosa",
                          "username": "rafaelrosa",
                          "type": "private"
                        }
                      }
                    },
                    {
                      "update_id": 101,
                      "message": {
                        "chat": {
                          "id": -1001987654321,
                          "title": "Suporte Equipe",
                          "type": "supergroup"
                        }
                      }
                    }
                  ]
                }
                """;

        when(transport.getUpdatesRaw(VALID_TOKEN)).thenReturn(mockUpdates);

        List<TelegramNotificationService.TelegramChatCandidate> chats = service.descobrirChatsRecentes(VALID_TOKEN);
        assertEquals(2, chats.size());
        assertEquals("987654321", chats.get(0).chatId());
        assertEquals("Rafael Rosa", chats.get(0).nome());
        assertEquals("-1001987654321", chats.get(1).chatId());
        assertEquals("Suporte Equipe", chats.get(1).nome());
    }

    @Test
    @DisplayName("[Telegram] EmpresaService deve manter credenciais ao desligar e bloquear ativação sem credenciais")
    void deveGerenciarLigaDesligaPreservandoCredenciais() {
        UUID empresaId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("MandesTech");
        empresa.setSlug("mandestech");
        empresa.setEmail("admin@mandestech.com");

        when(empresaRepository.findById(empresaId)).thenReturn(Optional.of(empresa));
        lenient().when(empresaRepository.save(any(Empresa.class))).thenAnswer(inv -> inv.getArgument(0));

        TelegramNotificationService telegramService = new TelegramNotificationService(transport);
        EmpresaService empresaService = new EmpresaService(
                empresaRepository, usuarioRepository, new BCryptPasswordEncoder(), new ModelMapper(),
                null, null, null, null, telegramService
        );

        // Não permite ligar antes de configurar token e chatId
        assertThrows(BusinessException.class, () ->
                empresaService.atualizarConfiguracaoTelegram(null, null, true, false));

        // Configura e liga
        EmpresaResponseDTO ativo = empresaService.atualizarConfiguracaoTelegram(VALID_TOKEN, VALID_CHAT_ID, true, false);
        assertTrue(ativo.isTelegramBotConfigurado());
        assertEquals(VALID_CHAT_ID, ativo.getTelegramChatId());
        assertTrue(ativo.isTelegramAtivo());

        // Desliga sem apagar credenciais
        EmpresaResponseDTO pausado = empresaService.atualizarConfiguracaoTelegram(null, null, false, false);
        assertTrue(pausado.isTelegramBotConfigurado(), "Token deve continuar salvo quando desligado");
        assertEquals(VALID_CHAT_ID, pausado.getTelegramChatId(), "Chat ID deve continuar salvo quando desligado");
        assertFalse(pausado.isTelegramAtivo());

        // Liga novamente com 1 clique
        EmpresaResponseDTO religado = empresaService.atualizarConfiguracaoTelegram(null, null, true, false);
        assertTrue(religado.isTelegramAtivo());

        // Limpar credenciais desliga e remove tudo
        EmpresaResponseDTO limpo = empresaService.atualizarConfiguracaoTelegram(null, null, null, true);
        assertFalse(limpo.isTelegramBotConfigurado());
        assertNull(limpo.getTelegramChatId());
        assertFalse(limpo.isTelegramAtivo());
    }
}
