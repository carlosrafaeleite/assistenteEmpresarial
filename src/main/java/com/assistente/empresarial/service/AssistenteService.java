package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.AssistenteRequestDTO;
import com.assistente.empresarial.dto.AssistenteResponseDTO;
import com.assistente.empresarial.enuns.ModoIdentificacaoChat;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.CatalogoItemImagem;
import com.assistente.empresarial.model.Documento;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.repository.AgendamentoRepository;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.CatalogoItemImagemRepository;
import com.assistente.empresarial.repository.CatalogoItemRepository;
import com.assistente.empresarial.repository.DocumentoRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.ProfissionalAgendaRepository;
import com.assistente.empresarial.security.TenantContext;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.filter.MetadataFilterBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AssistenteService {

    private static final Logger log = LoggerFactory.getLogger(AssistenteService.class);

    private final AssistenteRepository assistenteRepository;
    private final ModelMapper modelMapper;
    private final EmpresaRepository empresaRepository;

    private final DocumentoRepository documentoRepository;
    private final FileStorageService fileStorageService;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final PasswordEncoder passwordEncoder;
    private final ProfissionalAgendaRepository profissionalAgendaRepository;
    private final AgendamentoRepository agendamentoRepository;
    private final GoogleCalendarService googleCalendarService;
    private final WhatsAppTransbordoService whatsAppTransbordoService;
    private final TelegramNotificationService telegramNotificationService;
    private final ChatwootIntegrationService chatwootIntegrationService;
    private final CatalogoItemRepository catalogoItemRepository;
    private final CatalogoItemImagemRepository catalogoItemImagemRepository;

    @Autowired
    public AssistenteService(AssistenteRepository assistenteRepository,
                             EmpresaRepository empresaRepository,
                             ModelMapper modelMapper, DocumentoRepository documentoRepository,
                             FileStorageService fileStorageService,
                             EmbeddingStore<TextSegment> embeddingStore,
                             PasswordEncoder passwordEncoder,
                             ProfissionalAgendaRepository profissionalAgendaRepository,
                             AgendamentoRepository agendamentoRepository,
                             GoogleCalendarService googleCalendarService,
                             @Autowired(required = false) WhatsAppTransbordoService whatsAppTransbordoService,
                             @Autowired(required = false) TelegramNotificationService telegramNotificationService,
                             @Autowired(required = false) ChatwootIntegrationService chatwootIntegrationService,
                             @Autowired(required = false) CatalogoItemRepository catalogoItemRepository,
                             @Autowired(required = false) CatalogoItemImagemRepository catalogoItemImagemRepository) {
        this.assistenteRepository = assistenteRepository;
        this.empresaRepository = empresaRepository;
        this.modelMapper = modelMapper;
        this.documentoRepository = documentoRepository;
        this.fileStorageService = fileStorageService;
        this.embeddingStore = embeddingStore;
        this.passwordEncoder = passwordEncoder;
        this.profissionalAgendaRepository = profissionalAgendaRepository;
        this.agendamentoRepository = agendamentoRepository;
        this.googleCalendarService = googleCalendarService;
        this.whatsAppTransbordoService = whatsAppTransbordoService != null ? whatsAppTransbordoService : new WhatsAppTransbordoService();
        this.telegramNotificationService = telegramNotificationService != null ? telegramNotificationService : new TelegramNotificationService();
        this.chatwootIntegrationService = chatwootIntegrationService != null ? chatwootIntegrationService : new ChatwootIntegrationService();
        this.catalogoItemRepository = catalogoItemRepository;
        this.catalogoItemImagemRepository = catalogoItemImagemRepository;
    }

    public AssistenteService(AssistenteRepository assistenteRepository,
                             EmpresaRepository empresaRepository,
                             ModelMapper modelMapper, DocumentoRepository documentoRepository,
                             FileStorageService fileStorageService,
                             EmbeddingStore<TextSegment> embeddingStore,
                             PasswordEncoder passwordEncoder,
                             ProfissionalAgendaRepository profissionalAgendaRepository,
                             AgendamentoRepository agendamentoRepository,
                             GoogleCalendarService googleCalendarService,
                             WhatsAppTransbordoService whatsAppTransbordoService,
                             TelegramNotificationService telegramNotificationService,
                             ChatwootIntegrationService chatwootIntegrationService) {
        this(assistenteRepository, empresaRepository, modelMapper, documentoRepository,
                fileStorageService, embeddingStore, passwordEncoder,
                profissionalAgendaRepository, agendamentoRepository, googleCalendarService,
                whatsAppTransbordoService, telegramNotificationService, chatwootIntegrationService,
                null, null);
    }

    public AssistenteService(AssistenteRepository assistenteRepository,
                             EmpresaRepository empresaRepository,
                             ModelMapper modelMapper, DocumentoRepository documentoRepository,
                             FileStorageService fileStorageService,
                             EmbeddingStore<TextSegment> embeddingStore,
                             PasswordEncoder passwordEncoder,
                             ProfissionalAgendaRepository profissionalAgendaRepository,
                             AgendamentoRepository agendamentoRepository,
                             GoogleCalendarService googleCalendarService) {
        this(assistenteRepository, empresaRepository, modelMapper, documentoRepository,
                fileStorageService, embeddingStore, passwordEncoder,
                profissionalAgendaRepository, agendamentoRepository, googleCalendarService,
                null, null, null);
    }

    public AssistenteResponseDTO criar(AssistenteRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();

        // 1. Buscar a empresa para obter o limite flexível configurado
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        int limiteFlexivel = empresa.getLimiteAssistentes();
        long totalAssistentes = assistenteRepository.countByEmpresaId(empresaId);

        // 2. Validar se ultrapassou o limite contratado
        if (totalAssistentes >= limiteFlexivel) {
            throw new BusinessException(
                    String.format("Atingiu o limite do seu plano (%d assistentes). Faça upgrade ou adquira pacotes adicionais para continuar.", limiteFlexivel)
            );
        }

        // 3. Criar o assistente
        Assistente assistente = modelMapper.map(request, Assistente.class);
        assistente.setEmpresaId(empresaId);

        // FORÇA O MAPEAMENTO DO SLUG PARA EVITAR O ERRO DE NULL
        if (request.getSlug() != null && !request.getSlug().isEmpty()) {
            assistente.setSlug(request.getSlug());
        }

        // Configuração de senha opcional
        if (request.getSenha() != null && !request.getSenha().trim().isEmpty()) {
            assistente.setSenha(passwordEncoder.encode(request.getSenha().trim()));
        } else {
            assistente.setSenha(null);
        }

        assistente.setModoIdentificacao(
                request.getModoIdentificacao() != null
                        ? request.getModoIdentificacao()
                        : ModoIdentificacaoChat.NOME_CONTATO_OPCIONAL
        );
        if (request.getCatalogoAtivo() != null) {
            assistente.setCatalogoAtivo(request.getCatalogoAtivo());
        }

        Assistente salvo = assistenteRepository.save(assistente);
        return toDTO(salvo);
    }

    public List<AssistenteResponseDTO> listarTodos() {
        UUID empresaId = obterEmpresaIdContexto();
        return assistenteRepository.findByEmpresaId(empresaId)
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    public AssistenteResponseDTO buscarPorId(UUID id) {
        Assistente assistente = buscarEntidadeSegura(id);
        return toDTO(assistente);
    }

    public AssistenteResponseDTO atualizar(UUID id, AssistenteRequestDTO request) {
        Assistente assistente = buscarEntidadeSegura(id);

        assistente.setNome(request.getNome());
        assistente.setDescricao(request.getDescricao());
        assistente.setPromptSistema(request.getPromptSistema());

        // Garante que o slug é atualizado
        if (request.getSlug() != null && !request.getSlug().isEmpty()) {
            assistente.setSlug(request.getSlug());
        }

        // Se enviou senha no request de atualização:
        // Se vier string vazia "", remove a senha; se vier texto, criptografa e atualiza
        if (request.getSenha() != null) {
            if (request.getSenha().trim().isEmpty()) {
                assistente.setSenha(null);
            } else {
                assistente.setSenha(passwordEncoder.encode(request.getSenha().trim()));
            }
        }

        if (request.getCorPrimaria() != null) assistente.setCorPrimaria(request.getCorPrimaria());
        if (request.getCorSecundaria() != null) assistente.setCorSecundaria(request.getCorSecundaria());
        if (request.getAvatarUrl() != null) assistente.setAvatarUrl(request.getAvatarUrl());
        if (request.getMensagemBoasVindas() != null) assistente.setMensagemBoasVindas(request.getMensagemBoasVindas());
        if (request.getTomVoz() != null) assistente.setTomVoz(request.getTomVoz());
        if (request.getModoIdentificacao() != null) assistente.setModoIdentificacao(request.getModoIdentificacao());
        if (request.getAgendaAtiva() != null) assistente.setAgendaAtiva(request.getAgendaAtiva());
        if (request.getCatalogoAtivo() != null) assistente.setCatalogoAtivo(request.getCatalogoAtivo());
        if (request.getFusoHorario() != null && !request.getFusoHorario().isBlank()) {
            assistente.setFusoHorario(request.getFusoHorario());
        }

        assistente.setAtivo(request.isAtivo());
        assistente.setUpdatedAt(LocalDateTime.now());

        Assistente atualizado = assistenteRepository.save(assistente);
        return toDTO(atualizado);
    }

    public void alterarSenha(UUID id, String novaSenha) {
        Assistente assistente = buscarEntidadeSegura(id);
        if (novaSenha != null && !novaSenha.trim().isEmpty()) {
            assistente.setSenha(passwordEncoder.encode(novaSenha.trim()));
        } else {
            assistente.setSenha(null);
        }
        assistente.setUpdatedAt(LocalDateTime.now());
        assistenteRepository.save(assistente);
    }

    public AssistenteResponseDTO alterarModoIdentificacao(UUID id, ModoIdentificacaoChat modo) {
        Assistente assistente = buscarEntidadeSegura(id);
        assistente.setModoIdentificacao(modo != null ? modo : ModoIdentificacaoChat.NOME_CONTATO_OPCIONAL);
        assistente.setUpdatedAt(LocalDateTime.now());
        return toDTO(assistenteRepository.save(assistente));
    }

    public AssistenteResponseDTO atualizarConfigAgenda(UUID id, Boolean agendaAtiva, String fusoHorario) {
        Assistente assistente = buscarEntidadeSegura(id);
        if (agendaAtiva != null) {
            assistente.setAgendaAtiva(agendaAtiva);
        }
        if (fusoHorario != null && !fusoHorario.isBlank()) {
            // Valida o ZoneId informado
            assistente.setFusoHorario(googleCalendarService.resolverZoneId(fusoHorario).getId());
        }
        assistente.setUpdatedAt(LocalDateTime.now());
        return toDTO(assistenteRepository.save(assistente));
    }

    public AssistenteResponseDTO atualizarConfigCatalogo(UUID id, Boolean catalogoAtivo) {
        Assistente assistente = buscarEntidadeSegura(id);
        if (catalogoAtivo != null) {
            assistente.setCatalogoAtivo(catalogoAtivo);
        }
        assistente.setUpdatedAt(LocalDateTime.now());
        return toDTO(assistenteRepository.save(assistente));
    }

    public AssistenteResponseDTO desconectarGoogleAgenda(UUID id) {
        Assistente assistente = buscarEntidadeSegura(id);
        Assistente atualizado = googleCalendarService.desconectarGoogle(assistente);
        return toDTO(atualizado);
    }

    public Assistente buscarEntidadePorIdSeguro(UUID id) {
        return buscarEntidadeSegura(id);
    }

    // =========================================================================
    // Canais & Transbordo Individuais por Assistente (Prevalecem sobre a Empresa)
    // =========================================================================

    @Transactional
    public AssistenteResponseDTO atualizarConfiguracaoWhatsapp(UUID id,
                                                               String whatsappTransbordo,
                                                               Boolean ativo,
                                                               boolean limparNumero) {
        Assistente assistente = buscarEntidadeSegura(id);

        if (limparNumero) {
            assistente.setWhatsappTransbordo(null);
            assistente.setWhatsappAtivo(false);
            assistente.setUpdatedAt(LocalDateTime.now());
            return toDTO(assistenteRepository.save(assistente));
        }

        if (whatsappTransbordo != null) {
            String limpo = whatsappTransbordo.trim();
            assistente.setWhatsappTransbordo(limpo.isEmpty()
                    ? null
                    : whatsAppTransbordoService.normalizarEValidarNumero(limpo));
        }

        if (ativo != null) {
            if (Boolean.TRUE.equals(ativo) && !assistente.hasWhatsappConfigurado()) {
                throw new BusinessException("Cadastre um número de WhatsApp antes de ativar o transbordo individual deste assistente.");
            }
            assistente.setWhatsappAtivo(ativo);
        } else if (!assistente.hasWhatsappConfigurado()) {
            assistente.setWhatsappAtivo(false);
        }

        assistente.setUpdatedAt(LocalDateTime.now());
        return toDTO(assistenteRepository.save(assistente));
    }

    @Transactional
    public AssistenteResponseDTO atualizarConfiguracaoTelegram(UUID id,
                                                               String botToken,
                                                               String chatId,
                                                               Boolean ativo,
                                                               boolean limparCredenciais) {
        Assistente assistente = buscarEntidadeSegura(id);

        if (limparCredenciais) {
            assistente.setTelegramBotToken(null);
            assistente.setTelegramChatId(null);
            assistente.setTelegramAtivo(false);
            assistente.setUpdatedAt(LocalDateTime.now());
            return toDTO(assistenteRepository.save(assistente));
        }

        if (botToken != null) {
            String limpo = botToken.trim();
            if (!limpo.isEmpty()) {
                assistente.setTelegramBotToken(telegramNotificationService.validarBotToken(limpo));
            }
        }

        if (chatId != null) {
            String limpo = chatId.trim();
            assistente.setTelegramChatId(limpo.isEmpty() ? null : telegramNotificationService.validarChatId(limpo));
        }

        if (ativo != null) {
            if (Boolean.TRUE.equals(ativo) && !assistente.hasTelegramConfigurado()) {
                throw new BusinessException("Configure o Bot Token e o Chat ID antes de ativar os alertas no Telegram deste assistente.");
            }
            assistente.setTelegramAtivo(ativo);
        } else if (!assistente.hasTelegramConfigurado()) {
            assistente.setTelegramAtivo(false);
        }

        assistente.setUpdatedAt(LocalDateTime.now());
        return toDTO(assistenteRepository.save(assistente));
    }

    public TelegramNotificationService.TelegramDeliveryResult testarTelegram(UUID id, String botTokenOpcional, String chatIdOpcional) {
        Assistente assistente = buscarEntidadeSegura(id);
        String tokenAlvo = (botTokenOpcional != null && !botTokenOpcional.isBlank())
                ? botTokenOpcional.trim()
                : assistente.getTelegramBotToken();
        String chatAlvo = (chatIdOpcional != null && !chatIdOpcional.isBlank())
                ? chatIdOpcional.trim()
                : assistente.getTelegramChatId();
        return telegramNotificationService.enviarTeste(tokenAlvo, chatAlvo, assistente.getNome());
    }

    public List<TelegramNotificationService.TelegramChatCandidate> detectarChatsTelegram(UUID id, String botTokenOpcional) {
        Assistente assistente = buscarEntidadeSegura(id);
        String tokenAlvo = (botTokenOpcional != null && !botTokenOpcional.isBlank())
                ? botTokenOpcional.trim()
                : assistente.getTelegramBotToken();
        return telegramNotificationService.descobrirChatsRecentes(tokenAlvo);
    }

    @Transactional
    public AssistenteResponseDTO atualizarConfiguracaoChatwoot(UUID id,
                                                               String chatwootUrl,
                                                               String chatwootAccountId,
                                                               String chatwootInboxId,
                                                               String chatwootApiToken,
                                                               String chatwootTeamId,
                                                               Boolean ativo,
                                                               boolean limparCredenciais,
                                                               boolean regenerarWebhookSecret) {
        Assistente assistente = buscarEntidadeSegura(id);

        if (limparCredenciais) {
            assistente.setChatwootUrl(null);
            assistente.setChatwootAccountId(null);
            assistente.setChatwootInboxId(null);
            assistente.setChatwootApiToken(null);
            assistente.setChatwootTeamId(null);
            assistente.setChatwootWebhookSecret(null);
            assistente.setChatwootAtivo(false);
            assistente.setUpdatedAt(LocalDateTime.now());
            return toDTO(assistenteRepository.save(assistente));
        }

        if (chatwootUrl != null) {
            String limpo = chatwootUrl.trim();
            assistente.setChatwootUrl(limpo.isEmpty() ? null : chatwootIntegrationService.validarENormalizarUrl(limpo));
        }
        if (chatwootAccountId != null) {
            String limpo = chatwootAccountId.trim();
            assistente.setChatwootAccountId(limpo.isEmpty()
                    ? null
                    : chatwootIntegrationService.validarIdNumerico(limpo, "Account ID", true));
        }
        if (chatwootInboxId != null) {
            String limpo = chatwootInboxId.trim();
            assistente.setChatwootInboxId(limpo.isEmpty()
                    ? null
                    : chatwootIntegrationService.validarIdNumerico(limpo, "Inbox ID", false));
        }
        if (chatwootApiToken != null) {
            String limpo = chatwootApiToken.trim();
            if (!limpo.isEmpty()) {
                assistente.setChatwootApiToken(chatwootIntegrationService.validarApiToken(limpo));
            }
        }
        if (chatwootTeamId != null) {
            String limpo = chatwootTeamId.trim();
            assistente.setChatwootTeamId(limpo.isEmpty()
                    ? null
                    : chatwootIntegrationService.validarIdNumerico(limpo, "Team ID", false));
        }

        if (regenerarWebhookSecret
                || (assistente.hasChatwootConfigurado()
                    && (assistente.getChatwootWebhookSecret() == null || assistente.getChatwootWebhookSecret().isBlank()))) {
            assistente.setChatwootWebhookSecret(chatwootIntegrationService.gerarWebhookSecret());
        }

        if (ativo != null) {
            if (Boolean.TRUE.equals(ativo) && !assistente.hasChatwootConfigurado()) {
                throw new BusinessException("Configure a URL, Account ID e API Access Token do Chatwoot antes de ativar neste assistente.");
            }
            assistente.setChatwootAtivo(ativo);
        } else if (!assistente.hasChatwootConfigurado()) {
            assistente.setChatwootAtivo(false);
        }

        assistente.setUpdatedAt(LocalDateTime.now());
        return toDTO(assistenteRepository.save(assistente));
    }

    public ChatwootIntegrationService.ChatwootConnectionTestResult testarChatwoot(
            UUID id, String urlOpcional, String accountIdOpcional, String apiTokenOpcional) {
        Assistente assistente = buscarEntidadeSegura(id);
        String urlAlvo = (urlOpcional != null && !urlOpcional.isBlank()) ? urlOpcional.trim() : assistente.getChatwootUrl();
        String accountAlvo = (accountIdOpcional != null && !accountIdOpcional.isBlank()) ? accountIdOpcional.trim() : assistente.getChatwootAccountId();
        String tokenAlvo = (apiTokenOpcional != null && !apiTokenOpcional.isBlank()) ? apiTokenOpcional.trim() : assistente.getChatwootApiToken();
        return chatwootIntegrationService.testarConexao(urlAlvo, accountAlvo, tokenAlvo);
    }

    private AssistenteResponseDTO toDTO(Assistente assistente) {
        AssistenteResponseDTO dto = modelMapper.map(assistente, AssistenteResponseDTO.class);
        dto.setProtegidoPorSenha(assistente.temSenha());
        dto.setModoIdentificacao(assistente.getModoIdentificacao());
        dto.setAgendaAtiva(assistente.isAgendaAtiva());
        dto.setCatalogoAtivo(assistente.isCatalogoAtivo());
        dto.setFusoHorario(assistente.getFusoHorario());
        dto.setGoogleConectado(assistente.isGoogleConectado());
        dto.setGoogleEmailConectado(assistente.getGoogleEmailConectado());
        dto.setGoogleTokenExpiraEm(assistente.getGoogleTokenExpiraEm());

        dto.setWhatsappTransbordo(assistente.getWhatsappTransbordo());
        dto.setWhatsappAtivo(assistente.isWhatsappAtivo());
        dto.setTelegramChatId(assistente.getTelegramChatId());
        dto.setTelegramAtivo(assistente.isTelegramAtivo());
        dto.setTelegramBotConfigurado(assistente.getTelegramBotToken() != null && !assistente.getTelegramBotToken().isBlank());
        dto.setChatwootUrl(assistente.getChatwootUrl());
        dto.setChatwootAccountId(assistente.getChatwootAccountId());
        dto.setChatwootInboxId(assistente.getChatwootInboxId());
        dto.setChatwootTeamId(assistente.getChatwootTeamId());
        dto.setChatwootAtivo(assistente.isChatwootAtivo());
        dto.setChatwootTokenConfigurado(assistente.getChatwootApiToken() != null && !assistente.getChatwootApiToken().isBlank());

        if (assistente.hasChatwootConfigurado() && assistente.getEmpresaId() != null) {
            empresaRepository.findById(assistente.getEmpresaId())
                    .ifPresent(emp -> dto.setChatwootWebhookUrl(chatwootIntegrationService.montarWebhookUrl(emp, assistente)));
        }
        return dto;
    }

    @org.springframework.transaction.annotation.Transactional
    public void excluir(UUID id) {
        Assistente assistente = buscarEntidadeSegura(id);
        UUID empresaId = obterEmpresaIdContexto();

        // 1. Buscar e apagar todos os documentos vinculados a este assistente específico
        List<Documento> documentosDoAssistente = documentoRepository.findByEmpresaIdAndAssistenteId(empresaId, id);
        for (Documento doc : documentosDoAssistente) {
            try {
                fileStorageService.excluir(doc.getCaminhoArquivo());
            } catch (Exception e) {
                log.warn("Erro ao apagar ficheiro do disco: {}", e.getMessage());
            }
            try {
                embeddingStore.removeAll(MetadataFilterBuilder.metadataKey("documento_id").isEqualTo(doc.getId().toString()));
            } catch (Exception e) {
                log.warn("Erro ao apagar vetores: {}", e.getMessage());
            }
            documentoRepository.delete(doc);
        }

        // 2. Limpar agendamentos e profissionais vinculados (a tabela agendamento_auditoria permanece preservada)
        agendamentoRepository.deleteByEmpresaIdAndAssistenteId(empresaId, id);
        profissionalAgendaRepository.deleteByEmpresaIdAndAssistenteId(empresaId, id);

        // 2.5. Limpar imagens e itens do catálogo vinculados ao assistente
        if (catalogoItemImagemRepository != null) {
            List<CatalogoItemImagem> imagensCatalogo = catalogoItemImagemRepository.findByEmpresaIdAndItemAssistenteId(empresaId, id);
            for (CatalogoItemImagem img : imagensCatalogo) {
                if (img.getCaminhoArquivo() != null && !img.getCaminhoArquivo().isBlank()) {
                    try {
                        fileStorageService.excluir(img.getCaminhoArquivo());
                    } catch (Exception e) {
                        log.warn("Erro ao apagar imagem do catálogo do disco: {}", e.getMessage());
                    }
                }
            }
        }
        if (catalogoItemRepository != null) {
            catalogoItemRepository.deleteByEmpresaIdAndAssistenteId(empresaId, id);
        }

        // 3. Apagar o assistente
        assistenteRepository.delete(assistente);
    }

    private Assistente buscarEntidadeSegura(UUID id) {
        UUID empresaId = obterEmpresaIdContexto();
        return assistenteRepository.findByIdAndEmpresaId(id, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Assistente não encontrado ou não pertence à empresa."));
    }

    private UUID obterEmpresaIdContexto() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto de empresa não identificado para esta operação.");
        }
        return tenantId;
    }
}