package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.EmpresaRegistroRequestDTO;
import com.assistente.empresarial.dto.EmpresaResponseDTO;
import com.assistente.empresarial.dto.EmpresaUpdateRequestDTO;
import com.assistente.empresarial.enuns.PermissaoFuncionario;
import com.assistente.empresarial.enuns.PlanoEmpresa;
import com.assistente.empresarial.enuns.TipoTransacaoCredito;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ConflictException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.CreditoTransacao;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Usuario;
import com.assistente.empresarial.repository.CreditoTransacaoRepository;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.UsuarioRepository;
import com.assistente.empresarial.security.PermissaoAcessoService;
import com.assistente.empresarial.security.SaasOwnerAuthorizationService;
import com.assistente.empresarial.security.TenantContext;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;

@Service
public class EmpresaService {

    private final EmpresaRepository empresaRepository;
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final ModelMapper modelMapper;
    private final SaasOwnerAuthorizationService saasOwnerAuthorizationService;

    @Autowired(required = false)
    private PermissaoAcessoService permissaoAcessoService;
    private final CreditoTransacaoRepository creditoTransacaoRepository;
    private final WidgetOriginValidatorService widgetOriginValidatorService;
    private final AuthService authService;
    private final TelegramNotificationService telegramNotificationService;
    private final WhatsAppTransbordoService whatsAppTransbordoService;
    private final ChatwootIntegrationService chatwootIntegrationService;

    @Value("${app.billing.allow-self-service-without-payment:false}")
    private boolean allowSelfServiceBillingWithoutPayment = false;

    @Autowired
    public EmpresaService(EmpresaRepository empresaRepository, UsuarioRepository usuarioRepository,
                          PasswordEncoder passwordEncoder, ModelMapper modelMapper,
                          @Autowired(required = false) SaasOwnerAuthorizationService saasOwnerAuthorizationService,
                          @Autowired(required = false) CreditoTransacaoRepository creditoTransacaoRepository,
                          @Autowired(required = false) WidgetOriginValidatorService widgetOriginValidatorService,
                          @Autowired(required = false) AuthService authService,
                          @Autowired(required = false) TelegramNotificationService telegramNotificationService,
                          @Autowired(required = false) WhatsAppTransbordoService whatsAppTransbordoService,
                          @Autowired(required = false) ChatwootIntegrationService chatwootIntegrationService) {
        this.empresaRepository = empresaRepository;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.modelMapper = modelMapper;
        this.saasOwnerAuthorizationService = saasOwnerAuthorizationService;
        this.creditoTransacaoRepository = creditoTransacaoRepository;
        this.widgetOriginValidatorService = widgetOriginValidatorService != null
                ? widgetOriginValidatorService
                : new WidgetOriginValidatorService(empresaRepository);
        this.authService = authService;
        this.telegramNotificationService = telegramNotificationService != null
                ? telegramNotificationService
                : new TelegramNotificationService();
        this.whatsAppTransbordoService = whatsAppTransbordoService != null
                ? whatsAppTransbordoService
                : new WhatsAppTransbordoService();
        this.chatwootIntegrationService = chatwootIntegrationService != null
                ? chatwootIntegrationService
                : new ChatwootIntegrationService();
    }

    public EmpresaService(EmpresaRepository empresaRepository, UsuarioRepository usuarioRepository,
                          PasswordEncoder passwordEncoder, ModelMapper modelMapper,
                          SaasOwnerAuthorizationService saasOwnerAuthorizationService,
                          CreditoTransacaoRepository creditoTransacaoRepository,
                          WidgetOriginValidatorService widgetOriginValidatorService,
                          AuthService authService,
                          TelegramNotificationService telegramNotificationService,
                          WhatsAppTransbordoService whatsAppTransbordoService) {
        this(empresaRepository, usuarioRepository, passwordEncoder, modelMapper,
                saasOwnerAuthorizationService, creditoTransacaoRepository, widgetOriginValidatorService,
                authService, telegramNotificationService, whatsAppTransbordoService, null);
    }

