package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.ChatRequestDTO;
import com.assistente.empresarial.dto.ChatResponseDTO;
import com.assistente.empresarial.dto.EmpresaResponseDTO;
import com.assistente.empresarial.enuns.StatusConversa;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Mensagem;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.ConversaRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.MensagemRepository;
import com.assistente.empresarial.repository.UsuarioRepository;
import com.assistente.empresarial.security.TenantContext;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WhatsAppTransbordoServiceTest {

    @Mock
    private ChatLanguageModel chatLanguageModel;
    @Mock
    private EmpresaRepository empresaRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private AssistenteRepository assistenteRepository;
    @Mock
    private ConversaRepository conversaRepository;
    @Mock
    private MensagemRepository mensagemRepository;
    @Mock
    private EmbeddingModel embeddingModel;
    @Mock
    private EmbeddingStore<TextSegment> embeddingStore;

    @AfterEach
    void cleanup() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("[WhatsApp] Deve normalizar telefone brasileiro com DDI 55, resumir conversa via LLM e montar link wa.me")
    void deveNormalizarNumeroEGerarUrlWaMeComResumo() {
        WhatsAppTransbordoService service = new WhatsAppTransbordoService(chatLanguageModel);

        assertEquals("5511999998888", service.normalizarEValidarNumero("(11) 99999-8888"));
        assertEquals("5511999998888", service.normalizarEValidarNumero("+55 (11) 99999-8888"));
        assertThrows(BusinessException.class, () -> service.normalizarEValidarNumero("12345"));

        Empresa empresa = new Empresa();
        empresa.setId(UUID.randomUUID());
        empresa.setNome("MandesTech");
        empresa.setWhatsappTransbordo("5511999998888");
        empresa.setWhatsappAtivo(true);

        Conversa conversa = new Conversa();
        conversa.setId(UUID.fromString("07ca9238-1111-2222-3333-444444444444"));
        conversa.setClienteNome("Kiara");

        List<Mensagem> historico = List.of(
                new Mensagem(conversa.getId(), "USUARIO", "Qual o valor do plano empresarial?"),
                new Mensagem(conversa.getId(), "ASSISTENTE", "O plano empresarial inclui até 5 arquivos e 500 mil tokens."),
                new Mensagem(conversa.getId(), "USUARIO", "Quero falar com um atendente")
        );

        when(chatLanguageModel.generate(anyList()))
                .thenReturn(Response.from(AiMessage.from(
                        "Cliente Kiara perguntou sobre o plano empresarial e já recebeu os limites; solicita atendimento humano para fechar contratação.")));

        var result = service.gerarTransbordoWhatsapp(empresa, conversa, historico, "Quero falar com um atendente");

        assertEquals("07ca9238", result.protocoloCurto());
        assertTrue(result.resumo().contains("Kiara"));
        assertTrue(result.whatsappUrl().startsWith("https://wa.me/5511999998888?text="));
        assertTrue(result.whatsappUrl().contains("07ca9238"));
        assertFalse(result.whatsappUrl().contains("+"), "Espaços devem ser codificados como %20 e não +");
    }

    @Test
    @DisplayName("[WhatsApp] EmpresaService deve gerenciar Liga/Desliga preservando o número cadastrado")
    void deveGerenciarLigaDesligaWhatsappPreservandoNumero() {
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

        // Bloqueia ativação sem número cadastrado
        assertThrows(BusinessException.class, () ->
                empresaService.atualizarConfiguracaoWhatsapp(null, true, false));

        // Salva com máscara e ativa
        EmpresaResponseDTO ativo = empresaService.atualizarConfiguracaoWhatsapp("(11) 98888-7777", true, false);
        assertEquals("5511988887777", ativo.getWhatsappTransbordo());
        assertTrue(ativo.isWhatsappAtivo());

        // Desliga preservando número
        EmpresaResponseDTO pausado = empresaService.atualizarConfiguracaoWhatsapp(null, false, false);
        assertEquals("5511988887777", pausado.getWhatsappTransbordo());
        assertFalse(pausado.isWhatsappAtivo());

        // Limpa número e desliga
        EmpresaResponseDTO limpo = empresaService.atualizarConfiguracaoWhatsapp(null, null, true);
        assertNull(limpo.getWhatsappTransbordo());
        assertFalse(limpo.isWhatsappAtivo());
    }

    @Test
    @DisplayName("[WhatsApp] ChatService deve transferir para WhatsApp quando ativo e usar Inbox nativo quando desligado")
    void deveUsarWhatsappQuandoAtivoEFallbackNativoQuandoDesligado() {
        UUID empresaId = UUID.randomUUID();
        UUID assistenteId = UUID.randomUUID();

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("Loja A");
        empresa.setSlug("loja-a");
        empresa.setWhatsappTransbordo("5511999998888");
        empresa.setWhatsappAtivo(true);

        Assistente assistente = new Assistente();
        assistente.setId(assistenteId);
        assistente.setEmpresaId(empresaId);
        assistente.setSlug("padrao");
        assistente.setNome("Assistente");

        Conversa conversa = new Conversa();
        conversa.setId(UUID.randomUUID());
        conversa.setEmpresaId(empresaId);
        conversa.setAssistenteId(assistenteId);
        conversa.setClienteNome("Joana");
        conversa.setStatus(StatusConversa.BOT);

        when(empresaRepository.findBySlug("loja-a")).thenReturn(Optional.of(empresa));
        when(assistenteRepository.findBySlugAndEmpresaId("padrao", empresaId)).thenReturn(Optional.of(assistente));
        when(conversaRepository.save(any(Conversa.class))).thenAnswer(inv -> {
            Conversa c = inv.getArgument(0);
            if (c.getId() == null) c.setId(conversa.getId());
            return c;
        });
        when(mensagemRepository.findByConversaIdOrderByCreatedAtAsc(any())).thenReturn(List.of());
        when(chatLanguageModel.generate(anyList()))
                .thenReturn(Response.from(AiMessage.from("Cliente Joana pediu atendimento humano.")));

        ChatService chatService = new ChatService(
                empresaRepository, assistenteRepository, conversaRepository, mensagemRepository,
                chatLanguageModel, embeddingModel, embeddingStore, new BCryptPasswordEncoder()
        );

        ChatRequestDTO req = new ChatRequestDTO();
        req.setClienteNome("Joana");
        req.setMensagem("Quero falar com um atendente humano");

        // 1. Com WhatsApp ATIVO -> retorna transbordoWhatsapp=true + whatsappUrl + status TRANSFERIDO_WHATSAPP
        ChatResponseDTO resWhatsapp = chatService.responderPublico("loja-a", "padrao", req);
        assertTrue(resWhatsapp.isTransbordoWhatsapp());
        assertNotNull(resWhatsapp.getWhatsappUrl());
        assertTrue(resWhatsapp.getWhatsappUrl().startsWith("https://wa.me/5511999998888?text="));
        assertEquals(StatusConversa.TRANSFERIDO_WHATSAPP, resWhatsapp.getStatus());

        // 2. Com WhatsApp DESLIGADO -> cai no fluxo padrão nativo (AGUARDANDO_HUMANO)
        empresa.setWhatsappAtivo(false);
        ChatResponseDTO resNativo = chatService.responderPublico("loja-a", "padrao", req);
        assertFalse(resNativo.isTransbordoWhatsapp());
        assertNull(resNativo.getWhatsappUrl());
        assertEquals(StatusConversa.AGUARDANDO_HUMANO, resNativo.getStatus());
    }

    @Test
    @DisplayName("[WhatsApp + Chatwoot] Quando Chatwoot estiver ativo, link wa.me deve levar mensagem limpa com protocolo e salvar resumo para Nota Privada")
    void deveGerarLinkLimpoComProtocoloQuandoChatwootAtivo() {
        WhatsAppTransbordoService service = new WhatsAppTransbordoService(chatLanguageModel);

        Empresa empresa = new Empresa();
        empresa.setId(UUID.randomUUID());
        empresa.setNome("MandesTech");
        empresa.setWhatsappTransbordo("5511999998888");
        empresa.setWhatsappAtivo(true);
        empresa.setChatwootUrl("https://app.chatwoot.com");
        empresa.setChatwootAccountId("1");
        empresa.setChatwootApiToken("token-valido-123");
        empresa.setChatwootAtivo(true);

        Conversa conversa = new Conversa();
        conversa.setId(UUID.fromString("07ca9238-1111-2222-3333-444444444444"));
        conversa.setClienteNome("Rafael");

        when(chatLanguageModel.generate(anyList()))
                .thenReturn(Response.from(AiMessage.from("Resumo completo que deve ir apenas na Nota Privada do Chatwoot.")));

        var result = service.gerarTransbordoWhatsapp(empresa, conversa, List.of(), "Quero falar com humano");

        assertEquals("07ca9238", result.protocoloCurto());
        assertTrue(result.resumo().contains("Nota Privada"));
        assertTrue(result.whatsappUrl().startsWith("https://wa.me/5511999998888?text="));
        assertTrue(result.whatsappUrl().contains("07ca9238"));
        assertFalse(result.whatsappUrl().contains("Nota%20Privada"),
                "Com Chatwoot ativo, o resumo não deve poluir a URL do WhatsApp pois vai como Nota Privada");
    }
}
