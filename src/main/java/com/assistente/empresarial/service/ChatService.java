package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.AgentExecutionResult;
import com.assistente.empresarial.dto.CachedPromptResponse;
import com.assistente.empresarial.dto.CatalogoImagemResponseDTO;
import com.assistente.empresarial.dto.CatalogoItemResponseDTO;
import com.assistente.empresarial.dto.ChatRequestDTO;
import com.assistente.empresarial.dto.ChatResponseDTO;
import com.assistente.empresarial.dto.FallbackResult;
import com.assistente.empresarial.dto.GuardrailResult;
import com.assistente.empresarial.dto.RagRetrievalResult;
import com.assistente.empresarial.dto.TransbordoEventDTO;
import com.assistente.empresarial.dto.WidgetConfigResponseDTO;
import com.assistente.empresarial.enuns.LlmProvider;
import com.assistente.empresarial.enuns.StatusConversa;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.*;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.ConversaRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.MensagemRepository;
import com.assistente.empresarial.repository.VectorStoreRepository;
import com.assistente.empresarial.enuns.PermissaoFuncionario;
import com.assistente.empresarial.security.PermissaoAcessoService;
import com.assistente.empresarial.security.SaasOwnerAuthorizationService;
import com.assistente.empresarial.security.TenantContext;
import com.assistente.empresarial.service.llm.DynamicChatLanguageModel;
import com.assistente.empresarial.service.tool.EnterpriseTool;
import com.assistente.empresarial.service.tool.EnterpriseToolRegistry;
import com.assistente.empresarial.service.tool.ToolExecutionEngine;
import com.assistente.empresarial.service.tool.agenda.AgendaToolsFactory;
import com.assistente.empresarial.service.tool.catalogo.CatalogoToolsFactory;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final EmpresaRepository empresaRepository;
    private final AssistenteRepository assistenteRepository;
    private final ConversaRepository conversaRepository;
    private final MensagemRepository mensagemRepository;
    private final ChatLanguageModel chatLanguageModel;
    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final PasswordEncoder passwordEncoder;

    // Componentes de Arquitetura Robusta e Híbrida (Ollama RAG + Gemini Chat)
    private final GuardrailsService guardrailsService;
    private final PromptCacheService promptCacheService;
    private final ContextWindowService contextWindowService;
    private final AdvancedRagService advancedRagService;
    private final VectorStoreRepository vectorStoreRepository;
    private final ToolAgentService toolAgentService;
    private final EnterpriseToolRegistry toolRegistry;
    private final ResilientLlmService resilientLlmService;
    private final AiObservabilityService observabilityService;
    private final StreamingChatService streamingChatService;
    private final StructuredOutputService structuredOutputService;
    private final RateLimitService rateLimitService;
    private final HumanHandoffService humanHandoffService;
    private final TelegramNotificationService telegramNotificationService;
    private final WhatsAppTransbordoService whatsAppTransbordoService;
    private final AgendaToolsFactory agendaToolsFactory;
    private final CatalogoToolsFactory catalogoToolsFactory;

    @Autowired(required = false)
    private SaasOwnerAuthorizationService saasOwnerAuthorizationService;

    @Autowired(required = false)
    private PermissaoAcessoService permissaoAcessoService;

    /**
     * Construtor principal gerenciado pelo Spring com injeção de todos os pilares da arquitetura.
     */
    @Autowired
    public ChatService(EmpresaRepository empresaRepository,
                       AssistenteRepository assistenteRepository,
                       ConversaRepository conversaRepository,
                       MensagemRepository mensagemRepository,
                       ChatLanguageModel chatLanguageModel,
                       EmbeddingModel embeddingModel,
                       EmbeddingStore<TextSegment> embeddingStore,
                       PasswordEncoder passwordEncoder,
                       GuardrailsService guardrailsService,
                       PromptCacheService promptCacheService,
                       ContextWindowService contextWindowService,
                       AdvancedRagService advancedRagService,
                       VectorStoreRepository vectorStoreRepository,
                       ToolAgentService toolAgentService,
                       EnterpriseToolRegistry toolRegistry,
                       ResilientLlmService resilientLlmService,
                       AiObservabilityService observabilityService,
                       StreamingChatService streamingChatService,
                       StructuredOutputService structuredOutputService,
                       RateLimitService rateLimitService,
                       HumanHandoffService humanHandoffService,
                       @Autowired(required = false) TelegramNotificationService telegramNotificationService,
                       @Autowired(required = false) WhatsAppTransbordoService whatsAppTransbordoService,
                       @Autowired(required = false) AgendaToolsFactory agendaToolsFactory,
                       @Autowired(required = false) CatalogoToolsFactory catalogoToolsFactory) {
        this.empresaRepository = empresaRepository;
        this.assistenteRepository = assistenteRepository;
        this.conversaRepository = conversaRepository;
        this.mensagemRepository = mensagemRepository;
        this.chatLanguageModel = chatLanguageModel;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.passwordEncoder = passwordEncoder;
        this.guardrailsService = guardrailsService;
        this.promptCacheService = promptCacheService;
        this.contextWindowService = contextWindowService;
        this.advancedRagService = advancedRagService;
        this.vectorStoreRepository = vectorStoreRepository;
        this.toolAgentService = toolAgentService;
        this.toolRegistry = toolRegistry;
        this.resilientLlmService = resilientLlmService;
        this.observabilityService = observabilityService;
        this.streamingChatService = streamingChatService;
        this.structuredOutputService = structuredOutputService;
        this.rateLimitService = rateLimitService != null ? rateLimitService : new RateLimitService();
        this.humanHandoffService = humanHandoffService != null ? humanHandoffService : new HumanHandoffService();
        this.telegramNotificationService = telegramNotificationService;
        this.whatsAppTransbordoService = whatsAppTransbordoService != null
                ? whatsAppTransbordoService
                : new WhatsAppTransbordoService(chatLanguageModel);
        this.agendaToolsFactory = agendaToolsFactory;
        this.catalogoToolsFactory = catalogoToolsFactory;
    }

    /**
     * Construtor de compatibilidade para testes unitários existentes (24 parâmetros).
     */
    public ChatService(EmpresaRepository empresaRepository,
                       AssistenteRepository assistenteRepository,
                       ConversaRepository conversaRepository,
                       MensagemRepository mensagemRepository,
                       ChatLanguageModel chatLanguageModel,
                       EmbeddingModel embeddingModel,
                       EmbeddingStore<TextSegment> embeddingStore,
                       PasswordEncoder passwordEncoder,
                       GuardrailsService guardrailsService,
                       PromptCacheService promptCacheService,
                       ContextWindowService contextWindowService,
                       AdvancedRagService advancedRagService,
                       VectorStoreRepository vectorStoreRepository,
                       ToolAgentService toolAgentService,
                       EnterpriseToolRegistry toolRegistry,
                       ResilientLlmService resilientLlmService,
                       AiObservabilityService observabilityService,
                       StreamingChatService streamingChatService,
                       StructuredOutputService structuredOutputService,
                       RateLimitService rateLimitService,
                       HumanHandoffService humanHandoffService,
                       TelegramNotificationService telegramNotificationService,
                       WhatsAppTransbordoService whatsAppTransbordoService,
                       AgendaToolsFactory agendaToolsFactory) {
        this(empresaRepository, assistenteRepository, conversaRepository, mensagemRepository,
                chatLanguageModel, embeddingModel, embeddingStore, passwordEncoder,
                guardrailsService, promptCacheService, contextWindowService, advancedRagService,
                vectorStoreRepository, toolAgentService, toolRegistry, resilientLlmService,
                observabilityService, streamingChatService, structuredOutputService,
                rateLimitService, humanHandoffService, telegramNotificationService,
                whatsAppTransbordoService, agendaToolsFactory, null);
    }

    /**
     * Construtor de compatibilidade para testes unitários existentes (23 parâmetros).
     */
    public ChatService(EmpresaRepository empresaRepository,
                       AssistenteRepository assistenteRepository,
                       ConversaRepository conversaRepository,
                       MensagemRepository mensagemRepository,
                       ChatLanguageModel chatLanguageModel,
                       EmbeddingModel embeddingModel,
                       EmbeddingStore<TextSegment> embeddingStore,
                       PasswordEncoder passwordEncoder,
                       GuardrailsService guardrailsService,
                       PromptCacheService promptCacheService,
                       ContextWindowService contextWindowService,
                       AdvancedRagService advancedRagService,
                       VectorStoreRepository vectorStoreRepository,
                       ToolAgentService toolAgentService,
                       EnterpriseToolRegistry toolRegistry,
                       ResilientLlmService resilientLlmService,
                       AiObservabilityService observabilityService,
                       StreamingChatService streamingChatService,
                       StructuredOutputService structuredOutputService,
                       RateLimitService rateLimitService,
                       HumanHandoffService humanHandoffService,
                       TelegramNotificationService telegramNotificationService,
                       WhatsAppTransbordoService whatsAppTransbordoService) {
        this(empresaRepository, assistenteRepository, conversaRepository, mensagemRepository,
                chatLanguageModel, embeddingModel, embeddingStore, passwordEncoder,
                guardrailsService, promptCacheService, contextWindowService, advancedRagService,
                vectorStoreRepository, toolAgentService, toolRegistry, resilientLlmService,
                observabilityService, streamingChatService, structuredOutputService,
                rateLimitService, humanHandoffService, telegramNotificationService,
                whatsAppTransbordoService, null);
    }

    /**
     * Construtor de compatibilidade para testes unitários legados.
     */
    public ChatService(EmpresaRepository empresaRepository,
                       AssistenteRepository assistenteRepository,
                       ConversaRepository conversaRepository,
                       MensagemRepository mensagemRepository,
                       ChatLanguageModel chatLanguageModel,
                       EmbeddingModel embeddingModel,
                       EmbeddingStore<TextSegment> embeddingStore,
                       PasswordEncoder passwordEncoder) {
        this.empresaRepository = empresaRepository;
        this.assistenteRepository = assistenteRepository;
        this.conversaRepository = conversaRepository;
        this.mensagemRepository = mensagemRepository;
        this.chatLanguageModel = chatLanguageModel;
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.passwordEncoder = passwordEncoder;

        this.guardrailsService = new GuardrailsService();
        this.promptCacheService = new PromptCacheService();
        this.contextWindowService = new ContextWindowService(mensagemRepository);
        this.vectorStoreRepository = new VectorStoreRepository(embeddingStore, null);
        this.advancedRagService = new AdvancedRagService(embeddingModel, vectorStoreRepository);
        this.toolRegistry = new EnterpriseToolRegistry(Collections.emptyList());
        ToolExecutionEngine toolEngine = new ToolExecutionEngine(toolRegistry);
        this.toolAgentService = new ToolAgentService(chatLanguageModel, toolRegistry, toolEngine);
        this.resilientLlmService = null;
        this.observabilityService = new AiObservabilityService();
        this.streamingChatService = null;
        this.structuredOutputService = null;
        this.rateLimitService = new RateLimitService();
        this.humanHandoffService = new HumanHandoffService();
        this.telegramNotificationService = null;
        this.whatsAppTransbordoService = new WhatsAppTransbordoService(chatLanguageModel);
        this.agendaToolsFactory = null;
        this.catalogoToolsFactory = null;
    }

    public WidgetConfigResponseDTO obterConfiguracaoWidget(String slugEmpresa, String slugAssistente) {
        Empresa empresa = empresaRepository.findBySlug(slugEmpresa)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada com slug: " + slugEmpresa));

        Assistente assistente = assistenteRepository.findBySlugAndEmpresaId(slugAssistente, empresa.getId())
                .orElseGet(() -> buscarAssistentePadrao(empresa.getId()));

        WidgetConfigResponseDTO dto = new WidgetConfigResponseDTO();
        dto.setEmpresaNome(empresa.getNome());
        dto.setEmpresaSlug(empresa.getSlug());
        dto.setAssistenteId(assistente.getId());

        String nomeBotReal = (empresa.getNomeBot() != null && !empresa.getNomeBot().trim().isEmpty())
                ? empresa.getNomeBot()
                : assistente.getNome();

        dto.setAssistenteNome(nomeBotReal);
        dto.setCorPrimaria(assistente.getCorPrimaria());
        dto.setCorSecundaria(assistente.getCorSecundaria());
        dto.setAvatarUrl(assistente.getAvatarUrl());
        dto.setMensagemBoasVindas(assistente.getMensagemBoasVindas());
        dto.setTomVoz(assistente.getTomVoz());
        dto.setProtegidoPorSenha(assistente.temSenha());
        dto.setModoIdentificacao(assistente.getModoIdentificacao());
        dto.setWhatsappTransbordoAtivo(assistente.isWhatsappProntoParaTransbordo() || empresa.isWhatsappProntoParaTransbordo());
        dto.setCatalogoAtivo(assistente.isCatalogoAtivo());
        dto.setWidgetAtivo(assistente.isWidgetAtivo());

        return dto;
    }

    public boolean validarSenhaAssistente(String slugEmpresa, String slugAssistente, String senhaDigitada) {
        Empresa empresa = empresaRepository.findBySlug(slugEmpresa)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada com slug: " + slugEmpresa));

        Assistente assistente = assistenteRepository.findBySlugAndEmpresaId(slugAssistente, empresa.getId())
                .orElseGet(() -> buscarAssistentePadrao(empresa.getId()));

        if (!assistente.temSenha()) {
            return true;
        }

        if (senhaDigitada == null || senhaDigitada.trim().isEmpty()) {
            return false;
        }

        return passwordEncoder.matches(senhaDigitada.trim(), assistente.getSenha());
    }

    @Transactional
    public ChatResponseDTO responderPublico(String slugEmpresa, String slugAssistente, ChatRequestDTO request) {
        Empresa empresa = empresaRepository.findBySlug(slugEmpresa)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada com slug: " + slugEmpresa));

        Assistente assistente = assistenteRepository.findBySlugAndEmpresaId(slugAssistente, empresa.getId())
                .orElseGet(() -> buscarAssistentePadrao(empresa.getId()));

        if (!assistente.isWidgetAtivo() && !assistente.temSenha()) {
            throw new BusinessException("O Widget público deste assistente está desativado.");
        }

        if (assistente.temSenha()) {
            String senhaAcesso = request.getSenhaAcesso();
            if (senhaAcesso == null || !passwordEncoder.matches(senhaAcesso.trim(), assistente.getSenha())) {
                throw new BadCredentialsException("Senha incorreta ou acesso não autorizado para este assistente.");
            }
        }

        // Validação de Limite de Caracteres por Pergunta e Rate Limiting (Perguntas por Minuto)
        String chaveCliente = extrairChaveRateLimit(slugEmpresa, request);
        rateLimitService.validarPerguntaERateLimit(chaveCliente, request.getMensagem());

        Conversa conversa = obterOuCriarConversa(request, empresa.getId(), assistente.getId(), "WIDGET");
        return executarProcessamentoChat(empresa, assistente, conversa, request.getMensagem());
    }

    @Transactional
    public ChatResponseDTO responderInterno(ChatRequestDTO request) {
        UUID empresaId = TenantContext.getTenantId();
        if (empresaId == null) {
            throw new BusinessException("Contexto de empresa não identificado.");
        }

        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        rateLimitService.validarTamanhoPergunta(request.getMensagem());

        Assistente assistente = (request.getAssistenteId() != null)
                ? assistenteRepository.findByIdAndEmpresaId(request.getAssistenteId(), empresa.getId())
                .orElseGet(() -> buscarAssistentePadrao(empresa.getId()))
                : buscarAssistentePadrao(empresa.getId());

        Conversa conversa = obterOuCriarConversa(request, empresa.getId(), assistente.getId(), "INTERNO");
        return executarProcessamentoChat(empresa, assistente, conversa, request.getMensagem());
    }

    /**
     * Canal: IA Direto no WhatsApp (via Chatwoot Agent Bot).
     * Reaproveita 100% do motor de IA (RAG, Catálogo Inteligente, Google Calendar, Guardrails, Planos e Observabilidade).
     */
    @Transactional
    public ChatResponseDTO responderWhatsappDireto(Empresa empresa,
                                                   Assistente assistente,
                                                   Long chatwootConversationId,
                                                   String clienteTelefone,
                                                   String clienteNome,
                                                   String clienteEmail,
                                                   String mensagem) {
        if (empresa == null || assistente == null) {
            throw new BusinessException("Empresa ou assistente inválido para atendimento no WhatsApp.");
        }

        rateLimitService.validarTamanhoPergunta(mensagem);

        UUID tenantAnterior = TenantContext.getTenantId();
        boolean definiuTenant = tenantAnterior == null;
        if (definiuTenant) {
            TenantContext.setTenantId(empresa.getId());
        }

        try {
            Conversa conversa = obterOuCriarConversaWhatsappDireto(
                    empresa.getId(), assistente.getId(), chatwootConversationId, clienteTelefone, clienteNome, clienteEmail);

            // Segurança extra: se a conversa já está com atendente humano, a IA não interfere
            if (conversa.getStatus() == StatusConversa.EM_ATENDIMENTO_HUMANO
                    || conversa.getStatus() == StatusConversa.AGUARDANDO_HUMANO) {
                return new ChatResponseDTO(conversa.getId(), "", Collections.emptyList(), true, conversa.getStatus());
            }

            return executarProcessamentoChat(empresa, assistente, conversa, mensagem);
        } finally {
            if (definiuTenant) {
                TenantContext.clear();
            }
        }
    }

    private Conversa obterOuCriarConversaWhatsappDireto(UUID empresaId,
                                                        UUID assistenteId,
                                                        Long chatwootConversationId,
                                                        String clienteTelefone,
                                                        String clienteNome,
                                                        String clienteEmail) {
        Optional<Conversa> existenteOpt = Optional.empty();
        if (chatwootConversationId != null && chatwootConversationId > 0) {
            existenteOpt = conversaRepository.findFirstByEmpresaIdAndChatwootConversationIdOrderByUpdatedAtDesc(
                    empresaId, chatwootConversationId);
            if (existenteOpt.isEmpty()) {
                existenteOpt = conversaRepository.findByEmpresaIdAndChatwootConversationId(
                        empresaId, chatwootConversationId);
            }
        }

        if (existenteOpt.isPresent()) {
            Conversa existente = existenteOpt.get();
            if (existente.getStatus() != StatusConversa.FINALIZADA) {
                boolean alterado = false;
                if (clienteNome != null && !clienteNome.isBlank()
                        && (existente.getClienteNome() == null || existente.getClienteNome().isBlank()
                            || "Visitante".equalsIgnoreCase(existente.getClienteNome().trim()))) {
                    existente.setClienteNome(clienteNome.trim());
                    alterado = true;
                }
                if (clienteEmail != null && !clienteEmail.isBlank()
                        && (existente.getClienteEmail() == null || existente.getClienteEmail().isBlank())) {
                    existente.setClienteEmail(clienteEmail.trim());
                    alterado = true;
                }
                if (existente.getAssistenteId() == null) {
                    existente.setAssistenteId(assistenteId);
                    alterado = true;
                }
                return alterado ? conversaRepository.save(existente) : existente;
            }
        }

        Conversa nova = new Conversa();
        nova.setEmpresaId(empresaId);
        nova.setAssistenteId(assistenteId);
        nova.setCanal("WHATSAPP_DIRETO");
        nova.setStatus(StatusConversa.BOT);
        nova.setChatwootConversationId(chatwootConversationId);
        String identificador = (clienteTelefone != null && !clienteTelefone.isBlank())
                ? clienteTelefone.trim()
                : (chatwootConversationId != null ? "chatwoot:" + chatwootConversationId : UUID.randomUUID().toString());
        nova.setClienteIdentificador(identificador);
        nova.setClienteNome(clienteNome != null && !clienteNome.isBlank() ? clienteNome.trim() : "Cliente WhatsApp");
        if (clienteEmail != null && !clienteEmail.isBlank()) {
            nova.setClienteEmail(clienteEmail.trim());
        }
        return conversaRepository.save(nova);
    }

    /**
     * Pipeline Híbrido de Execução de Chat:
     * 1. Guardrails e Sanitização
     * 2. Transbordo Humano em Tempo Real (SSE)
     * 3. Prompt Caching (Memória L1 + PostgreSQL L2)
     * 4. Busca Vetorial via Ollama (nomic-embed-text, 768d) + Recuperação pgvector isolada por empresa_id
     * 5. Geração de Resposta amigável via Gemini API (com Fallback resiliente)
     * 6. Desconto de créditos/tokens EXCLUSIVAMENTE nesta etapa de conversação no chat
     */
    private ChatResponseDTO executarProcessamentoChat(Empresa empresa, Assistente assistente, Conversa conversa, String mensagemUsuario) {
        long startTime = System.currentTimeMillis();
        ChatTrace trace = new ChatTrace();
        trace.setEmpresaId(empresa.getId());
        trace.setAssistenteId(assistente.getId());
        trace.setCanal(conversa.getCanal());

        // 1. Guardrails de Entrada: Detecção de Prompt Injection e Ofuscação de PII
        long tGuardrail = System.currentTimeMillis();
        GuardrailResult guardrailResult = guardrailsService.validateInput(mensagemUsuario);
        trace.setGuardrailTimeMs(System.currentTimeMillis() - tGuardrail);

        if (!guardrailResult.isAllowed()) {
            trace.setGuardrailViolations(guardrailResult.getViolations());
            trace.setTotalLatencyMs(System.currentTimeMillis() - startTime);
            observabilityService.recordTrace(trace);

            Mensagem msgUser = new Mensagem(conversa.getId(), "USUARIO", mensagemUsuario);
            mensagemRepository.save(msgUser);

            String respostaBloqueio = guardrailResult.getSanitizedText();
            Mensagem msgBot = new Mensagem(conversa.getId(), "ASSISTENTE", respostaBloqueio);
            mensagemRepository.save(msgBot);

            return new ChatResponseDTO(conversa.getId(), respostaBloqueio, Collections.emptyList(), false, conversa.getStatus());
        }

        String mensagemSanitizada = guardrailResult.getSanitizedText();

        // Salvar mensagem sanitizada do usuário
        Mensagem msgUser = new Mensagem(conversa.getId(), "USUARIO", mensagemSanitizada);
        mensagemRepository.save(msgUser);

        // 2. Se a conversa já está em Transbordo Humano, encaminha em tempo real via SSE ao atendente sem chamar a IA
        if (conversa.getStatus() == StatusConversa.EM_ATENDIMENTO_HUMANO
                || conversa.getStatus() == StatusConversa.AGUARDANDO_HUMANO) {
            conversa.setUpdatedAt(LocalDateTime.now());
            conversaRepository.save(conversa);

            humanHandoffService.notificarEvento(new TransbordoEventDTO(
                    "NOVA_MENSAGEM_CLIENTE",
                    conversa.getId(),
                    empresa.getId(),
                    conversa.getClienteNome(),
                    conversa.getStatus(),
                    mensagemSanitizada,
                    "USUARIO"
            ));

            String msgAguardo = conversa.getStatus() == StatusConversa.EM_ATENDIMENTO_HUMANO
                    ? "Mensagem enviada ao atendente. Em instantes ele responderá por aqui."
                    : "Sua solicitação já está na fila de atendimento humano. Um especialista irá atendê-lo em instantes.";
            return new ChatResponseDTO(conversa.getId(), msgAguardo, Collections.emptyList(), true, conversa.getStatus());
        }

        // 3. Verificação de nova solicitação de transbordo para Atendimento Humano (WhatsApp Direto, wa.me ou Portal Nativo)
        if (checarSolicitacaoHumano(mensagemSanitizada)) {
            if ("WHATSAPP_DIRETO".equalsIgnoreCase(conversa.getCanal())) {
                ChatResponseDTO dtoDireto = executarTransbordoWhatsappDireto(empresa, assistente, conversa, mensagemSanitizada);
                trace.setTotalLatencyMs(System.currentTimeMillis() - startTime);
                observabilityService.recordTrace(trace);
                return dtoDireto;
            }

            if (assistente.isWhatsappProntoParaTransbordo() || empresa.isWhatsappProntoParaTransbordo()) {
                ChatResponseDTO dtoWhatsapp = executarTransbordoWhatsapp(empresa, assistente, conversa, mensagemSanitizada);
                trace.setTotalLatencyMs(System.currentTimeMillis() - startTime);
                observabilityService.recordTrace(trace);
                return dtoWhatsapp;
            }

            conversa.setStatus(StatusConversa.AGUARDANDO_HUMANO);
            conversa.setUpdatedAt(LocalDateTime.now());
            conversaRepository.save(conversa);

            String respostaHumano = "Entendido! Estou transferindo seu atendimento para a nossa equipe de suporte humano. Por favor, aguarde um momento.";
            Mensagem msgBot = new Mensagem(conversa.getId(), "ASSISTENTE", respostaHumano);
            mensagemRepository.save(msgBot);

            humanHandoffService.notificarEvento(new TransbordoEventDTO(
                    "SOLICITACAO_HUMANO",
                    conversa.getId(),
                    empresa.getId(),
                    conversa.getClienteNome(),
                    StatusConversa.AGUARDANDO_HUMANO,
                    mensagemSanitizada,
                    "USUARIO"
            ));

            notificarTelegramSeAtivo(empresa, assistente, conversa, mensagemSanitizada, true);

            trace.setTotalLatencyMs(System.currentTimeMillis() - startTime);
            observabilityService.recordTrace(trace);

            return new ChatResponseDTO(conversa.getId(), respostaHumano, Collections.emptyList(), true, StatusConversa.AGUARDANDO_HUMANO);
        }

        // 3.5. Ativação sob demanda das Tools de Agenda e Catálogo Inteligente
        //       (economiza tokens e latência quando o módulo está desligado ou a mensagem não envolve o módulo)
        List<ProfissionalAgenda> profissionaisAtivos = buscarProfissionaisAgendaAtivos(empresa, assistente);
        boolean ativarAgendaNesteTurno = !profissionaisAtivos.isEmpty()
                && deveAtivarToolsDeAgenda(conversa, mensagemSanitizada, profissionaisAtivos);
        List<EnterpriseTool> agendaTools = ativarAgendaNesteTurno
                ? criarAgendaToolsParaChat(empresa, assistente, conversa, profissionaisAtivos)
                : Collections.emptyList();
        boolean agendaHabilitadaNoChat = !agendaTools.isEmpty();

        List<CatalogoItem> itensCatalogoAtivos = buscarItensCatalogoAtivos(empresa, assistente);
        boolean ativarCatalogoNesteTurno = !itensCatalogoAtivos.isEmpty()
                && deveAtivarToolsDeCatalogo(conversa, mensagemSanitizada, itensCatalogoAtivos);
        CatalogoToolsFactory.CatalogoToolSession catalogoToolSession = ativarCatalogoNesteTurno
                ? new CatalogoToolsFactory.CatalogoToolSession()
                : null;
        List<EnterpriseTool> catalogoTools = ativarCatalogoNesteTurno
                ? criarCatalogoToolsParaChat(empresa, assistente, itensCatalogoAtivos, catalogoToolSession)
                : Collections.emptyList();
        boolean catalogoHabilitadoNoChat = !catalogoTools.isEmpty();

        List<EnterpriseTool> scopedTools = combinarToolsEscopadas(agendaTools, catalogoTools);
        boolean temToolsDinamicas = !scopedTools.isEmpty();

        // 4. Trava de vencimento do ciclo mensal (antes do cache e da IA, sem renovação gratuita)
        validarVigenciaPlanoEmpresa(empresa);

        // 4.1. Prompt Caching: Consulta em memória L1 / Banco L2 (desativado em turnos com tools dinâmicas de agenda/catálogo)
        long tCache = System.currentTimeMillis();
        CachedPromptResponse cached = !temToolsDinamicas
                ? promptCacheService.get(empresa.getId(), assistente.getId(), assistente.getPromptSistema(), mensagemSanitizada)
                : null;
        trace.setCacheCheckTimeMs(System.currentTimeMillis() - tCache);

        if (cached != null) {
            trace.setCacheHit(true);
            trace.setProviderUsed(resolverProvedorAtivo());
            trace.setTotalLatencyMs(System.currentTimeMillis() - startTime);
            observabilityService.recordTrace(trace);

            Mensagem msgAssistente = new Mensagem(conversa.getId(), "ASSISTENTE", cached.getResposta());
            if (!cached.getFontes().isEmpty()) {
                msgAssistente.setFontes(String.join(", ", cached.getFontes()));
            }
            mensagemRepository.save(msgAssistente);

            return new ChatResponseDTO(conversa.getId(), cached.getResposta(), cached.getFontes(), false, conversa.getStatus());
        }

        // 5. Verificar saldo de interações antes de acionar a IA
        if (empresa.getInteracoesDisponiveis() <= 0) {
            throw new BusinessException("O limite de interações do seu plano foi atingido. Adquira um pacote extra ou faça upgrade de plano para continuar utilizando o chat com IA.");
        }

        // 6. Busca Vetorial Local (Ollama nomic-embed-text 768d) + Recuperação de Contexto no pgvector
        //    Pula busca RAG quando o turno é estritamente operacional de agendamento (economiza embedding + tokens de chunks irrelevantes)
        long tRag = System.currentTimeMillis();
        RagRetrievalResult ragResult = deveExecutarRag(agendaHabilitadaNoChat, mensagemSanitizada)
                ? advancedRagService.retrieveRelevantContext(empresa.getId(), assistente.getId(), mensagemSanitizada)
                : RagRetrievalResult.empty();
        trace.setRagRetrievalTimeMs(System.currentTimeMillis() - tRag);

        String contextoRecuperado = ragResult.getContextText();
        List<String> fontes = ragResult.getSources();

        // 7. Janela de Contexto: Juntar o contexto recuperado com a pergunta do usuário em um prompt estruturado e cacheável
        String promptSistema = montarPromptSistema(
                empresa, assistente, contextoRecuperado,
                agendaHabilitadaNoChat, profissionaisAtivos,
                catalogoHabilitadoNoChat, itensCatalogoAtivos);
        List<ChatMessage> windowedMessages = contextWindowService.buildWindowedMessages(conversa.getId(), promptSistema, mensagemSanitizada);

        int inputEstimatedTokens = contextWindowService.estimateTokens(promptSistema)
                + contextWindowService.estimateTokens(mensagemSanitizada)
                + (temToolsDinamicas ? estimarTokensSchemas(scopedTools) : 0);
        trace.setInputTokens(inputEstimatedTokens);

        // 8. Geração de Resposta (Agente de Ferramentas & Fallback de Resiliência Multi-Provedor)
        LlmProvider provedorAtivo = resolverProvedorAtivo();
        trace.setProviderUsed(provedorAtivo);
        long tLlm = System.currentTimeMillis();
        String respostaBruta;
        int realInputTokens = 0;
        int realOutputTokens = 0;
        long toolTimeMs = 0L;
        try {
            AgentExecutionResult agentResult = temToolsDinamicas
                    ? toolAgentService.runAgentLoop(windowedMessages, scopedTools)
                    : toolAgentService.runAgentLoop(windowedMessages);
            respostaBruta = agentResult.getFinalResponse();
            trace.setToolsUsed(agentResult.getExecutedTools());
            toolTimeMs = agentResult.getToolExecutionTimeMs();
            realInputTokens = agentResult.getInputTokens();
            realOutputTokens = agentResult.getOutputTokens();
        } catch (Exception e) {
            log.warn("Exceção no Agente de Ferramentas: {}. Acionando Fallback de Resiliência Multi-Provedor...", e.getMessage());
            if (resilientLlmService != null) {
                FallbackResult fallbackResult = resilientLlmService.generateWithFallback(windowedMessages, provedorAtivo);
                respostaBruta = fallbackResult.getResponse().content().text();
                trace.setFallbackTriggered(fallbackResult.isFallbackTriggered());
                trace.setProviderUsed(fallbackResult.getProviderUsed());
                if (fallbackResult.getResponse() != null && fallbackResult.getResponse().tokenUsage() != null) {
                    Integer inTok = fallbackResult.getResponse().tokenUsage().inputTokenCount();
                    Integer outTok = fallbackResult.getResponse().tokenUsage().outputTokenCount();
                    if (inTok != null) realInputTokens = inTok;
                    if (outTok != null) realOutputTokens = outTok;
                }
            } else {
                respostaBruta = "Desculpe, estamos enfrentando uma instabilidade temporária no processamento de respostas. Você gostaria de falar com um atendente humano?";
            }
        }
        long llmLoopElapsed = System.currentTimeMillis() - tLlm;
        trace.setToolExecutionTimeMs(toolTimeMs);
        trace.setLlmInferenceTimeMs(Math.max(0L, llmLoopElapsed - toolTimeMs));

        // 9. Guardrails de Saída: Sanitização contra vazamento de prompt de sistema ou segredos
        String respostaFinal = guardrailsService.validateAndSanitizeOutput(respostaBruta, promptSistema);
        if (catalogoHabilitadoNoChat) {
            respostaFinal = enriquecerRespostaComImagensCatalogo(
                    respostaFinal, mensagemSanitizada, catalogoToolSession, empresa.getId(), assistente.getId());
        }
        int finalInputTokens = realInputTokens > 0 ? realInputTokens : inputEstimatedTokens;
        int outputEstimatedTokens = realOutputTokens > 0 ? realOutputTokens : contextWindowService.estimateTokens(respostaFinal);
        trace.setInputTokens(finalInputTokens);
        trace.setOutputTokens(outputEstimatedTokens);
        int totalTokensConversa = Math.max(1, finalInputTokens + outputEstimatedTokens);
        trace.setTotalTokens(totalTokensConversa);

        // 10. REGRA DE NEGÓCIO: Consumir 1 interação no chat e registrar tokens reais na telemetria interna
        consumirInteracaoComSeguranca(empresa, totalTokensConsumidos(totalTokensConversa));

        // 11. Gravação no Prompt Cache (L1 + L2) — apenas quando não houve tools dinâmicas nem ferramentas executadas
        boolean usouFerramentas = trace.getToolsUsed() != null && !trace.getToolsUsed().isEmpty();
        if (!temToolsDinamicas && !usouFerramentas) {
            promptCacheService.put(empresa.getId(), assistente.getId(), assistente.getPromptSistema(), mensagemSanitizada, respostaFinal, fontes);
        }

        // 12. Persistência da resposta do assistente
        Mensagem msgAssistente = new Mensagem(conversa.getId(), "ASSISTENTE", respostaFinal);
        if (!fontes.isEmpty()) {
            msgAssistente.setFontes(String.join(", ", fontes));
        }
        mensagemRepository.save(msgAssistente);

        conversa.setUpdatedAt(LocalDateTime.now());
        conversaRepository.save(conversa);

        // 13. Observabilidade: Registro persistente do trace da requisição
        trace.setTotalLatencyMs(System.currentTimeMillis() - startTime);
        observabilityService.recordTrace(trace);

        return new ChatResponseDTO(conversa.getId(), respostaFinal, fontes, false, conversa.getStatus());
    }

    private long totalTokensConsumidos(int tokensCalculados) {
        return Math.max(1L, tokensCalculados);
    }

    private void consumirInteracaoComSeguranca(Empresa empresa, long tokensReais) {
        if (empresa == null) {
            return;
        }
        long safeTokens = Math.max(0L, tokensReais);
        int atualizados = 0;
        if (empresa.getId() != null) {
            atualizados = empresaRepository.consumirInteracaoAtomicamente(empresa.getId(), safeTokens);
        }
        empresa.consumirInteracaoChat(safeTokens);
        if (atualizados == 0) {
            empresaRepository.save(empresa);
        }
    }

    private void registrarTokensTelemetriaComSeguranca(UUID empresaId, long tokensExtras) {
        if (empresaId == null || tokensExtras <= 0) {
            return;
        }
        try {
            int atualizados = empresaRepository.registrarTokensTelemetria(empresaId, tokensExtras);
            if (atualizados == 0) {
                empresaRepository.findById(empresaId).ifPresent(emp -> {
                    emp.setTokensConsumidos(emp.getTokensConsumidos() + tokensExtras);
                    empresaRepository.save(emp);
                });
            }
        } catch (Exception ex) {
            log.warn("Falha ao registrar telemetria de tokens pós-streaming: {}", ex.getMessage());
        }
    }

    /**
     * Endpoint de Streaming em tempo real (Server-Sent Events) para widgets e aplicações conectadas.
     */
    @Transactional
    public SseEmitter iniciarStreamingPublico(String slugEmpresa, String slugAssistente, ChatRequestDTO request) {
        Empresa empresa = empresaRepository.findBySlug(slugEmpresa)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada com slug: " + slugEmpresa));

        Assistente assistente = assistenteRepository.findBySlugAndEmpresaId(slugAssistente, empresa.getId())
                .orElseGet(() -> buscarAssistentePadrao(empresa.getId()));

        if (!assistente.isWidgetAtivo() && !assistente.temSenha()) {
            throw new BusinessException("O Widget público deste assistente está desativado.");
        }

        if (assistente.temSenha()) {
            String senhaAcesso = request.getSenhaAcesso();
            if (senhaAcesso == null || !passwordEncoder.matches(senhaAcesso.trim(), assistente.getSenha())) {
                throw new BadCredentialsException("Senha incorreta ou acesso não autorizado.");
            }
        }

        String chaveCliente = extrairChaveRateLimit(slugEmpresa, request);
        rateLimitService.validarPerguntaERateLimit(chaveCliente, request.getMensagem());

        Conversa conversa = obterOuCriarConversa(request, empresa.getId(), assistente.getId(), "WIDGET_STREAM");

        long streamStart = System.currentTimeMillis();
        GuardrailResult guardrailResult = guardrailsService.validateInput(request.getMensagem());

        SseEmitter emitter = new SseEmitter(180_000L);

        // 1. Guardrails de Entrada no Streaming: bloquear prompt injection/abuso sem chamar LLM nem gastar tokens
        if (!guardrailResult.isAllowed()) {
            ChatTrace blockedTrace = new ChatTrace();
            blockedTrace.setEmpresaId(empresa.getId());
            blockedTrace.setAssistenteId(assistente.getId());
            blockedTrace.setCanal("WIDGET_STREAM");
            blockedTrace.setGuardrailViolations(guardrailResult.getViolations());
            blockedTrace.setTotalLatencyMs(System.currentTimeMillis() - streamStart);
            observabilityService.recordTrace(blockedTrace);

            mensagemRepository.save(new Mensagem(conversa.getId(), "USUARIO", request.getMensagem()));
            String respostaBloqueio = guardrailResult.getSanitizedText();
            mensagemRepository.save(new Mensagem(conversa.getId(), "ASSISTENTE", respostaBloqueio));

            try {
                emitter.send(SseEmitter.event().name("token").data(com.assistente.empresarial.dto.StreamChunkDTO.token(respostaBloqueio)));
                emitter.send(SseEmitter.event().name("done").data(com.assistente.empresarial.dto.StreamChunkDTO.done(
                        java.util.Map.of("conversaId", conversa.getId(), "status", conversa.getStatus().name(), "bloqueadoGuardrail", true)
                )));
                emitter.complete();
            } catch (Exception ignored) {
                emitter.complete();
            }
            return emitter;
        }

        String msgSanitizada = guardrailResult.getSanitizedText();

        Mensagem msgUser = new Mensagem(conversa.getId(), "USUARIO", msgSanitizada);
        mensagemRepository.save(msgUser);

        // 2. Se solicitou atendimento humano e o WhatsApp (wa.me) está ativo (individual do assistente ou geral da empresa), gera resumo e envia link wa.me
        if (checarSolicitacaoHumano(msgSanitizada) && (assistente.isWhatsappProntoParaTransbordo() || empresa.isWhatsappProntoParaTransbordo())) {
            ChatResponseDTO dtoWhatsapp = executarTransbordoWhatsapp(empresa, assistente, conversa, msgSanitizada);
            try {
                emitter.send(SseEmitter.event().name("token").data(
                        com.assistente.empresarial.dto.StreamChunkDTO.token(dtoWhatsapp.getResposta())));
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("conversaId", conversa.getId());
                meta.put("status", StatusConversa.TRANSFERIDO_WHATSAPP.name());
                meta.put("latenciaMs", System.currentTimeMillis() - streamStart);
                meta.put("modelo", "WHATSAPP");
                meta.put("transbordoWhatsapp", true);
                meta.put("whatsappUrl", dtoWhatsapp.getWhatsappUrl());
                meta.put("resumoAtendimento", dtoWhatsapp.getResumoAtendimento());
                emitter.send(SseEmitter.event().name("done").data(
                        com.assistente.empresarial.dto.StreamChunkDTO.done(meta)));
                emitter.complete();
            } catch (Exception ignored) {
                emitter.complete();
            }
            return emitter;
        }

        // 2b. Se já está em atendimento humano ou solicitou humano (modo portal nativo), envia evento SSE sem gastar tokens
        if (conversa.getStatus() == StatusConversa.EM_ATENDIMENTO_HUMANO
                || conversa.getStatus() == StatusConversa.AGUARDANDO_HUMANO
                || checarSolicitacaoHumano(msgSanitizada)) {

            boolean novaSolicitacao = conversa.getStatus() == StatusConversa.BOT;
            if (novaSolicitacao) {
                conversa.setStatus(StatusConversa.AGUARDANDO_HUMANO);
            }
            conversa.setUpdatedAt(LocalDateTime.now());
            conversaRepository.save(conversa);

            String textoAviso = novaSolicitacao
                    ? "Entendido! Estou transferindo seu atendimento para a nossa equipe de suporte humano. Por favor, aguarde um momento."
                    : (conversa.getStatus() == StatusConversa.EM_ATENDIMENTO_HUMANO
                        ? "Mensagem enviada ao atendente. Em instantes ele responderá por aqui."
                        : "Sua solicitação já está na fila de atendimento humano. Um especialista irá atendê-lo em instantes.");

            if (novaSolicitacao) {
                mensagemRepository.save(new Mensagem(conversa.getId(), "ASSISTENTE", textoAviso));
            }

            humanHandoffService.notificarEvento(new TransbordoEventDTO(
                    novaSolicitacao ? "SOLICITACAO_HUMANO" : "NOVA_MENSAGEM_CLIENTE",
                    conversa.getId(),
                    empresa.getId(),
                    conversa.getClienteNome(),
                    conversa.getStatus(),
                    msgSanitizada,
                    "USUARIO"
            ));

            if (novaSolicitacao) {
                notificarTelegramSeAtivo(empresa, assistente, conversa, msgSanitizada, true);
            }

            try {
                emitter.send(SseEmitter.event().name("token").data(com.assistente.empresarial.dto.StreamChunkDTO.token(textoAviso)));
                emitter.send(SseEmitter.event().name("done").data(com.assistente.empresarial.dto.StreamChunkDTO.done(
                        java.util.Map.of("conversaId", conversa.getId(), "latenciaMs", 0, "modelo", "HUMANO")
                )));
                emitter.complete();
            } catch (Exception ignored) {
                emitter.complete();
            }
            return emitter;
        }

        // 2c. Ativação sob demanda das Tools de Agenda e Catálogo no Streaming SSE do Assistente Público
        List<ProfissionalAgenda> profissionaisAtivos = buscarProfissionaisAgendaAtivos(empresa, assistente);
        boolean ativarAgendaNesteTurno = !profissionaisAtivos.isEmpty()
                && deveAtivarToolsDeAgenda(conversa, msgSanitizada, profissionaisAtivos);
        List<EnterpriseTool> agendaTools = ativarAgendaNesteTurno
                ? criarAgendaToolsParaChat(empresa, assistente, conversa, profissionaisAtivos)
                : Collections.emptyList();
        boolean agendaHabilitadaNoChat = !agendaTools.isEmpty();

        List<CatalogoItem> itensCatalogoAtivos = buscarItensCatalogoAtivos(empresa, assistente);
        boolean ativarCatalogoNesteTurno = !itensCatalogoAtivos.isEmpty()
                && deveAtivarToolsDeCatalogo(conversa, msgSanitizada, itensCatalogoAtivos);
        CatalogoToolsFactory.CatalogoToolSession catalogoToolSession = ativarCatalogoNesteTurno
                ? new CatalogoToolsFactory.CatalogoToolSession()
                : null;
        List<EnterpriseTool> catalogoTools = ativarCatalogoNesteTurno
                ? criarCatalogoToolsParaChat(empresa, assistente, itensCatalogoAtivos, catalogoToolSession)
                : Collections.emptyList();
        boolean catalogoHabilitadoNoChat = !catalogoTools.isEmpty();

        List<EnterpriseTool> scopedTools = combinarToolsEscopadas(agendaTools, catalogoTools);
        boolean temToolsDinamicas = !scopedTools.isEmpty();

        // 3. Trava de vencimento do ciclo mensal antes do cache e da IA no streaming
        validarVigenciaPlanoEmpresa(empresa);

        // 3.1. Prompt Caching antes de acionar RAG/LLM no streaming (habilitado para perguntas estáticas mesmo com módulos ativos)
        long tCacheStream = System.currentTimeMillis();
        CachedPromptResponse cached = !temToolsDinamicas
                ? promptCacheService.get(empresa.getId(), assistente.getId(), assistente.getPromptSistema(), msgSanitizada)
                : null;
        long cacheCheckElapsed = System.currentTimeMillis() - tCacheStream;
        if (cached != null) {
            ChatTrace cacheTrace = new ChatTrace();
            cacheTrace.setEmpresaId(empresa.getId());
            cacheTrace.setAssistenteId(assistente.getId());
            cacheTrace.setCanal("WIDGET_STREAM");
            cacheTrace.setCacheHit(true);
            cacheTrace.setCacheCheckTimeMs(cacheCheckElapsed);
            cacheTrace.setProviderUsed(resolverProvedorAtivo());
            cacheTrace.setTotalLatencyMs(System.currentTimeMillis() - streamStart);
            observabilityService.recordTrace(cacheTrace);

            Mensagem msgAssistente = new Mensagem(conversa.getId(), "ASSISTENTE", cached.getResposta());
            if (!cached.getFontes().isEmpty()) {
                msgAssistente.setFontes(String.join(", ", cached.getFontes()));
            }
            mensagemRepository.save(msgAssistente);

            try {
                if (!cached.getFontes().isEmpty()) {
                    emitter.send(SseEmitter.event().name("fontes").data(
                            com.assistente.empresarial.dto.StreamChunkDTO.fontes(Map.of("fontes", cached.getFontes()))));
                }
                emitter.send(SseEmitter.event().name("token").data(com.assistente.empresarial.dto.StreamChunkDTO.token(cached.getResposta())));
                emitter.send(SseEmitter.event().name("done").data(com.assistente.empresarial.dto.StreamChunkDTO.done(
                        Map.of("conversaId", conversa.getId(), "status", conversa.getStatus().name(), "cacheHit", true)
                )));
                emitter.complete();
            } catch (Exception ignored) {
                emitter.complete();
            }
            return emitter;
        }

        if (empresa.getInteracoesDisponiveis() <= 0) {
            throw new BusinessException("O limite de interações do seu plano foi atingido. Adquira um pacote extra ou faça upgrade de plano para continuar.");
        }

        long tRagStream = System.currentTimeMillis();
        RagRetrievalResult ragResult = deveExecutarRag(agendaHabilitadaNoChat, msgSanitizada)
                ? advancedRagService.retrieveRelevantContext(empresa.getId(), assistente.getId(), msgSanitizada)
                : RagRetrievalResult.empty();
        long ragElapsed = System.currentTimeMillis() - tRagStream;
        String promptSistema = montarPromptSistema(
                empresa, assistente, ragResult.getContextText(),
                agendaHabilitadaNoChat, profissionaisAtivos,
                catalogoHabilitadoNoChat, itensCatalogoAtivos);
        List<ChatMessage> messages = contextWindowService.buildWindowedMessages(conversa.getId(), promptSistema, msgSanitizada);

        int estimatedInputTokens = Math.max(1, contextWindowService.estimateTokens(promptSistema)
                + contextWindowService.estimateTokens(msgSanitizada)
                + (temToolsDinamicas ? estimarTokensSchemas(scopedTools) : 0));
        consumirInteracaoComSeguranca(empresa, estimatedInputTokens);

        final UUID empresaIdFinal = empresa.getId();
        final UUID assistenteIdFinal = assistente.getId();
        final String promptBaseAssistente = assistente.getPromptSistema();
        final List<String> fontesFinal = ragResult.getSources();
        final LlmProvider provedorAtivoStream = resolverProvedorAtivo();

        if (temToolsDinamicas) {
            executarAgenteComStreamingSse(
                    messages, scopedTools, conversa, fontesFinal, emitter,
                    promptSistema, empresaIdFinal, assistenteIdFinal,
                    ragElapsed, streamStart, estimatedInputTokens, provedorAtivoStream,
                    msgSanitizada, catalogoHabilitadoNoChat, catalogoToolSession
            );
            return emitter;
        }

        if (streamingChatService != null) {
            long tLlmStreamStart = System.currentTimeMillis();
            streamingChatService.streamResponse(messages, conversa, fontesFinal, emitter, respostaGerada -> {
                String respostaSanitizada = guardrailsService.validateAndSanitizeOutput(respostaGerada, promptSistema);
                int outputTokens = Math.max(0, contextWindowService.estimateTokens(respostaSanitizada));
                if (outputTokens > 0 && empresaIdFinal != null) {
                    registrarTokensTelemetriaComSeguranca(empresaIdFinal, outputTokens);
                }
                promptCacheService.put(empresaIdFinal, assistenteIdFinal, promptBaseAssistente, msgSanitizada, respostaSanitizada, fontesFinal);

                long totalElapsed = System.currentTimeMillis() - streamStart;
                ChatTrace streamTrace = new ChatTrace();
                streamTrace.setEmpresaId(empresaIdFinal);
                streamTrace.setAssistenteId(assistenteIdFinal);
                streamTrace.setCanal("WIDGET_STREAM");
                streamTrace.setCacheCheckTimeMs(cacheCheckElapsed);
                streamTrace.setRagRetrievalTimeMs(ragElapsed);
                streamTrace.setLlmInferenceTimeMs(Math.max(0L, System.currentTimeMillis() - tLlmStreamStart));
                streamTrace.setTotalLatencyMs(totalElapsed);
                streamTrace.setInputTokens(estimatedInputTokens);
                streamTrace.setOutputTokens(outputTokens);
                streamTrace.setTotalTokens(estimatedInputTokens + outputTokens);
                streamTrace.setProviderUsed(provedorAtivoStream);
                observabilityService.recordTrace(streamTrace);
            });
        }
        return emitter;
    }

    private void executarAgenteComStreamingSse(
            List<ChatMessage> messages,
            List<EnterpriseTool> agendaTools,
            Conversa conversa,
            List<String> fontesFinal,
            SseEmitter emitter,
            String promptSistema,
            UUID empresaIdFinal,
            UUID assistenteIdFinal,
            long ragElapsed,
            long streamStart,
            int estimatedInputTokens,
            LlmProvider provedorAtivo,
            String mensagemUsuario,
            boolean catalogoHabilitadoNoChat,
            CatalogoToolsFactory.CatalogoToolSession catalogoToolSession) {
        CompletableFuture.runAsync(() -> {
            long tLlm = System.currentTimeMillis();
            List<String> toolsUsed = Collections.emptyList();
            LlmProvider providerUsed = provedorAtivo;
            boolean fallbackTriggered = false;
            long toolTimeMs = 0L;
            int realInputTokens = 0;
            int realOutputTokens = 0;
            try {
                if (fontesFinal != null && !fontesFinal.isEmpty()) {
                    emitter.send(SseEmitter.event().name("fontes").data(
                            com.assistente.empresarial.dto.StreamChunkDTO.fontes(Map.of("fontes", fontesFinal))));
                }

                String respostaBruta;
                try {
                    AgentExecutionResult agentResult = toolAgentService.runAgentLoop(messages, agendaTools);
                    respostaBruta = agentResult.getFinalResponse();
                    toolsUsed = agentResult.getExecutedTools();
                    toolTimeMs = agentResult.getToolExecutionTimeMs();
                    realInputTokens = agentResult.getInputTokens();
                    realOutputTokens = agentResult.getOutputTokens();
                } catch (Exception e) {
                    log.warn("Exceção no Agente de Ferramentas (SSE): {}. Acionando fallback...", e.getMessage());
                    if (resilientLlmService != null) {
                        FallbackResult fallbackResult = resilientLlmService.generateWithFallback(messages, provedorAtivo);
                        respostaBruta = fallbackResult.getResponse().content().text();
                        fallbackTriggered = fallbackResult.isFallbackTriggered();
                        providerUsed = fallbackResult.getProviderUsed();
                    } else {
                        respostaBruta = "Desculpe, ocorreu uma instabilidade temporária ao consultar o assistente. Tente novamente em instantes.";
                    }
                }

                long llmLoopElapsed = System.currentTimeMillis() - tLlm;
                String respostaFinal = guardrailsService.validateAndSanitizeOutput(respostaBruta, promptSistema);
                if (catalogoHabilitadoNoChat) {
                    respostaFinal = enriquecerRespostaComImagensCatalogo(
                            respostaFinal, mensagemUsuario, catalogoToolSession, empresaIdFinal, assistenteIdFinal);
                }

                String[] words = respostaFinal.split("(?<=\\s)");
                for (String word : words) {
                    emitter.send(SseEmitter.event().name("token").data(
                            com.assistente.empresarial.dto.StreamChunkDTO.token(word)));
                    Thread.sleep(12);
                }

                Mensagem msgAssistente = new Mensagem(conversa.getId(), "ASSISTENTE", respostaFinal);
                if (fontesFinal != null && !fontesFinal.isEmpty()) {
                    msgAssistente.setFontes(String.join(", ", fontesFinal));
                }
                mensagemRepository.save(msgAssistente);

                conversa.setUpdatedAt(LocalDateTime.now());
                conversaRepository.save(conversa);

                int finalInputTokens = realInputTokens > 0 ? realInputTokens : estimatedInputTokens;
                int outputTokens = realOutputTokens > 0 ? realOutputTokens : Math.max(0, contextWindowService.estimateTokens(respostaFinal));
                int deltaExtraTokens = Math.max(0, (finalInputTokens - estimatedInputTokens)) + outputTokens;
                if (deltaExtraTokens > 0 && empresaIdFinal != null) {
                    registrarTokensTelemetriaComSeguranca(empresaIdFinal, deltaExtraTokens);
                }

                ChatTrace streamTrace = new ChatTrace();
                streamTrace.setEmpresaId(empresaIdFinal);
                streamTrace.setAssistenteId(assistenteIdFinal);
                streamTrace.setCanal("WIDGET_STREAM");
                streamTrace.setRagRetrievalTimeMs(ragElapsed);
                streamTrace.setToolExecutionTimeMs(toolTimeMs);
                streamTrace.setLlmInferenceTimeMs(Math.max(0L, llmLoopElapsed - toolTimeMs));
                streamTrace.setTotalLatencyMs(System.currentTimeMillis() - streamStart);
                streamTrace.setInputTokens(finalInputTokens);
                streamTrace.setOutputTokens(outputTokens);
                streamTrace.setTotalTokens(finalInputTokens + outputTokens);
                streamTrace.setToolsUsed(toolsUsed);
                streamTrace.setProviderUsed(providerUsed);
                streamTrace.setFallbackTriggered(fallbackTriggered);
                observabilityService.recordTrace(streamTrace);

                emitter.send(SseEmitter.event().name("done").data(
                        com.assistente.empresarial.dto.StreamChunkDTO.done(Map.of(
                                "conversaId", conversa.getId(),
                                "status", conversa.getStatus().name()
                        ))));
                emitter.complete();
            } catch (Exception e) {
                log.error("Erro no fluxo SSE com Tools de Agenda: {}", e.getMessage(), e);
                try {
                    emitter.send(SseEmitter.event().name("error").data(
                            com.assistente.empresarial.dto.StreamChunkDTO.error("Ocorreu uma instabilidade temporária ao processar a solicitação.")));
                    emitter.complete();
                } catch (Exception ignored) {
                    emitter.completeWithError(e);
                }
            }
        });
    }

    // =========================================================================
    // Operações do Painel de Transbordo Humano em Tempo Real (SSE)
    // =========================================================================

    public SseEmitter conectarPainelTransbordoEmpresa() {
        UUID empresaId = obterEmpresaIdContexto();
        return humanHandoffService.conectarPainelEmpresa(empresaId);
    }

    public SseEmitter conectarEventosConversaPublica(UUID conversaId) {
        return humanHandoffService.conectarConversaCliente(conversaId);
    }

    public List<Conversa> listarFilaTransbordoHumano() {
        UUID empresaId = obterEmpresaIdContexto();
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirPermissao(PermissaoFuncionario.ATENDIMENTO_HUMANO);
        }
        return conversaRepository.findByEmpresaIdAndStatusInOrderByUpdatedAtDesc(
                        empresaId,
                        List.of(StatusConversa.AGUARDANDO_HUMANO, StatusConversa.EM_ATENDIMENTO_HUMANO)
                ).stream()
                .filter(c -> permissaoAcessoService == null || permissaoAcessoService.podeAcessarAssistente(c.getAssistenteId()))
                .toList();
    }

    @Transactional
    public Conversa assumirAtendimentoHumano(UUID conversaId) {
        UUID empresaId = obterEmpresaIdContexto();
        Conversa conversa = conversaRepository.findByIdAndEmpresaId(conversaId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversa não encontrada ou não pertence à sua empresa."));
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirPermissaoNoAssistente(PermissaoFuncionario.ATENDIMENTO_HUMANO, conversa.getAssistenteId());
        }

        boolean jaAssumido = conversa.getStatus() == StatusConversa.EM_ATENDIMENTO_HUMANO;
        conversa.setStatus(StatusConversa.EM_ATENDIMENTO_HUMANO);
        conversa.setUpdatedAt(LocalDateTime.now());
        Conversa salva = conversaRepository.save(conversa);

        String aviso = "Um especialista humano assumiu o seu atendimento.";
        mensagemRepository.save(new Mensagem(conversa.getId(), "ATENDENTE", aviso));

        humanHandoffService.notificarEvento(new TransbordoEventDTO(
                "ATENDIMENTO_ASSUMIDO",
                conversa.getId(),
                empresaId,
                conversa.getClienteNome(),
                StatusConversa.EM_ATENDIMENTO_HUMANO,
                aviso,
                "ATENDENTE"
        ));

        if (!jaAssumido && telegramNotificationService != null) {
            Assistente assistenteConversa = buscarAssistenteDaConversa(salva);
            empresaRepository.findById(empresaId).ifPresent(emp ->
                    telegramNotificationService.notificarAtendimentoAssumidoAssincrono(emp, assistenteConversa, salva));
        }

        return salva;
    }

    @Transactional
    public Mensagem responderComoAtendenteHumano(UUID conversaId, String textoMensagem) {
        if (textoMensagem == null || textoMensagem.trim().isEmpty()) {
            throw new BusinessException("A mensagem do atendente não pode ser vazia.");
        }
        UUID empresaId = obterEmpresaIdContexto();
        Conversa conversa = conversaRepository.findByIdAndEmpresaId(conversaId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversa não encontrada ou não pertence à sua empresa."));
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirPermissaoNoAssistente(PermissaoFuncionario.ATENDIMENTO_HUMANO, conversa.getAssistenteId());
        }

        boolean estavaAguardando = conversa.getStatus() != StatusConversa.EM_ATENDIMENTO_HUMANO;
        conversa.setStatus(StatusConversa.EM_ATENDIMENTO_HUMANO);
        conversa.setUpdatedAt(LocalDateTime.now());
        conversaRepository.save(conversa);

        Mensagem msgAtendente = new Mensagem(conversa.getId(), "ATENDENTE", textoMensagem.trim());
        Mensagem salva = mensagemRepository.save(msgAtendente);

        humanHandoffService.notificarEvento(new TransbordoEventDTO(
                "RESPOSTA_ATENDENTE",
                conversa.getId(),
                empresaId,
                conversa.getClienteNome(),
                StatusConversa.EM_ATENDIMENTO_HUMANO,
                salva.getConteudo(),
                "ATENDENTE"
        ));

        if (estavaAguardando && telegramNotificationService != null) {
            Assistente assistenteConversa = buscarAssistenteDaConversa(conversa);
            empresaRepository.findById(empresaId).ifPresent(emp ->
                    telegramNotificationService.notificarAtendimentoAssumidoAssincrono(emp, assistenteConversa, conversa));
        }

        return salva;
    }

    @Transactional
    public Conversa encerrarAtendimentoHumano(UUID conversaId, boolean devolverParaBot) {
        UUID empresaId = obterEmpresaIdContexto();
        Conversa conversa = conversaRepository.findByIdAndEmpresaId(conversaId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversa não encontrada ou não pertence à sua empresa."));
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirPermissaoNoAssistente(PermissaoFuncionario.ATENDIMENTO_HUMANO, conversa.getAssistenteId());
        }

        StatusConversa novoStatus = devolverParaBot ? StatusConversa.BOT : StatusConversa.FINALIZADA;
        conversa.setStatus(novoStatus);
        conversa.setUpdatedAt(LocalDateTime.now());
        Conversa salva = conversaRepository.save(conversa);

        String aviso = devolverParaBot
                ? "Atendimento humano concluído. O assistente virtual voltou a ficar disponível para novas dúvidas."
                : "Atendimento encerrado. Agradecemos o seu contato!";
        mensagemRepository.save(new Mensagem(conversa.getId(), "ASSISTENTE", aviso));

        humanHandoffService.notificarEvento(new TransbordoEventDTO(
                "ATENDIMENTO_ENCERRADO",
                conversa.getId(),
                empresaId,
                conversa.getClienteNome(),
                novoStatus,
                aviso,
                "SISTEMA"
        ));

        if (telegramNotificationService != null) {
            Assistente assistenteConversa = buscarAssistenteDaConversa(salva);
            empresaRepository.findById(empresaId).ifPresent(emp ->
                    telegramNotificationService.notificarAtendimentoEncerradoAssincrono(emp, assistenteConversa, salva, devolverParaBot));
        }

        return salva;
    }

    private Assistente buscarAssistenteDaConversa(Conversa conversa) {
        if (conversa == null || conversa.getAssistenteId() == null || conversa.getEmpresaId() == null) {
            return null;
        }
        return assistenteRepository.findByIdAndEmpresaId(conversa.getAssistenteId(), conversa.getEmpresaId()).orElse(null);
    }

    private ChatResponseDTO executarTransbordoWhatsapp(Empresa empresa, Assistente assistente, Conversa conversa, String mensagemUsuario) {
        List<Mensagem> historico = mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversa.getId());
        WhatsAppTransbordoService.WhatsAppTransbordoResult transbordo =
                whatsAppTransbordoService.gerarTransbordoWhatsapp(empresa, assistente, conversa, historico, mensagemUsuario);

        conversa.setStatus(StatusConversa.TRANSFERIDO_WHATSAPP);
        conversa.setResumoTransbordo(transbordo.resumo());
        conversa.setUpdatedAt(LocalDateTime.now());
        conversaRepository.save(conversa);

        boolean chatwootPronto = (assistente != null && assistente.isChatwootPronto())
                || (empresa != null && empresa.isChatwootPronto());
        String respostaCordial = chatwootPronto
                ? "Perfeito! Clique no botão abaixo para continuar seu atendimento pelo WhatsApp com a nossa equipe — todo o histórico desta conversa será enviado automaticamente ao atendente:"
                : "Perfeito! Preparei um resumo do nosso atendimento para você não precisar repetir tudo. "
                  + "Clique no botão abaixo para continuar diretamente no WhatsApp com a nossa equipe:";
        mensagemRepository.save(new Mensagem(conversa.getId(), "ASSISTENTE", respostaCordial));

        if (telegramNotificationService != null
                && ((assistente != null && assistente.isTelegramProntoParaNotificar())
                    || (empresa != null && empresa.isTelegramProntoParaNotificar()))) {
            telegramNotificationService.notificarTransbordoWhatsappAssincrono(
                    empresa, assistente, conversa, transbordo.protocoloCurto(), transbordo.resumo());
        }

        ChatResponseDTO dto = new ChatResponseDTO(
                conversa.getId(),
                respostaCordial,
                Collections.emptyList(),
                true,
                StatusConversa.TRANSFERIDO_WHATSAPP
        );
        dto.setTransbordoWhatsapp(true);
        dto.setWhatsappUrl(transbordo.whatsappUrl());
        dto.setResumoAtendimento(transbordo.resumo());
        return dto;
    }

    /**
     * Transbordo humano quando o cliente já está conversando com a IA diretamente no WhatsApp (via Chatwoot Agent Bot).
     * Não gera link wa.me — prepara resumo, marca a conversa em atendimento humano e sinaliza ao Agent Bot para
     * publicar Nota Privada e alternar o status no Chatwoot de pending -> open.
     */
    private ChatResponseDTO executarTransbordoWhatsappDireto(Empresa empresa,
                                                             Assistente assistente,
                                                             Conversa conversa,
                                                             String mensagemUsuario) {
        List<Mensagem> historico = mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversa.getId());
        String resumo = whatsAppTransbordoService.gerarResumoConversa(empresa, conversa, historico, mensagemUsuario);

        conversa.setStatus(StatusConversa.EM_ATENDIMENTO_HUMANO);
        conversa.setResumoTransbordo(resumo);
        conversa.setUpdatedAt(LocalDateTime.now());
        conversaRepository.save(conversa);

        String respostaTransferencia = (assistente != null
                && assistente.getWhatsappMensagemTransbordo() != null
                && !assistente.getWhatsappMensagemTransbordo().isBlank())
                ? assistente.getWhatsappMensagemTransbordo().trim()
                : "Certo! Já estou transferindo seu atendimento para um dos nossos atendentes. Só um instante!";

        mensagemRepository.save(new Mensagem(conversa.getId(), "ASSISTENTE", respostaTransferencia));

        ChatResponseDTO dto = new ChatResponseDTO(
                conversa.getId(),
                respostaTransferencia,
                Collections.emptyList(),
                true,
                StatusConversa.EM_ATENDIMENTO_HUMANO
        );
        dto.setResumoAtendimento(resumo);
        return dto;
    }

    private void notificarTelegramSeAtivo(Empresa empresa, Assistente assistente, Conversa conversa, String mensagemCliente, boolean novaSolicitacao) {
        if (telegramNotificationService != null && empresa != null
                && ((assistente != null && assistente.isTelegramProntoParaNotificar())
                    || empresa.isTelegramProntoParaNotificar())) {
            telegramNotificationService.notificarTransbordoAssincrono(empresa, assistente, conversa, mensagemCliente, novaSolicitacao);
        }
    }

    private String extrairChaveRateLimit(String slugEmpresa, ChatRequestDTO request) {
        String idCliente = request.getClienteIdentificador();
        if (idCliente == null || idCliente.trim().isEmpty()) {
            idCliente = request.getConversaId() != null ? request.getConversaId().toString() : "anon";
        }
        return slugEmpresa + ":" + idCliente.trim();
    }

    private LlmProvider resolverProvedorAtivo() {
        if (chatLanguageModel instanceof DynamicChatLanguageModel dynamicModel) {
            LlmProvider prov = dynamicModel.getActiveProvider();
            if (prov != null) {
                return prov;
            }
        }
        return null;
    }

    private List<ProfissionalAgenda> buscarProfissionaisAgendaAtivos(Empresa empresa, Assistente assistente) {
        if (agendaToolsFactory == null || empresa == null || assistente == null) {
            return Collections.emptyList();
        }
        try {
            return agendaToolsFactory.buscarProfissionaisAtivosSeAgendaHabilitada(assistente, empresa.getId());
        } catch (Exception e) {
            log.warn("Falha ao buscar profissionais ativos da agenda para assistente {}: {}", assistente.getId(), e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<EnterpriseTool> criarAgendaToolsParaChat(
            Empresa empresa,
            Assistente assistente,
            Conversa conversa,
            List<ProfissionalAgenda> profissionaisAtivos) {
        if (agendaToolsFactory == null || empresa == null || assistente == null || profissionaisAtivos == null || profissionaisAtivos.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            // Como os profissionais ativos já são injetados de forma compacta no SystemMessage,
            // omitimos 'listarProfissionais' no chat para cortar tokens e evitar chamadas redundantes de tool.
            return agendaToolsFactory.criarFerramentasParaProfissionais(
                    assistente,
                    empresa.getId(),
                    conversa != null ? conversa.getId() : null,
                    profissionaisAtivos,
                    false
            );
        } catch (Exception e) {
            log.warn("Falha ao inicializar ferramentas de agenda para assistente {}: {}", assistente.getId(), e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<CatalogoItem> buscarItensCatalogoAtivos(Empresa empresa, Assistente assistente) {
        if (catalogoToolsFactory == null || empresa == null || assistente == null) {
            return Collections.emptyList();
        }
        try {
            return catalogoToolsFactory.buscarItensAtivosSeCatalogoHabilitado(assistente, empresa.getId());
        } catch (Exception e) {
            log.warn("Falha ao buscar itens ativos do catálogo para assistente {}: {}", assistente.getId(), e.getMessage());
            return Collections.emptyList();
        }
    }

    private List<EnterpriseTool> criarCatalogoToolsParaChat(
            Empresa empresa,
            Assistente assistente,
            List<CatalogoItem> itensAtivos,
            CatalogoToolsFactory.CatalogoToolSession session) {
        if (catalogoToolsFactory == null || empresa == null || assistente == null || itensAtivos == null || itensAtivos.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return catalogoToolsFactory.criarFerramentasParaItens(assistente, empresa.getId(), itensAtivos, session);
        } catch (Exception e) {
            log.warn("Falha ao inicializar ferramentas de catálogo para assistente {}: {}", assistente.getId(), e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * Garante entrega confiável das imagens do catálogo na resposta final mesmo quando modelos menores
     * (como Ollama local) omitem ou corrompem o Markdown de imagem retornado pelas ferramentas.
     */
    String enriquecerRespostaComImagensCatalogo(
            String respostaFinal,
            String mensagemUsuario,
            CatalogoToolsFactory.CatalogoToolSession session,
            UUID empresaId,
            UUID assistenteId) {
        if (respostaFinal == null) {
            return "";
        }

        // 1. Limpa eventual URL interna do Docker (host.docker.internal) que a LLM tenha ecoado do histórico
        String textoAtual = respostaFinal.replaceAll(
                "https?://[^/\\s)]*docker\\.internal(?::\\d+)?(/api/publico/catalogo/imagens/[^\\s)]+)",
                "$1"
        );

        boolean pediuFoto = ehPedidoDeFotoCatalogo(mensagemUsuario);
        List<CatalogoItemResponseDTO> consultados = (session != null) ? session.getItensConsultados() : Collections.emptyList();
        List<CatalogoItemResponseDTO> candidatosComImagem = consultados.stream()
                .filter(this::itemPossuiImagem)
                .toList();

        // Se o cliente pediu explicitamente foto/imagem e a LLM não trouxe nenhum item com imagem via tool,
        // consulta o catálogo enriquecido para localizar o item correspondente.
        if (pediuFoto && candidatosComImagem.isEmpty() && catalogoToolsFactory != null && empresaId != null && assistenteId != null) {
            try {
                List<CatalogoItemResponseDTO> todosComFoto = catalogoToolsFactory
                        .buscarItensEnriquecidosParaChat(empresaId, assistenteId, 10)
                        .stream()
                        .filter(this::itemPossuiImagem)
                        .toList();
                if (todosComFoto.size() == 1) {
                    candidatosComImagem = todosComFoto;
                } else if (!todosComFoto.isEmpty()) {
                    String msgNorm = mensagemUsuario != null ? normalizarTextoSimples(mensagemUsuario) : "";
                    String respNorm = normalizarTextoSimples(textoAtual);
                    List<CatalogoItemResponseDTO> mencionados = todosComFoto.stream()
                            .filter(i -> contemCampoSignificativo(msgNorm, i.getNome()) || contemCampoSignificativo(respNorm, i.getNome()))
                            .toList();
                    candidatosComImagem = !mencionados.isEmpty() ? mencionados : Collections.emptyList();
                }
            } catch (Exception e) {
                log.debug("Não foi possível consultar imagens fallback do catálogo: {}", e.getMessage());
            }
        }

        if (candidatosComImagem.isEmpty()) {
            return textoAtual;
        }

        // 2. Verifica se a resposta já contém alguma imagem válida de um dos itens candidatos
        String textoLower = textoAtual.toLowerCase(Locale.ROOT);
        for (CatalogoItemResponseDTO item : candidatosComImagem) {
            for (String url : extrairUrlsImagensDto(item)) {
                if (textoLower.contains(url.toLowerCase(Locale.ROOT))) {
                    return textoAtual;
                }
            }
        }

        // 3. Seleciona quais itens devem ter imagem anexada
        String msgNorm = mensagemUsuario != null ? normalizarTextoSimples(mensagemUsuario) : "";
        String respNorm = normalizarTextoSimples(textoAtual);
        List<CatalogoItemResponseDTO> selecionados = new ArrayList<>();

        if (pediuFoto || (session != null && session.isUsouDetalharItem())) {
            for (CatalogoItemResponseDTO item : candidatosComImagem) {
                if (contemCampoSignificativo(msgNorm, item.getNome()) || contemCampoSignificativo(respNorm, item.getNome())) {
                    selecionados.add(item);
                }
            }
            if (selecionados.isEmpty()) {
                selecionados.addAll(candidatosComImagem.subList(0, Math.min(2, candidatosComImagem.size())));
            }
        } else {
            // Turno normal de consulta ao catálogo (preço, disponibilidade, descrição):
            // anexa foto quando o item foi mencionado na resposta ou quando a busca retornou item único
            boolean respostaPareceErroNaoEncontrado = respNorm.contains("nao consegui encontrar")
                    || respNorm.contains("nao encontrei")
                    || respNorm.contains("nenhum produto")
                    || respNorm.contains("nenhum servico");
            if (!respostaPareceErroNaoEncontrado) {
                for (CatalogoItemResponseDTO item : candidatosComImagem) {
                    if (contemCampoSignificativo(respNorm, item.getNome())
                            || contemCampoSignificativo(msgNorm, item.getNome())
                            || candidatosComImagem.size() == 1) {
                        selecionados.add(item);
                    }
                    if (selecionados.size() >= 2) {
                        break;
                    }
                }
            }
        }

        if (selecionados.isEmpty()) {
            return textoAtual;
        }

        // 4. Se o cliente pediu foto e o modelo afirmou erroneamente que não há foto, corrige a resposta
        if (pediuFoto && respostaNegaExistenciaDeFoto(respNorm)) {
            StringBuilder corrigida = new StringBuilder();
            if (selecionados.size() == 1) {
                CatalogoItemResponseDTO unico = selecionados.get(0);
                corrigida.append("Sim! Aqui está a foto de **").append(unico.getNome()).append("**:");
                for (String url : extrairUrlsImagensDto(unico)) {
                    corrigida.append("\n\n![").append(sanitizarAltMarkdown(unico.getNome())).append("](").append(url).append(")");
                }
            } else {
                corrigida.append("Sim! Aqui estão as fotos disponíveis no catálogo:");
                for (CatalogoItemResponseDTO item : selecionados) {
                    String url = extrairUrlsImagensDto(item).get(0);
                    corrigida.append("\n\n**").append(item.getNome()).append("**\n![").append(sanitizarAltMarkdown(item.getNome())).append("](").append(url).append(")");
                }
            }
            return corrigida.toString();
        }

        // 5. Anexa o Markdown das imagens ao final da resposta
        StringBuilder sb = new StringBuilder(textoAtual.trim());
        int totalAnexadas = 0;
        for (CatalogoItemResponseDTO item : selecionados) {
            List<String> urls = extrairUrlsImagensDto(item);
            if (urls.isEmpty()) continue;
            int maxPorItem = (pediuFoto && selecionados.size() == 1) ? Math.min(3, urls.size()) : 1;
            for (int i = 0; i < maxPorItem && totalAnexadas < 3; i++) {
                sb.append("\n\n![").append(sanitizarAltMarkdown(item.getNome())).append("](").append(urls.get(i)).append(")");
                totalAnexadas++;
            }
        }
        return sb.toString();
    }

    private boolean itemPossuiImagem(CatalogoItemResponseDTO dto) {
        return !extrairUrlsImagensDto(dto).isEmpty();
    }

    private List<String> extrairUrlsImagensDto(CatalogoItemResponseDTO dto) {
        if (dto == null) return Collections.emptyList();
        List<String> urls = new ArrayList<>();
        if (dto.getImagens() != null) {
            for (CatalogoImagemResponseDTO img : dto.getImagens()) {
                if (img != null && img.getUrl() != null && !img.getUrl().isBlank() && !urls.contains(img.getUrl())) {
                    urls.add(img.getUrl().trim());
                }
            }
        }
        if (urls.isEmpty() && dto.getImagemPrincipalUrl() != null && !dto.getImagemPrincipalUrl().isBlank()) {
            urls.add(dto.getImagemPrincipalUrl().trim());
        }
        return urls;
    }

    private boolean ehPedidoDeFotoCatalogo(String mensagem) {
        if (mensagem == null || mensagem.isBlank()) return false;
        String norm = normalizarTextoSimples(mensagem);
        return norm.contains("foto") || norm.contains("imagem") || norm.contains("imagens")
                || norm.contains("mostra") || norm.contains("mostrar") || norm.contains("visualizar");
    }

    private boolean respostaNegaExistenciaDeFoto(String respNorm) {
        if (respNorm == null || respNorm.isBlank()) return false;
        return respNorm.contains("nao consegui encontrar informacoes sobre foto")
                || respNorm.contains("nao encontrei informacoes sobre foto")
                || respNorm.contains("nao encontrei foto")
                || respNorm.contains("nao encontrei imagens")
                || respNorm.contains("nao tenho foto")
                || respNorm.contains("nao tenho imagens")
                || respNorm.contains("nao possui foto")
                || respNorm.contains("nao ha foto")
                || respNorm.contains("nao ha imagens")
                || respNorm.contains("sem foto");
    }

    private String sanitizarAltMarkdown(String nome) {
        if (nome == null || nome.isBlank()) return "Imagem do catálogo";
        return nome.replace("[", "").replace("]", "").replace("(", "").replace(")", "").trim();
    }

    private List<EnterpriseTool> combinarToolsEscopadas(List<EnterpriseTool> agendaTools, List<EnterpriseTool> catalogoTools) {
        boolean semAgenda = agendaTools == null || agendaTools.isEmpty();
        boolean semCatalogo = catalogoTools == null || catalogoTools.isEmpty();
        if (semAgenda && semCatalogo) {
            return Collections.emptyList();
        }
        if (semCatalogo) {
            return agendaTools;
        }
        if (semAgenda) {
            return catalogoTools;
        }
        List<EnterpriseTool> combinadas = new ArrayList<>(agendaTools.size() + catalogoTools.size());
        combinadas.addAll(agendaTools);
        combinadas.addAll(catalogoTools);
        return Collections.unmodifiableList(combinadas);
    }

    /**
     * Decide de forma determinística (custo zero de tokens) se as tools do Catálogo Inteligente devem ser anexadas neste turno.
     */
    boolean deveAtivarToolsDeCatalogo(Conversa conversa, String mensagemAtual, List<CatalogoItem> itensAtivos) {
        if (ehMensagemRelacionadaCatalogo(mensagemAtual, itensAtivos)) {
            return true;
        }
        return conversaEstaEmFluxoDeCatalogo(conversa, itensAtivos);
    }

    boolean ehMensagemRelacionadaCatalogo(String mensagem, List<CatalogoItem> itensAtivos) {
        if (mensagem == null || mensagem.isBlank()) {
            return false;
        }
        String norm = normalizarTextoSimples(mensagem);

        String[] termosCatalogo = {
                "produto", "servico", "procedimento", "catalogo", "cardapio", "portfolio",
                "preco", "valor", "custa", "quanto", "promocao", "desconto", "oferta", "barato", "caro",
                "estoque", "disponivel", "disponibilidade", "tem ", "voces tem", "voces vendem", "oferecem",
                "comprar", "adquirir", "contratar", "encomendar", "orcamento",
                "comparar", "compara", "diferenca", "qual melhor", "recomenda", "indica", "sugere", "opcoes",
                "categoria", "variacao", "tamanho", "cor", "modelo", "voltagem", "sabor", "pacote",
                "sku", "codigo", "fornecedor", "marca", "duracao", "quanto tempo", "foto", "imagem", "imagens",
                "mostra", "mostrar", "detalhe", "detalhes", "regras", "condicoes", "preparo", "garantia"
        };
        for (String termo : termosCatalogo) {
            if (norm.contains(termo)) {
                return true;
            }
        }

        // Menção a nome, categoria, SKU ou tags de qualquer item ativo do catálogo
        if (itensAtivos != null) {
            for (CatalogoItem item : itensAtivos) {
                if (contemTermoDeItemCatalogo(norm, item)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean conversaEstaEmFluxoDeCatalogo(Conversa conversa, List<CatalogoItem> itensAtivos) {
        if (conversa == null || conversa.getId() == null) {
            return false;
        }
        try {
            List<Mensagem> historico = mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversa.getId());
            if (historico == null || historico.isEmpty()) {
                return false;
            }
            int inicio = Math.max(0, historico.size() - 6);
            for (int i = historico.size() - 1; i >= inicio; i--) {
                String conteudo = historico.get(i).getConteudo();
                if (conteudo == null || conteudo.isBlank()) continue;
                String norm = normalizarTextoSimples(conteudo);
                if (norm.contains("r$") || norm.contains("estoque") || norm.contains("catalogo")
                        || norm.contains("promocao") || norm.contains("variac") || norm.contains("sku")) {
                    return true;
                }
                if (itensAtivos != null) {
                    for (CatalogoItem item : itensAtivos) {
                        if (contemTermoDeItemCatalogo(norm, item)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private boolean contemTermoDeItemCatalogo(String textoNormalizado, CatalogoItem item) {
        if (item == null || textoNormalizado == null || textoNormalizado.isBlank()) {
            return false;
        }
        if (contemCampoSignificativo(textoNormalizado, item.getNome())) return true;
        if (contemCampoSignificativo(textoNormalizado, item.getCategoria())) return true;
        if (contemCampoSignificativo(textoNormalizado, item.getDescricao())) return true;
        if (item.getSku() != null && !item.getSku().isBlank()
                && textoNormalizado.contains(normalizarTextoSimples(item.getSku()))) {
            return true;
        }
        if (item.getTags() != null && !item.getTags().isBlank()) {
            for (String tag : item.getTags().split("[,;|]+")) {
                if (contemCampoSignificativo(textoNormalizado, tag)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean contemCampoSignificativo(String textoNormalizado, String campo) {
        if (campo == null || campo.isBlank() || textoNormalizado == null || textoNormalizado.isBlank()) {
            return false;
        }
        String campoNorm = normalizarTextoSimples(campo).trim();
        if (campoNorm.length() >= 3 && textoNormalizado.contains(campoNorm)) {
            return true;
        }
        for (String token : campoNorm.split("[^a-z0-9]+")) {
            if (token.length() >= 4 && !token.equals("para") && !token.equals("como") && !token.equals("geral")
                    && CatalogoService.tokenCombinaComCampo(token, textoNormalizado)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Decide de forma determinística (custo zero de tokens) se as tools de agenda devem ser anexadas neste turno.
     * Beneficia Ollama (CPU/KV-cache), Gemini e OpenAI (economia de ~1.000+ tokens por turno fora de agenda).
     */
    boolean deveAtivarToolsDeAgenda(Conversa conversa, String mensagemAtual, List<ProfissionalAgenda> profissionaisAtivos) {
        if (ehMensagemRelacionadaAgenda(mensagemAtual, profissionaisAtivos)) {
            return true;
        }
        return conversaEstaEmFluxoDeAgenda(conversa, profissionaisAtivos);
    }

    boolean ehMensagemRelacionadaAgenda(String mensagem, List<ProfissionalAgenda> profissionaisAtivos) {
        if (mensagem == null || mensagem.isBlank()) {
            return false;
        }
        String norm = normalizarTextoSimples(mensagem);

        // 1. Termos explícitos de agendamento, reagendamento, cancelamento, disponibilidade e profissionais
        String[] termosAgenda = {
                "agend", "marcar", "remarcar", "reagend", "desmarcar", "cancelar",
                "consulta", "horario", "vaga", "disponib", "protocolo", "agd-",
                "doutor", "doutora", "medico", "medica", "dentista", "psicolog",
                "profissional", "especialista", "atendem", "atende", "sessao",
                "exame", "retorno", "avaliacao", "compromisso"
        };
        for (String termo : termosAgenda) {
            if (norm.contains(termo)) {
                return true;
            }
        }

        // 2. Abreviações "dr " / "dra "
        if (norm.matches(".*\\b(dr|dra)\\b.*")) {
            return true;
        }

        // 3. Datas, dias da semana ou horários explícitos (ex: "amanhã", "10:00", "14h", "03/12")
        if (norm.matches(".*\\b(hoje|amanha|segunda|terca|quarta|quinta|sexta|sabado|domingo)\\b.*")
                || norm.matches(".*\\b\\d{1,2}[:h]\\d{0,2}\\b.*")
                || norm.matches(".*\\b\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?\\b.*")) {
            return true;
        }

        // 4. Menção ao nome ou especialidade de algum profissional ativo cadastrado
        if (profissionaisAtivos != null) {
            for (ProfissionalAgenda p : profissionaisAtivos) {
                if (contemNomeProfissional(norm, p.getNome()) || contemNomeProfissional(norm, p.getEspecialidade())) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean conversaEstaEmFluxoDeAgenda(Conversa conversa, List<ProfissionalAgenda> profissionaisAtivos) {
        if (conversa == null || conversa.getId() == null) {
            return false;
        }
        try {
            List<Mensagem> historico = mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversa.getId());
            if (historico == null || historico.isEmpty()) {
                return false;
            }
            int inicio = Math.max(0, historico.size() - 5);
            for (int i = inicio; i < historico.size(); i++) {
                String conteudo = historico.get(i).getConteudo();
                if (conteudo == null || conteudo.isBlank()) {
                    continue;
                }
                String norm = normalizarTextoSimples(conteudo);
                if (norm.contains("agend") || norm.contains("horario") || norm.contains("consulta")
                        || norm.contains("protocolo") || norm.contains("agd-")
                        || norm.contains("telefone com ddd") || norm.contains("nome completo")
                        || norm.contains("reagend") || norm.contains("cancelar")
                        || norm.contains("qual profissional") || norm.contains("profissionais disponiveis")) {
                    return true;
                }
                if (profissionaisAtivos != null) {
                    for (ProfissionalAgenda p : profissionaisAtivos) {
                        if (contemNomeProfissional(norm, p.getNome())) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /**
     * Evita rodar embedding + busca RAG (e injetar chunks longos) quando o turno é estritamente operacional
     * de agendamento (ex: "quero agendar amanhã às 10h", "sim confirmo", "meu telefone é...").
     */
    boolean deveExecutarRag(boolean agendaHabilitadaNoChat, String mensagem) {
        if (!agendaHabilitadaNoChat) {
            return true;
        }
        if (mensagem == null || mensagem.isBlank()) {
            return false;
        }
        String norm = normalizarTextoSimples(mensagem);
        String[] termosDocumentais = {
                "preco", "valor", "custa", "custo", "plano", "convenio", "unimed", "amil",
                "bradesco", "sulamerica", "endereco", "localizacao", "onde fica", "estacionamento",
                "pagamento", "pix", "cartao", "parcel", "documento", "manual", "politica",
                "garantia", "prazo", "reembolso", "como funciona", "quais servicos", "preparo"
        };
        for (String termo : termosDocumentais) {
            if (norm.contains(termo)) {
                return true;
            }
        }
        return false;
    }

    private int estimarTokensSchemas(List<EnterpriseTool> tools) {
        if (tools == null || tools.isEmpty()) {
            return 0;
        }
        int chars = 0;
        for (EnterpriseTool tool : tools) {
            chars += 90; // overhead JSON da assinatura da função
            if (tool.getName() != null) chars += tool.getName().length();
            if (tool.getDescription() != null) chars += tool.getDescription().length();
            if (tool.getSpecification() != null && tool.getSpecification().parameters() != null) {
                chars += tool.getSpecification().parameters().toString().length();
            }
        }
        return (int) Math.ceil(chars / 4.0);
    }

    private boolean contemNomeProfissional(String textoNormalizado, String campoProfissional) {
        if (campoProfissional == null || campoProfissional.isBlank()) {
            return false;
        }
        String campoNorm = normalizarTextoSimples(campoProfissional);
        if (campoNorm.length() >= 3 && textoNormalizado.contains(campoNorm)) {
            return true;
        }
        for (String token : campoNorm.split("\\s+")) {
            if (token.length() >= 4 && !token.equals("doutor") && !token.equals("doutora") && !token.equals("geral")
                    && textoNormalizado.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private String normalizarTextoSimples(String texto) {
        return java.text.Normalizer.normalize(texto.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    String montarPromptSistema(Empresa empresa, Assistente assistente, String contexto, boolean agendaHabilitada) {
        return montarPromptSistema(empresa, assistente, contexto, agendaHabilitada, null, false, null);
    }

    String montarPromptSistema(Empresa empresa, Assistente assistente, String contexto, boolean agendaHabilitada, List<ProfissionalAgenda> profissionaisJaCarregados) {
        return montarPromptSistema(empresa, assistente, contexto, agendaHabilitada, profissionaisJaCarregados, false, null);
    }

    String montarPromptSistema(
            Empresa empresa,
            Assistente assistente,
            String contexto,
            boolean agendaHabilitada,
            List<ProfissionalAgenda> profissionaisJaCarregados,
            boolean catalogoHabilitado,
            List<CatalogoItem> itensCatalogoJaCarregados) {
        StringBuilder sb = new StringBuilder();
        sb.append(assistente.getPromptSistema() != null && !assistente.getPromptSistema().trim().isEmpty()
                ? assistente.getPromptSistema()
                : "Você é um assistente virtual corporativo inteligente da empresa " + empresa.getNome() + ".");

        sb.append("\n\nTom de voz: ").append(assistente.getTomVoz())
                .append(" (nunca declare seu tom nem repita '").append(assistente.getTomVoz()).append("').");

        sb.append("\nRegras gerais: baseie-se estritamente na documentação/catálogo fornecidos; não invente valores, planos ou regras; se não souber, informe cordialmente e ofereça atendimento humano.");

        if (agendaHabilitada) {
            ZoneId zoneId = agendaToolsFactory != null
                    ? agendaToolsFactory.resolverZoneId(assistente)
                    : ZoneId.of("America/Sao_Paulo");
            ZonedDateTime agora = ZonedDateTime.now(zoneId);
            String diaSemanaPt = agora.getDayOfWeek().getDisplayName(TextStyle.FULL, new Locale("pt", "BR"));
            // Prefixo estável ao longo do dia (sem HH:mm) para maximizar KV-Cache do Ollama e Prompt Caching da OpenAI/Gemini
            String dataAtual = agora.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            String hojeIso = agora.toLocalDate().toString();
            String amanhaIso = agora.toLocalDate().plusDays(1).toString();

            sb.append("\n\n--- MÓDULO DE AGENDAMENTO ATIVO ---");
            sb.append("\nData atual: ").append(diaSemanaPt).append(", ").append(dataAtual)
                    .append(" (hoje: ").append(hojeIso)
                    .append(" | amanhã: ").append(amanhaIso)
                    .append(" | fuso: ").append(zoneId.getId()).append(").");

            // Mapa dos próximos 7 dias para evitar erro de cálculo de dia da semana em LLMs menores (ex: Ollama/llama3.2)
            sb.append("\nCalendário (7 dias): ");
            DateTimeFormatter diaMesFmt = DateTimeFormatter.ofPattern("dd/MM");
            Locale ptBr = new Locale("pt", "BR");
            for (int d = 0; d < 7; d++) {
                java.time.LocalDate dataDia = agora.toLocalDate().plusDays(d);
                if (d > 0) sb.append(", ");
                String abrev = dataDia.getDayOfWeek().getDisplayName(TextStyle.SHORT, ptBr).replace(".", "");
                sb.append(abrev).append(" ").append(dataDia.format(diaMesFmt)).append("=").append(dataDia);
            }
            sb.append(".");

            String resumoProfissionais = "";
            if (agendaToolsFactory != null) {
                resumoProfissionais = (profissionaisJaCarregados != null)
                        ? agendaToolsFactory.descreverProfissionaisParaPrompt(profissionaisJaCarregados)
                        : agendaToolsFactory.descreverProfissionaisParaPrompt(empresa.getId(), assistente.getId());
            }
            if (resumoProfissionais != null && !resumoProfissionais.isBlank()) {
                sb.append("\nProfissionais ativos:").append(resumoProfissionais);
            }
            sb.append("\nRegras de agenda:");
            sb.append("\n- NUNCA exiba IDs internos (UUIDs) ao cliente; use o ID apenas nos parâmetros das ferramentas.");
            sb.append("\n- Use o Calendário acima para converter dias da semana na data ISO exata (YYYY-MM-DD) e respeite o dia da semana retornado pelas ferramentas.");
            sb.append("\n- Se o cliente ainda não informou data/horário/nome/telefone, NÃO chame `agendarConsulta`; informe os profissionais disponíveis e pergunte dia, horário, nome completo e telefone com DDD.");
            sb.append("\n- Nunca invente horários: consulte `consultarHorariosDisponiveis` (profissionalId + dataIso YYYY-MM-DD).");
            sb.append("\n- Use SEMPRE o nome e telefone EXATOS que o cliente informou na conversa (NUNCA invente nem altere números).");
            sb.append("\n- Quando o cliente já tiver informado profissional, data/horário livre, nome completo e telefone com DDD e confirmado o agendamento, chame `agendarConsulta` imediatamente e informe o código de protocolo (AGD-...) retornado.");
            sb.append("\n- Sem protocolo para cancelar/reagendar, peça telefone com DDD e use `buscarAgendamentosCliente`.");
            sb.append("\n-----------------------------------");
        }

        if (catalogoHabilitado) {
            sb.append("\n\n--- MÓDULO DE CATÁLOGO INTELIGENTE ATIVO ---");
            if (catalogoToolsFactory != null && itensCatalogoJaCarregados != null && !itensCatalogoJaCarregados.isEmpty()) {
                String resumoCatalogo = catalogoToolsFactory.descreverResumoCatalogoParaPrompt(itensCatalogoJaCarregados);
                if (!resumoCatalogo.isBlank()) {
                    sb.append("\n").append(resumoCatalogo);
                }
            }
            sb.append("\nRegras do catálogo:");
            sb.append("\n- Para perguntas sobre produtos/serviços do catálogo (preço, promoção, disponibilidade, estoque, duração, regras ou fotos), priorize SEMPRE os dados retornados pelas ferramentas estruturadas (`buscarCatalogo`, `detalharItemCatalogo`, `compararItensCatalogo`, `listarCategoriasCatalogo`), mesmo que documentos/manuais anexos não mencionem o item.");
            sb.append("\n- Ao chamar `buscarCatalogo`, NÃO preencha `categoria`, `tipo`, `precoMin` ou `precoMax` se o cliente não pediu esse filtro explicitamente.");
            sb.append("\n- NUNCA invente preços, descontos, estoques ou características que não foram retornados pelas ferramentas.");
            sb.append("\n- Respeite disponibilidade e estoque: nunca afirme que um produto esgotado/indisponível está pronto para venda; quando indisponível, informe claramente e sugira alternativas semelhantes.");
            sb.append("\n- Ao comparar ou recomendar itens, destaque preço vigente (e promocional se houver), duração (serviços), variações/estoque (produtos) e regras/observações relevantes.");
            sb.append("\n- Quando o retorno das ferramentas trouxer `temFotos: true` e `imagemMarkdown`, inclua o Markdown exato da imagem `![Nome do item](url)` na resposta.");
            if (agendaHabilitada) {
                sb.append("\n- Integração com Agenda: quando o cliente escolher um serviço do catálogo e quiser agendar, utilize o módulo de agendamento normalmente registrando o nome do serviço (e duração) nas observações.");
            }
            sb.append("\n--------------------------------------------");
        }

        if (contexto != null && !contexto.trim().isEmpty()) {
            sb.append("\n\n--- DOCUMENTAÇÃO / CATÁLOGO DA EMPRESA ---\n");
            sb.append(contexto);
            sb.append("\n------------------------------------------");
        } else if (!agendaHabilitada && !catalogoHabilitado) {
            sb.append("\n\nNenhum documento ou item de catálogo específico foi encontrado para esta consulta. Responda cordialmente orientando o cliente ou oferecendo suporte humano.");
        }

        return sb.toString();
    }

    private Conversa obterOuCriarConversa(ChatRequestDTO request, UUID empresaId, UUID assistenteId, String canal) {
        String nomeLimpo = (request.getClienteNome() != null && !request.getClienteNome().trim().isEmpty())
                ? request.getClienteNome().trim()
                : null;
        String emailLimpo = (request.getClienteEmail() != null && !request.getClienteEmail().trim().isEmpty())
                ? request.getClienteEmail().trim()
                : null;

        if (request.getConversaId() != null) {
            Optional<Conversa> conversaOpt = conversaRepository.findByIdAndEmpresaId(request.getConversaId(), empresaId);
            if (conversaOpt.isPresent()) {
                Conversa existente = conversaOpt.get();
                boolean alterado = false;
                if (nomeLimpo != null && (existente.getClienteNome() == null
                        || existente.getClienteNome().isBlank()
                        || "Visitante".equalsIgnoreCase(existente.getClienteNome().trim()))) {
                    existente.setClienteNome(nomeLimpo);
                    alterado = true;
                }
                if (emailLimpo != null && (existente.getClienteEmail() == null || existente.getClienteEmail().isBlank())) {
                    existente.setClienteEmail(emailLimpo);
                    alterado = true;
                }
                return alterado ? conversaRepository.save(existente) : existente;
            }
        }

        Conversa nova = new Conversa();
        nova.setEmpresaId(empresaId);
        nova.setAssistenteId(assistenteId);
        nova.setClienteIdentificador(
                request.getClienteIdentificador() != null && !request.getClienteIdentificador().trim().isEmpty()
                        ? request.getClienteIdentificador().trim()
                        : (emailLimpo != null ? emailLimpo : (nomeLimpo != null ? nomeLimpo : UUID.randomUUID().toString()))
        );
        nova.setClienteNome(nomeLimpo != null ? nomeLimpo : "Visitante");
        nova.setClienteEmail(emailLimpo);
        nova.setCanal(canal);
        nova.setStatus(StatusConversa.BOT);

        return conversaRepository.save(nova);
    }

    private Assistente buscarAssistentePadrao(UUID empresaId) {
        List<Assistente> assistentes = assistenteRepository.findByEmpresaId(empresaId);
        if (!assistentes.isEmpty()) {
            return assistentes.get(0);
        }

        Assistente padrao = new Assistente();
        padrao.setEmpresaId(empresaId);
        padrao.setNome("Assistente Virtual");
        padrao.setDescricao("Assistente de atendimento padrão");
        padrao.setPromptSistema("Você é um assistente virtual atencioso e pronto para ajudar.");
        padrao.setCorPrimaria("#2563EB");
        padrao.setCorSecundaria("#1E40AF");
        padrao.setMensagemBoasVindas("Olá! Como posso ajudar você hoje?");
        padrao.setTomVoz("AMIGAVEL");
        padrao.setAtivo(true);

        return assistenteRepository.save(padrao);
    }

    public List<Conversa> listarConversasEmpresa() {
        UUID empresaId = obterEmpresaIdContexto();
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirPermissao(PermissaoFuncionario.ATENDIMENTO_HUMANO);
        }
        return conversaRepository.findByEmpresaIdOrderByUpdatedAtDesc(empresaId)
                .stream()
                .filter(c -> permissaoAcessoService == null || permissaoAcessoService.podeAcessarAssistente(c.getAssistenteId()))
                .toList();
    }

    public List<Mensagem> listarMensagensConversa(UUID conversaId) {
        UUID empresaId = obterEmpresaIdContexto();
        Conversa conversa = conversaRepository.findByIdAndEmpresaId(conversaId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversa não encontrada ou não pertence à sua empresa."));
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirPermissaoNoAssistente(PermissaoFuncionario.ATENDIMENTO_HUMANO, conversa.getAssistenteId());
        }
        return mensagemRepository.findByConversaIdOrderByCreatedAtAsc(conversaId);
    }

    private UUID obterEmpresaIdContexto() {
        UUID empresaId = TenantContext.getTenantId();
        if (empresaId == null) {
            throw new BusinessException("Contexto de empresa não identificado.");
        }
        return empresaId;
    }

    boolean checarSolicitacaoHumano(String mensagem) {
        if (mensagem == null || mensagem.isBlank()) {
            return false;
        }
        String msgNormalizada = java.text.Normalizer.normalize(mensagem.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");

        boolean pedidoExplicitoHumano = msgNormalizada.contains("atendente")
                || msgNormalizada.contains("humano")
                || msgNormalizada.contains("falar no whats")
                || msgNormalizada.contains("ir para o whats")
                || msgNormalizada.contains("ir pro whats")
                || msgNormalizada.contains("falar com alguem")
                || msgNormalizada.contains("falar com uma pessoa")
                || msgNormalizada.contains("falar com pessoa")
                || msgNormalizada.contains("falar com especialista")
                || msgNormalizada.contains("falar com um especialista")
                || msgNormalizada.contains("suporte humano")
                || msgNormalizada.contains("atendimento humano");

        if (pedidoExplicitoHumano) {
            return true;
        }

        if (msgNormalizada.contains("whatsapp")) {
            // Não acionar transbordo humano quando o cliente está apenas informando seu próprio número de contato (ex: durante agendamento)
            String apenasDigitos = msgNormalizada.replaceAll("\\D", "");
            boolean informandoProprioContato = apenasDigitos.length() >= 8
                    || msgNormalizada.contains("meu whatsapp")
                    || msgNormalizada.contains("numero do whatsapp")
                    || msgNormalizada.contains("whatsapp e");
            return !informandoProprioContato;
        }

        return false;
    }

    private void validarVigenciaPlanoEmpresa(Empresa empresa) {
        if (empresa == null) {
            return;
        }
        if (saasOwnerAuthorizationService != null && saasOwnerAuthorizationService.isSaasOwnerEmpresa(empresa)) {
            return;
        }
        if (empresa.isPlanoVencido()) {
            throw new BusinessException("O plano da empresa está vencido. Renove a assinatura na página de Planos para reativar o atendimento com IA.");
        }
    }

    public StructuredOutputService getStructuredOutputService() {
        return structuredOutputService;
    }

    public RateLimitService getRateLimitService() {
        return rateLimitService;
    }
}