    public EmpresaService(EmpresaRepository empresaRepository, UsuarioRepository usuarioRepository,
                          PasswordEncoder passwordEncoder, ModelMapper modelMapper,
                          SaasOwnerAuthorizationService saasOwnerAuthorizationService,
                          CreditoTransacaoRepository creditoTransacaoRepository,
                          WidgetOriginValidatorService widgetOriginValidatorService,
                          AuthService authService,
                          TelegramNotificationService telegramNotificationService) {
        this(empresaRepository, usuarioRepository, passwordEncoder, modelMapper,
                saasOwnerAuthorizationService, creditoTransacaoRepository, widgetOriginValidatorService,
                authService, telegramNotificationService, null, null);
    }

    public EmpresaService(EmpresaRepository empresaRepository, UsuarioRepository usuarioRepository,
                          PasswordEncoder passwordEncoder, ModelMapper modelMapper,
                          SaasOwnerAuthorizationService saasOwnerAuthorizationService,
                          CreditoTransacaoRepository creditoTransacaoRepository) {
        this(empresaRepository, usuarioRepository, passwordEncoder, modelMapper,
                saasOwnerAuthorizationService, creditoTransacaoRepository, null, null, null, null, null);
    }

    public EmpresaService(EmpresaRepository empresaRepository, UsuarioRepository usuarioRepository,
                          PasswordEncoder passwordEncoder, ModelMapper modelMapper) {
        this(empresaRepository, usuarioRepository, passwordEncoder, modelMapper, null, null, null, null, null, null, null);
    }

    @Transactional
    public EmpresaResponseDTO registarNovaEmpresa(EmpresaRegistroRequestDTO dto) {
        String emailAdmin = dto.getEmailAdmin() != null ? dto.getEmailAdmin().trim() : null;
        if (emailAdmin == null || emailAdmin.isEmpty()) {
            throw new BusinessException("O e-mail do administrador é obrigatório.");
        }
        if (usuarioRepository.findByEmailIgnoreCase(emailAdmin).isPresent()
                || usuarioRepository.findByEmail(emailAdmin).isPresent()
                || empresaRepository.findByEmail(emailAdmin).isPresent()) {
            throw new ConflictException("E-mail do administrador já registado na plataforma.");
        }
        if (empresaRepository.findBySlug(dto.getSlug()).isPresent()) {
            throw new ConflictException("Este slug de empresa já está em uso.");
        }

        Empresa empresa = modelMapper.map(dto, Empresa.class);
        empresa.setNome(dto.getNomeEmpresa());
        empresa.setRazaoSocial(dto.getRazaoSocial());
        empresa.setSlug(dto.getSlug());
        empresa.setEmail(emailAdmin);
        empresa.setStatus(true);
        empresa.setPlano(PlanoEmpresa.SIMPLES);
        empresa.setLimiteAssistentes(PlanoEmpresa.SIMPLES.getMaxAssistentes());
        empresa.setInteracoesDisponiveis(PlanoEmpresa.SIMPLES.getLimiteInteracoesMensal());
        empresa.setInteracoesConsumidasCiclo(0L);
        empresa.setInteracoesConsumidasTotal(0L);
        empresa.setCicloRenovaEm(LocalDateTime.now().plusDays(30));
        empresa.setTokensConsumidos(0L);

        Empresa empresaGuardada = empresaRepository.save(empresa);

        Usuario admin = new Usuario();
        admin.setEmpresaId(empresaGuardada.getId());
        admin.setNome(dto.getNomeAdmin());
        admin.setEmail(emailAdmin);
        admin.setSenha(passwordEncoder.encode(dto.getSenhaAdmin()));
        admin.setPerfil("ADMIN");
        admin.setStatus(true);
        boolean exigirVerificacao = authService != null && authService.isRequireEmailVerification();
        admin.setEmailVerificado(!exigirVerificacao);

        Usuario adminSalvo = usuarioRepository.save(admin);

        if (authService != null && exigirVerificacao) {
            authService.gerarEEnviarVerificacaoEmail(adminSalvo != null ? adminSalvo : admin);
        }

        registrarTransacaoCredito(
                empresaGuardada,
                TipoTransacaoCredito.FRANQUIA_INICIAL,
                empresaGuardada.getCreditosTokens(),
                0L,
                empresaGuardada.getCreditosTokens(),
                "Franquia inicial do plano " + empresaGuardada.getPlano().name(),
                emailAdmin
        );

        return toResponseDTO(empresaGuardada);
    }

