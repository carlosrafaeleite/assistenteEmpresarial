package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.UsuarioResponseDTO;
import com.assistente.empresarial.enuns.PermissaoFuncionario;
import com.assistente.empresarial.enuns.TipoAuthToken;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.AuthToken;
import com.assistente.empresarial.model.Usuario;
import com.assistente.empresarial.repository.AuthTokenRepository;
import com.assistente.empresarial.repository.UsuarioRepository;
import com.assistente.empresarial.security.SaasOwnerAuthorizationService;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final ModelMapper modelMapper;
    private final SaasOwnerAuthorizationService saasOwnerAuthorizationService;
    private final AuthTokenRepository authTokenRepository;
    private final TransactionalEmailService emailService;

    @Value("${app.auth.require-email-verification:false}")
    private boolean requireEmailVerification = false;

    @Value("${app.auth.refresh-token-days:14}")
    private long refreshTokenDays = 14L;

    @Value("${app.auth.password-reset-minutes:30}")
    private long passwordResetMinutes = 30L;

    @Value("${app.auth.email-verification-hours:24}")
    private long emailVerificationHours = 24L;

    @Autowired
    public AuthService(UsuarioRepository usuarioRepository,
                       PasswordEncoder passwordEncoder,
                       ModelMapper modelMapper,
                       @Autowired(required = false) SaasOwnerAuthorizationService saasOwnerAuthorizationService,
                       @Autowired(required = false) AuthTokenRepository authTokenRepository,
                       @Autowired(required = false) TransactionalEmailService emailService) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.modelMapper = modelMapper;
        this.saasOwnerAuthorizationService = saasOwnerAuthorizationService;
        this.authTokenRepository = authTokenRepository;
        this.emailService = emailService != null ? emailService : new TransactionalEmailService();
    }

    public AuthService(UsuarioRepository usuarioRepository,
                       PasswordEncoder passwordEncoder,
                       ModelMapper modelMapper,
                       SaasOwnerAuthorizationService saasOwnerAuthorizationService) {
        this(usuarioRepository, passwordEncoder, modelMapper, saasOwnerAuthorizationService, null, new TransactionalEmailService());
    }

    public AuthService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder, ModelMapper modelMapper) {
        this(usuarioRepository, passwordEncoder, modelMapper, null, null, new TransactionalEmailService());
    }

    // Retorna a entidade Usuario para que o Controller possa extrair o ID da empresa e gerar o token
    public Usuario validarCredenciais(String email, String senhaLimpa) {
        String emailNormalizado = email != null ? email.trim() : "";
        Optional<Usuario> usuarioOpt = usuarioRepository.findByEmailIgnoreCase(emailNormalizado);
        if (usuarioOpt.isEmpty()) {
            usuarioOpt = usuarioRepository.findByEmail(emailNormalizado);
        }

        if (usuarioOpt.isPresent()) {
            Usuario usuario = usuarioOpt.get();
            if (senhaLimpa != null && passwordEncoder.matches(senhaLimpa, usuario.getSenha()) && usuario.isStatus()) {
                if (requireEmailVerification && !usuario.isEmailVerificado()) {
                    throw new BadCredentialsException("Confirme seu e-mail antes de acessar a plataforma.");
                }
                return usuario;
            }
        }
        throw new BadCredentialsException("E-mail ou senha inválidos, ou usuário inativo.");
    }

    @Transactional
    public String emitirRefreshToken(Usuario usuario) {
        if (authTokenRepository == null || usuario == null || usuario.getId() == null) {
            return null;
        }
        String rawToken = gerarTokenSeguro();
        AuthToken entity = new AuthToken(
                usuario.getId(),
                usuario.getEmpresaId(),
                TipoAuthToken.REFRESH_TOKEN,
                sha256(rawToken),
                LocalDateTime.now().plusDays(refreshTokenDays)
        );
        authTokenRepository.save(entity);
        return rawToken;
    }

    /**
     * Valida um refresh token, revoga-o (rotação) e devolve o usuário + novo refresh token.
     */
    @Transactional
    public RefreshRotationResult rotacionarRefreshToken(String refreshTokenPlano) {
        if (authTokenRepository == null || refreshTokenPlano == null || refreshTokenPlano.isBlank()) {
            throw new BadCredentialsException("Refresh token inválido ou ausente.");
        }
        String hash = sha256(refreshTokenPlano.trim());
        AuthToken tokenEntity = authTokenRepository.findByTokenHashAndTipo(hash, TipoAuthToken.REFRESH_TOKEN)
                .orElseThrow(() -> new BadCredentialsException("Refresh token inválido ou revogado."));

        if (!tokenEntity.isValidoAgora()) {
            // Reuso de token revogado/usado: revoga todas as sessões por segurança
            authTokenRepository.revogarTodosPorUsuarioETipo(tokenEntity.getUsuarioId(), TipoAuthToken.REFRESH_TOKEN);
            throw new BadCredentialsException("Sessão expirada ou revogada. Faça login novamente.");
        }

        Usuario usuario = usuarioRepository.findById(tokenEntity.getUsuarioId())
                .filter(Usuario::isStatus)
                .orElseThrow(() -> new BadCredentialsException("Usuário inativo ou não encontrado."));

        tokenEntity.setRevogado(true);
        tokenEntity.setUsadoEm(LocalDateTime.now());
        authTokenRepository.save(tokenEntity);

        String novoRefreshToken = emitirRefreshToken(usuario);
        return new RefreshRotationResult(usuario, novoRefreshToken);
    }

    @Transactional
    public void revogarRefreshToken(String refreshTokenPlano) {
        if (authTokenRepository == null || refreshTokenPlano == null || refreshTokenPlano.isBlank()) {
            return;
        }
        authTokenRepository.findByTokenHashAndTipo(sha256(refreshTokenPlano.trim()), TipoAuthToken.REFRESH_TOKEN)
                .ifPresent(token -> {
                    token.setRevogado(true);
                    authTokenRepository.save(token);
                });
    }

    @Transactional
    public String gerarEEnviarVerificacaoEmail(Usuario usuario) {
        if (usuario == null || usuario.getId() == null) {
            return null;
        }
        String rawToken = gerarTokenSeguro();
        if (authTokenRepository != null) {
            authTokenRepository.revogarTodosPorUsuarioETipo(usuario.getId(), TipoAuthToken.EMAIL_VERIFICATION);
            AuthToken entity = new AuthToken(
                    usuario.getId(),
                    usuario.getEmpresaId(),
                    TipoAuthToken.EMAIL_VERIFICATION,
                    sha256(rawToken),
                    LocalDateTime.now().plusHours(emailVerificationHours)
            );
            authTokenRepository.save(entity);
        }
        emailService.enviarVerificacaoEmail(usuario.getEmail(), usuario.getNome(), rawToken);
        return rawToken;
    }

    @Transactional
    public void reenviarVerificacaoEmail(String email) {
        if (email == null || email.isBlank()) {
            return;
        }
        buscarUsuarioPorEmail(email.trim())
                .filter(u -> u.isStatus() && !u.isEmailVerificado())
                .ifPresent(this::gerarEEnviarVerificacaoEmail);
    }

    @Transactional
    public void verificarEmail(String tokenPlano) {
        if (authTokenRepository == null || tokenPlano == null || tokenPlano.isBlank()) {
            throw new BusinessException("Token de verificação de e-mail inválido.");
        }
        AuthToken tokenEntity = authTokenRepository
                .findByTokenHashAndTipo(sha256(tokenPlano.trim()), TipoAuthToken.EMAIL_VERIFICATION)
                .orElseThrow(() -> new BusinessException("Token de verificação inválido ou expirado."));

        if (!tokenEntity.isValidoAgora()) {
            throw new BusinessException("Token de verificação expirado ou já utilizado.");
        }

        Usuario usuario = usuarioRepository.findById(tokenEntity.getUsuarioId())
                .orElseThrow(() -> new BusinessException("Usuário associado ao token não encontrado."));

        usuario.setEmailVerificado(true);
        usuario.setUpdatedAt(LocalDateTime.now());
        usuarioRepository.save(usuario);

        tokenEntity.setUsadoEm(LocalDateTime.now());
        tokenEntity.setRevogado(true);
        authTokenRepository.save(tokenEntity);
    }

    /**
     * Gera token de redefinição de senha de uso único (30 min) e dispara e-mail transacional.
     * Sempre retorna silenciosamente caso o e-mail não exista (evita enumeração de contas).
     */
    @Transactional
    public Optional<String> solicitarRecuperacaoSenha(String email) {
        if (email == null || email.isBlank() || authTokenRepository == null) {
            return Optional.empty();
        }
        Optional<Usuario> usuarioOpt = buscarUsuarioPorEmail(email.trim()).filter(Usuario::isStatus);
        if (usuarioOpt.isEmpty()) {
            return Optional.empty();
        }

        Usuario usuario = usuarioOpt.get();
        authTokenRepository.revogarTodosPorUsuarioETipo(usuario.getId(), TipoAuthToken.PASSWORD_RESET);

        String rawToken = gerarTokenSeguro();
        AuthToken entity = new AuthToken(
                usuario.getId(),
                usuario.getEmpresaId(),
                TipoAuthToken.PASSWORD_RESET,
                sha256(rawToken),
                LocalDateTime.now().plusMinutes(passwordResetMinutes)
        );
        authTokenRepository.save(entity);

        emailService.enviarRecuperacaoSenha(usuario.getEmail(), usuario.getNome(), rawToken);
        return Optional.of(rawToken);
    }

    @Transactional
    public void redefinirSenha(String tokenPlano, String novaSenha) {
        if (authTokenRepository == null || tokenPlano == null || tokenPlano.isBlank()) {
            throw new BusinessException("Token de redefinição de senha inválido.");
        }
        if (novaSenha == null || novaSenha.length() < MIN_PASSWORD_LENGTH) {
            throw new BusinessException("A nova senha deve conter no mínimo " + MIN_PASSWORD_LENGTH + " caracteres.");
        }

        AuthToken tokenEntity = authTokenRepository
                .findByTokenHashAndTipo(sha256(tokenPlano.trim()), TipoAuthToken.PASSWORD_RESET)
                .orElseThrow(() -> new BusinessException("Token de redefinição inválido ou expirado."));

        if (!tokenEntity.isValidoAgora()) {
            throw new BusinessException("Token de redefinição expirado ou já utilizado.");
        }

        Usuario usuario = usuarioRepository.findById(tokenEntity.getUsuarioId())
                .filter(Usuario::isStatus)
                .orElseThrow(() -> new BusinessException("Usuário inativo ou não encontrado."));

        usuario.setSenha(passwordEncoder.encode(novaSenha));
        usuario.setUpdatedAt(LocalDateTime.now());
        usuarioRepository.save(usuario);

        tokenEntity.setUsadoEm(LocalDateTime.now());
        tokenEntity.setRevogado(true);
        authTokenRepository.save(tokenEntity);

        // Revoga todos os refresh tokens ativos do usuário após troca de senha
        authTokenRepository.revogarTodosPorUsuarioETipo(usuario.getId(), TipoAuthToken.REFRESH_TOKEN);
    }

    public boolean isRequireEmailVerification() {
        return requireEmailVerification;
    }

    public UsuarioResponseDTO converterParaDTO(Usuario usuario) {
        UsuarioResponseDTO dto = modelMapper.map(usuario, UsuarioResponseDTO.class);
        boolean isOwner = saasOwnerAuthorizationService != null && saasOwnerAuthorizationService.isSaasOwner(usuario);
        dto.setSaasOwner(isOwner);
        if ("ADMIN".equalsIgnoreCase(usuario.getPerfil())) {
            dto.setPermissoes(java.util.Arrays.stream(PermissaoFuncionario.values())
                    .map(Enum::name)
                    .toList());
            dto.setAcessoTodosAssistentes(true);
            dto.setAssistentesPermitidos(java.util.Collections.emptyList());
        } else {
            dto.setPermissoes(usuario.getPermissoesList());
            dto.setAcessoTodosAssistentes(usuario.isAcessoTodosAssistentes());
            dto.setAssistentesPermitidos(usuario.getAssistentesPermitidosList());
        }
        return dto;
    }

    private Optional<Usuario> buscarUsuarioPorEmail(String email) {
        Optional<Usuario> opt = usuarioRepository.findByEmailIgnoreCase(email);
        return opt.isPresent() ? opt : usuarioRepository.findByEmail(email);
    }

    private String gerarTokenSeguro() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível", e);
        }
    }

    public record RefreshRotationResult(Usuario usuario, String refreshToken) {
    }
}