    // IMPORTANTE: Nenhuma configuração ou atualização de perfil desconta créditos/tokens!
    @Transactional
    public EmpresaResponseDTO atualizarMeuPerfil(EmpresaUpdateRequestDTO dto) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        empresa.setNome(dto.getNomeEmpresa());
        if (dto.getRazaoSocial() != null) {
            empresa.setRazaoSocial(dto.getRazaoSocial());
        }
        if (dto.getNomeBot() != null) {
            empresa.setNomeBot(dto.getNomeBot());
        }
        if (dto.getDominiosPermitidos() != null) {
            empresa.setDominiosPermitidos(widgetOriginValidatorService.normalizarEValidarDominios(dto.getDominiosPermitidos()));
        }
        if (dto.getPlano() != null && !dto.getPlano().trim().isEmpty()) {
            PlanoEmpresa novoPlano = PlanoEmpresa.fromString(dto.getPlano());
            if (novoPlano != empresa.getPlano()) {
                exigirAutorizacaoAlteracaoCobranca();
                PlanoEmpresa planoAntigo = empresa.getPlano();
                empresa.setPlano(novoPlano);
                empresa.setLimiteAssistentes(Math.max(empresa.getLimiteAssistentes(), novoPlano.getMaxAssistentes()));
                if (novoPlano.isSuperiorA(planoAntigo)) {
                    empresa.setInteracoesDisponiveis(Math.max(empresa.getInteracoesDisponiveis(), novoPlano.getLimiteInteracoesMensal()));
                    empresa.setInteracoesConsumidasCiclo(0L);
                    empresa.setCicloRenovaEm(LocalDateTime.now().plusDays(30));
                }
            }
        }
        empresa.setUpdatedAt(LocalDateTime.now());

        Empresa atualizada = empresaRepository.save(empresa);
        return toResponseDTO(atualizada);
    }

    public EmpresaResponseDTO atualizarMeuPerfil(EmpresaRegistroRequestDTO dto) {
        return atualizarMeuPerfil(new EmpresaUpdateRequestDTO(dto.getNomeEmpresa(), dto.getRazaoSocial(), null));
    }

    @Transactional(readOnly = true)
    public EmpresaResponseDTO obterMeuPerfil() {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));
        return toResponseDTO(empresa);
    }

    @Transactional
    public EmpresaResponseDTO alterarPlano(PlanoEmpresa novoPlano) {
        exigirAutorizacaoAlteracaoCobranca();
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));
        long saldoAnterior = empresa.getInteracoesDisponiveis();
        empresa.setPlano(novoPlano);
        empresa.setLimiteAssistentes(Math.max(empresa.getLimiteAssistentes(), novoPlano.getMaxAssistentes()));
        if (empresa.getInteracoesDisponiveis() < novoPlano.getLimiteInteracoesMensal()) {
            empresa.setInteracoesDisponiveis(novoPlano.getLimiteInteracoesMensal());
        }
        empresa.setInteracoesConsumidasCiclo(0L);
        empresa.setCicloRenovaEm(LocalDateTime.now().plusDays(30));
        empresa.setUpdatedAt(LocalDateTime.now());
        Empresa salva = empresaRepository.save(empresa);
        if (salva.getInteracoesDisponiveis() > saldoAnterior) {
            registrarTransacaoCredito(
                    salva,
                    TipoTransacaoCredito.PLANO_UPGRADE,
                    salva.getInteracoesDisponiveis() - saldoAnterior,
                    saldoAnterior,
                    salva.getInteracoesDisponiveis(),
                    "Ajuste de franquia mensal por alteração para o plano " + novoPlano.getNomeExibicao(),
                    obterEmailUsuarioAtual(salva.getEmail())
            );
        }
        return toResponseDTO(salva);
    }

    @Transactional
    public EmpresaResponseDTO recarregarCreditos(long tokensAdicionais) {
        exigirAutorizacaoAlteracaoCobranca();
        if (tokensAdicionais <= 0) {
            throw new BusinessException("A quantidade de créditos a adicionar deve ser maior que zero.");
        }
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));
        long saldoAnterior = empresa.getCreditosTokens();
        empresa.setCreditosTokens(saldoAnterior + tokensAdicionais);
        empresa.setUpdatedAt(LocalDateTime.now());
        Empresa salva = empresaRepository.save(empresa);
        registrarTransacaoCredito(
                salva,
                TipoTransacaoCredito.RECARGA_CLIENTE,
                tokensAdicionais,
                saldoAnterior,
                salva.getCreditosTokens(),
                "Recarga de créditos realizada no painel da empresa",
                obterEmailUsuarioAtual(salva.getEmail())
        );
        return toResponseDTO(salva);
    }

    private void exigirAutorizacaoAlteracaoCobranca() {
        if (allowSelfServiceBillingWithoutPayment) {
            return;
        }
        if (saasOwnerAuthorizationService != null && saasOwnerAuthorizationService.isCurrentUserSaasOwner()) {
            return;
        }
        throw new AccessDeniedException(
                "Alteração direta de plano ou recarga manual de créditos requer confirmação de pagamento ou autorização do administrador do SaaS.");
    }

    @Transactional
    public EmpresaResponseDTO atualizarConfiguracaoTelegram(String botToken,
                                                            String chatId,
                                                            Boolean ativo,
                                                            boolean limparCredenciais) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        if (limparCredenciais) {
            empresa.setTelegramBotToken(null);
            empresa.setTelegramChatId(null);
            empresa.setTelegramAtivo(false);
            empresa.setUpdatedAt(LocalDateTime.now());
            return toResponseDTO(empresaRepository.save(empresa));
        }

        if (botToken != null) {
            String limpo = botToken.trim();
            if (!limpo.isEmpty()) {
                empresa.setTelegramBotToken(telegramNotificationService.validarBotToken(limpo));
            }
        }

        if (chatId != null) {
            String limpo = chatId.trim();
            empresa.setTelegramChatId(limpo.isEmpty() ? null : telegramNotificationService.validarChatId(limpo));
        }

        if (ativo != null) {
            if (Boolean.TRUE.equals(ativo) && !empresa.hasTelegramConfigurado()) {
                throw new BusinessException("Configure o Bot Token e o Chat ID antes de ativar os alertas no Telegram.");
            }
            empresa.setTelegramAtivo(ativo);
        } else if (!empresa.hasTelegramConfigurado()) {
            empresa.setTelegramAtivo(false);
        }

        empresa.setUpdatedAt(LocalDateTime.now());
        return toResponseDTO(empresaRepository.save(empresa));
    }

    public TelegramNotificationService.TelegramDeliveryResult testarTelegram(String botTokenOpcional, String chatIdOpcional) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        String tokenAlvo = (botTokenOpcional != null && !botTokenOpcional.isBlank())
                ? botTokenOpcional.trim()
                : empresa.getTelegramBotToken();
        String chatAlvo = (chatIdOpcional != null && !chatIdOpcional.isBlank())
                ? chatIdOpcional.trim()
                : empresa.getTelegramChatId();

        return telegramNotificationService.enviarTeste(tokenAlvo, chatAlvo, empresa.getNome());
    }

    public java.util.List<TelegramNotificationService.TelegramChatCandidate> detectarChatsTelegram(String botTokenOpcional) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        String tokenAlvo = (botTokenOpcional != null && !botTokenOpcional.isBlank())
                ? botTokenOpcional.trim()
                : empresa.getTelegramBotToken();

        return telegramNotificationService.descobrirChatsRecentes(tokenAlvo);
    }

    @Transactional
    public EmpresaResponseDTO atualizarConfiguracaoWhatsapp(String whatsappTransbordo,
                                                            Boolean ativo,
                                                            boolean limparNumero) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        if (limparNumero) {
            empresa.setWhatsappTransbordo(null);
            empresa.setWhatsappAtivo(false);
            empresa.setUpdatedAt(LocalDateTime.now());
            return toResponseDTO(empresaRepository.save(empresa));
        }

        if (whatsappTransbordo != null) {
            String limpo = whatsappTransbordo.trim();
            empresa.setWhatsappTransbordo(limpo.isEmpty()
                    ? null
                    : whatsAppTransbordoService.normalizarEValidarNumero(limpo));
        }

        if (ativo != null) {
            if (Boolean.TRUE.equals(ativo) && !empresa.hasWhatsappConfigurado()) {
                throw new BusinessException("Cadastre um número de WhatsApp antes de ativar o transbordo.");
            }
            empresa.setWhatsappAtivo(ativo);
        } else if (!empresa.hasWhatsappConfigurado()) {
            empresa.setWhatsappAtivo(false);
        }

        empresa.setUpdatedAt(LocalDateTime.now());
        return toResponseDTO(empresaRepository.save(empresa));
    }

    @Transactional
    public EmpresaResponseDTO atualizarConfiguracaoChatwoot(String chatwootUrl,
                                                            String chatwootAccountId,
                                                            String chatwootInboxId,
                                                            String chatwootApiToken,
                                                            String chatwootTeamId,
                                                            Boolean ativo,
                                                            boolean limparCredenciais,
                                                            boolean regenerarWebhookSecret) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        if (limparCredenciais) {
            empresa.setChatwootUrl(null);
            empresa.setChatwootAccountId(null);
            empresa.setChatwootInboxId(null);
            empresa.setChatwootApiToken(null);
            empresa.setChatwootTeamId(null);
            empresa.setChatwootWebhookSecret(null);
            empresa.setChatwootAtivo(false);
            empresa.setUpdatedAt(LocalDateTime.now());
            return toResponseDTO(empresaRepository.save(empresa));
        }

        if (chatwootUrl != null) {
            String limpo = chatwootUrl.trim();
            empresa.setChatwootUrl(limpo.isEmpty() ? null : chatwootIntegrationService.validarENormalizarUrl(limpo));
        }

        if (chatwootAccountId != null) {
            String limpo = chatwootAccountId.trim();
            empresa.setChatwootAccountId(limpo.isEmpty()
                    ? null
                    : chatwootIntegrationService.validarIdNumerico(limpo, "Account ID", true));
        }

        if (chatwootInboxId != null) {
            String limpo = chatwootInboxId.trim();
            empresa.setChatwootInboxId(limpo.isEmpty()
                    ? null
                    : chatwootIntegrationService.validarIdNumerico(limpo, "Inbox ID", false));
        }

        if (chatwootApiToken != null) {
            String limpo = chatwootApiToken.trim();
            if (!limpo.isEmpty()) {
                empresa.setChatwootApiToken(chatwootIntegrationService.validarApiToken(limpo));
            }
        }

        if (chatwootTeamId != null) {
            String limpo = chatwootTeamId.trim();
            empresa.setChatwootTeamId(limpo.isEmpty()
                    ? null
                    : chatwootIntegrationService.validarIdNumerico(limpo, "Team ID", false));
        }

        if (regenerarWebhookSecret
                || (empresa.hasChatwootConfigurado()
                    && (empresa.getChatwootWebhookSecret() == null || empresa.getChatwootWebhookSecret().isBlank()))) {
            empresa.setChatwootWebhookSecret(chatwootIntegrationService.gerarWebhookSecret());
        }

        if (ativo != null) {
            if (Boolean.TRUE.equals(ativo) && !empresa.hasChatwootConfigurado()) {
                throw new BusinessException("Configure a URL, o Account ID e o API Access Token antes de ativar o Chatwoot.");
            }
            empresa.setChatwootAtivo(ativo);
        } else if (!empresa.hasChatwootConfigurado()) {
            empresa.setChatwootAtivo(false);
        }

        empresa.setUpdatedAt(LocalDateTime.now());
        return toResponseDTO(empresaRepository.save(empresa));
    }

    public ChatwootIntegrationService.ChatwootConnectionTestResult testarChatwoot(String urlOpcional,
                                                                                  String accountIdOpcional,
                                                                                  String apiTokenOpcional) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));

        String urlAlvo = (urlOpcional != null && !urlOpcional.isBlank())
                ? urlOpcional.trim()
                : empresa.getChatwootUrl();
        String accountAlvo = (accountIdOpcional != null && !accountIdOpcional.isBlank())
                ? accountIdOpcional.trim()
                : empresa.getChatwootAccountId();
        String tokenAlvo = (apiTokenOpcional != null && !apiTokenOpcional.isBlank())
                ? apiTokenOpcional.trim()
                : empresa.getChatwootApiToken();

        return chatwootIntegrationService.testarConexao(urlAlvo, accountAlvo, tokenAlvo);
    }

    @Transactional
    public EmpresaResponseDTO atualizarDominiosPermitidos(String dominiosRaw) {
        UUID empresaId = obterEmpresaIdContexto();
        Empresa empresa = empresaRepository.findById(empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Empresa não encontrada."));
        String normalizados = widgetOriginValidatorService.normalizarEValidarDominios(dominiosRaw);
        empresa.setDominiosPermitidos(normalizados);
        empresa.setUpdatedAt(LocalDateTime.now());
        return toResponseDTO(empresaRepository.save(empresa));
    }

    private EmpresaResponseDTO toResponseDTO(Empresa empresa) {
        EmpresaResponseDTO dto = modelMapper.map(empresa, EmpresaResponseDTO.class);
        PlanoEmpresa plano = empresa.getPlano();
        dto.setPlano(plano);
        dto.setPlanoNome(plano.getNomeExibicao());
        dto.setPrecoMensalBrl(plano.getPrecoMensalBrl());
        dto.setInteracoesDisponiveis(empresa.getInteracoesDisponiveis());
        dto.setInteracoesConsumidasCiclo(empresa.getInteracoesConsumidasCiclo());
        dto.setInteracoesConsumidasTotal(empresa.getInteracoesConsumidasTotal());
        dto.setLimiteInteracoesMensal(plano.getLimiteInteracoesMensal());
        dto.setCicloRenovaEm(empresa.getCicloRenovaEm());
        dto.setLimiteAssistentes(Math.max(empresa.getLimiteAssistentes(), plano.getMaxAssistentes()));
        dto.setCreditosTokens(empresa.getInteracoesDisponiveis());
        dto.setTokensConsumidos(empresa.getTokensConsumidos());
        dto.setMaxArquivos(empresa.getMaxArquivosPermitidos());
        dto.setLimiteArmazenamentoBytes(empresa.getLimiteArmazenamentoBytes());
        dto.setDominiosPermitidos(empresa.getDominiosPermitidos());
        dto.setTelegramChatId(empresa.getTelegramChatId());
        dto.setTelegramBotConfigurado(empresa.getTelegramBotToken() != null && !empresa.getTelegramBotToken().isBlank());
        dto.setTelegramAtivo(empresa.isTelegramAtivo());
        dto.setWhatsappTransbordo(empresa.getWhatsappTransbordo());
        dto.setWhatsappAtivo(empresa.isWhatsappAtivo());
        dto.setChatwootUrl(empresa.getChatwootUrl());
        dto.setChatwootAccountId(empresa.getChatwootAccountId());
        dto.setChatwootInboxId(empresa.getChatwootInboxId());
        dto.setChatwootTeamId(empresa.getChatwootTeamId());
        dto.setChatwootTokenConfigurado(empresa.getChatwootApiToken() != null && !empresa.getChatwootApiToken().isBlank());
        dto.setChatwootAtivo(empresa.isChatwootAtivo());
        dto.setChatwootWebhookSecret(empresa.getChatwootWebhookSecret());
        dto.setChatwootWebhookUrl(chatwootIntegrationService.montarWebhookUrl(empresa));
        boolean isOwner = saasOwnerAuthorizationService != null
                && saasOwnerAuthorizationService.isCurrentUserSaasOwner();
        dto.setSaasOwner(isOwner);

        // Preenche perfil e permissões granulares do usuário autenticado (ADMIN vs FUNCIONARIO)
        Optional<Usuario> usuarioAtualOpt = permissaoAcessoService != null
                ? permissaoAcessoService.obterUsuarioAutenticado()
                : Optional.empty();
        if (usuarioAtualOpt.isPresent()) {
            Usuario u = usuarioAtualOpt.get();
            String perfilNorm = u.getPerfil() != null ? u.getPerfil().trim().toUpperCase() : "ADMIN";
            dto.setUsuarioPerfil(perfilNorm);
            dto.setUsuarioNome(u.getNome());
            dto.setUsuarioEmail(u.getEmail());
            if ("ADMIN".equals(perfilNorm)) {
                dto.setPermissoes(java.util.Arrays.stream(PermissaoFuncionario.values())
                        .map(Enum::name)
                        .toList());
                dto.setAcessoTodosAssistentes(true);
                dto.setAssistentesPermitidos(java.util.Collections.emptyList());
            } else {
                dto.setPermissoes(u.getPermissoesList());
                dto.setAcessoTodosAssistentes(u.isAcessoTodosAssistentes());
                dto.setAssistentesPermitidos(u.getAssistentesPermitidosList());
            }
        } else {
            dto.setUsuarioPerfil("ADMIN");
            dto.setPermissoes(java.util.Arrays.stream(PermissaoFuncionario.values())
                    .map(Enum::name)
                    .toList());
            dto.setAcessoTodosAssistentes(true);
            dto.setAssistentesPermitidos(java.util.Collections.emptyList());
        }

        if (isOwner) {
            dto.setPlanoVencido(false);
            dto.setAvisoVencimentoProximo(false);
            dto.setDiasParaVencimento(null);
            dto.setStatusVencimento("ATIVO");
            dto.setMensagemVencimento(null);
        } else {
            boolean vencido = empresa.isPlanoVencido();
            boolean vencendo = empresa.isAvisoVencimentoProximo();
            Long diasRestantes = empresa.calcularDiasParaVencimento();
            dto.setPlanoVencido(vencido);
            dto.setAvisoVencimentoProximo(vencendo);
            dto.setDiasParaVencimento(diasRestantes);
            dto.setStatusVencimento(empresa.getStatusVencimento());

            String dataFmt = empresa.getCicloRenovaEm() != null
                    ? empresa.getCicloRenovaEm().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    : null;

            if (vencido) {
                dto.setMensagemVencimento(dataFmt != null
                        ? "Seu plano " + plano.getNomeExibicao() + " venceu em " + dataFmt
                        + ". Renove seu plano ou escolha uma nova assinatura para reativar os assistentes de IA e liberar o painel."
                        : "Seu plano está vencido. Renove ou escolha um plano para reativar os assistentes de IA.");
            } else if (vencendo && diasRestantes != null) {
                if (diasRestantes <= 1L) {
                    dto.setMensagemVencimento("Atenção: seu plano " + plano.getNomeExibicao()
                            + " vence em até 24h (" + dataFmt
                            + "). Renove agora para evitar a pausa dos seus assistentes de IA.");
                } else {
                    dto.setMensagemVencimento("Atenção: seu plano " + plano.getNomeExibicao()
                            + " vence em " + diasRestantes + " dias (" + dataFmt
                            + "). Renove antecipadamente para manter seus assistentes ativos sem perder os dias restantes.");
                }
            } else {
                dto.setMensagemVencimento(null);
            }
        }
        return dto;
    }

    private void registrarTransacaoCredito(Empresa empresa, TipoTransacaoCredito tipo, long delta,
                                           long saldoAnterior, long saldoPosterior, String motivo, String emailAutor) {
        if (creditoTransacaoRepository == null || empresa.getId() == null) {
            return;
        }
        CreditoTransacao transacao = new CreditoTransacao(
                empresa.getId(),
                empresa.getNome() != null ? empresa.getNome() : "Empresa",
                tipo,
                delta,
                saldoAnterior,
                saldoPosterior,
                motivo,
                emailAutor != null ? emailAutor : "sistema"
        );
        creditoTransacaoRepository.save(transacao);
    }

    private String obterEmailUsuarioAtual(String fallback) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null
                && !"anonymousUser".equalsIgnoreCase(auth.getName())) {
            return auth.getName();
        }
        return fallback != null ? fallback : "sistema";
    }

    private UUID obterEmpresaIdContexto() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto de empresa não identificado para esta operação.");
        }
        return tenantId;
    }

    public Optional<Empresa> buscarPorApiKey(String apiKey) {
        return Optional.empty();
    }
}
