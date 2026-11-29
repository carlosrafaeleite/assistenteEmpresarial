package com.assistente.empresarial.service;

import com.assistente.empresarial.enuns.TipoAuthToken;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.AuthToken;
import com.assistente.empresarial.model.Empresa;
import com.assistente.empresarial.model.Usuario;
import com.assistente.empresarial.repository.AuthTokenRepository;
import com.assistente.empresarial.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class Fase2ProductionInfraTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private AuthTokenRepository authTokenRepository;

    @Mock
    private TransactionalEmailService emailService;

    @Mock
    private S3Client s3Client;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Test
    @DisplayName("[Fase 2 - Auth] Deve emitir, rotacionar refresh token e detectar reuso revogando sessões")
    void deveRotacionarRefreshTokenEDetectarReuso() {
        UUID userId = UUID.randomUUID();
        UUID empresaId = UUID.randomUUID();
        Usuario usuario = new Usuario();
        usuario.setId(userId);
        usuario.setEmpresaId(empresaId);
        usuario.setEmail("cliente@empresa.com");
        usuario.setNome("Cliente");
        usuario.setStatus(true);

        AuthService authService = new AuthService(
                usuarioRepository, encoder, new ModelMapper(), null, authTokenRepository, emailService);

        ArgumentCaptor<AuthToken> savedCaptor = ArgumentCaptor.forClass(AuthToken.class);
        when(authTokenRepository.save(savedCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));

        String rawRefresh = authService.emitirRefreshToken(usuario);
        assertNotNull(rawRefresh);
        AuthToken tokenSalvo = savedCaptor.getValue();
        assertEquals(AuthService.sha256(rawRefresh), tokenSalvo.getTokenHash());
        assertNotEquals(rawRefresh, tokenSalvo.getTokenHash(), "Nunca deve salvar refresh token em texto puro");

        when(authTokenRepository.findByTokenHashAndTipo(tokenSalvo.getTokenHash(), TipoAuthToken.REFRESH_TOKEN))
                .thenReturn(Optional.of(tokenSalvo));
        when(usuarioRepository.findById(userId)).thenReturn(Optional.of(usuario));

        AuthService.RefreshRotationResult rotated = authService.rotacionarRefreshToken(rawRefresh);
        assertNotNull(rotated.refreshToken());
        assertNotEquals(rawRefresh, rotated.refreshToken());
        assertTrue(tokenSalvo.isRevogado(), "Refresh token antigo deve ser revogado na rotação");

        // Tentar reutilizar o token antigo já revogado deve falhar e revogar todas as sessões do usuário
        assertThrows(BadCredentialsException.class, () -> authService.rotacionarRefreshToken(rawRefresh));
        verify(authTokenRepository).revogarTodosPorUsuarioETipo(userId, TipoAuthToken.REFRESH_TOKEN);
    }

    @Test
    @DisplayName("[Fase 2 - Auth] Deve exigir verificação de e-mail quando habilitada e liberar após confirmar token")
    void deveVerificarEmailDoUsuario() {
        UUID userId = UUID.randomUUID();
        UUID empresaId = UUID.randomUUID();
        Usuario usuario = new Usuario();
        usuario.setId(userId);
        usuario.setEmpresaId(empresaId);
        usuario.setEmail("novo@loja.com");
        usuario.setNome("Novo Lojista");
        usuario.setSenha(encoder.encode("SenhaForte123"));
        usuario.setStatus(true);
        usuario.setEmailVerificado(false);

        AuthService authService = new AuthService(
                usuarioRepository, encoder, new ModelMapper(), null, authTokenRepository, emailService);
        ReflectionTestUtils.setField(authService, "requireEmailVerification", true);

        when(usuarioRepository.findByEmailIgnoreCase("novo@loja.com")).thenReturn(Optional.of(usuario));
        assertThrows(BadCredentialsException.class, () -> authService.validarCredenciais("novo@loja.com", "SenhaForte123"));

        ArgumentCaptor<AuthToken> tokenCaptor = ArgumentCaptor.forClass(AuthToken.class);
        when(authTokenRepository.save(tokenCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));

        String rawToken = authService.gerarEEnviarVerificacaoEmail(usuario);
        verify(emailService).enviarVerificacaoEmail("novo@loja.com", "Novo Lojista", rawToken);

        AuthToken saved = tokenCaptor.getValue();
        when(authTokenRepository.findByTokenHashAndTipo(AuthService.sha256(rawToken), TipoAuthToken.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(saved));
        when(usuarioRepository.findById(userId)).thenReturn(Optional.of(usuario));

        authService.verificarEmail(rawToken);
        assertTrue(usuario.isEmailVerificado());
        assertDoesNotThrow(() -> authService.validarCredenciais("novo@loja.com", "SenhaForte123"));
    }

    @Test
    @DisplayName("[Fase 2 - Auth] Deve redefinir senha com token de uso único e revogar refresh tokens")
    void deveRedefinirSenhaERevogarSessoes() {
        UUID userId = UUID.randomUUID();
        UUID empresaId = UUID.randomUUID();
        Usuario usuario = new Usuario();
        usuario.setId(userId);
        usuario.setEmpresaId(empresaId);
        usuario.setEmail("reset@loja.com");
        usuario.setNome("Lojista");
        usuario.setSenha(encoder.encode("SenhaAntiga123"));
        usuario.setStatus(true);

        AuthService authService = new AuthService(
                usuarioRepository, encoder, new ModelMapper(), null, authTokenRepository, emailService);

        when(usuarioRepository.findByEmailIgnoreCase("reset@loja.com")).thenReturn(Optional.of(usuario));
        ArgumentCaptor<AuthToken> tokenCaptor = ArgumentCaptor.forClass(AuthToken.class);
        when(authTokenRepository.save(tokenCaptor.capture())).thenAnswer(inv -> inv.getArgument(0));

        String rawReset = authService.solicitarRecuperacaoSenha("reset@loja.com").orElseThrow();
        verify(emailService).enviarRecuperacaoSenha("reset@loja.com", "Lojista", rawReset);

        // Senha curta deve falhar
        assertThrows(BusinessException.class, () -> authService.redefinirSenha(rawReset, "123"));

        AuthToken resetEntity = tokenCaptor.getValue();
        when(authTokenRepository.findByTokenHashAndTipo(AuthService.sha256(rawReset), TipoAuthToken.PASSWORD_RESET))
                .thenReturn(Optional.of(resetEntity));
        when(usuarioRepository.findById(userId)).thenReturn(Optional.of(usuario));

        authService.redefinirSenha(rawReset, "NovaSenhaSegura2026!");
        assertTrue(encoder.matches("NovaSenhaSegura2026!", usuario.getSenha()));
        verify(authTokenRepository).revogarTodosPorUsuarioETipo(userId, TipoAuthToken.REFRESH_TOKEN);

        // Token de uso único não pode ser reutilizado
        assertThrows(BusinessException.class, () -> authService.redefinirSenha(rawReset, "OutraSenhaSegura2026!"));
    }

    @Test
    @DisplayName("[Fase 2 - Widget] Whitelist de domínios deve autorizar domínios/subdomínios permitidos e bloquear terceiros")
    void deveValidarWhitelistDeDominiosDoWidget() {
        WidgetOriginValidatorService validator = new WidgetOriginValidatorService();

        String normalizados = validator.normalizarEValidarDominios("https://MinhaLoja.com.br/produtos, *.minhaloja.com.br");
        assertEquals("minhaloja.com.br, *.minhaloja.com.br", normalizados);

        assertThrows(BusinessException.class, () -> validator.normalizarEValidarDominios("dominio invalido!!!"));

        Empresa empresa = new Empresa();
        empresa.setDominiosPermitidos(normalizados);

        MockHttpServletRequest reqAutorizada = new MockHttpServletRequest();
        reqAutorizada.addHeader("Origin", "https://checkout.minhaloja.com.br");
        assertDoesNotThrow(() -> validator.validarOrigem(empresa, reqAutorizada));

        MockHttpServletRequest reqSiteInvasor = new MockHttpServletRequest();
        reqSiteInvasor.addHeader("Origin", "https://copia-maliciosa.com");
        assertThrows(AccessDeniedException.class, () -> validator.validarOrigem(empresa, reqSiteInvasor));

        MockHttpServletRequest reqSemOrigin = new MockHttpServletRequest();
        assertThrows(AccessDeniedException.class, () -> validator.validarOrigem(empresa, reqSemOrigin));

        // Empresa sem whitelist configurada mantém compatibilidade aberta
        Empresa empresaAberta = new Empresa();
        empresaAberta.setDominiosPermitidos(null);
        assertDoesNotThrow(() -> validator.validarOrigem(empresaAberta, reqSiteInvasor));
    }

    @Test
    @DisplayName("[Fase 2 - Storage] FileStorageService em modo S3/R2 deve enviar, baixar e excluir objetos corretamente")
    void deveOperarComObjectStorageS3(@TempDir Path tempDir) throws Exception {
        FileStorageService storage = new FileStorageService(tempDir.toString(), "aifast-docs", s3Client);
        assertTrue(storage.isS3Enabled());

        UUID empresaId = UUID.randomUUID();
        byte[] conteudo = "Catalogo oficial S3".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "catalogo.txt", "text/plain", conteudo);

        String uri = storage.armazenar(file, empresaId, "doc_catalogo.txt");
        assertEquals("s3://aifast-docs/" + empresaId + "/doc_catalogo.txt", uri);
        verify(s3Client).putObject(any(PutObjectRequest.class), any(RequestBody.class));

        ResponseInputStream<GetObjectResponse> responseStream = new ResponseInputStream<>(
                GetObjectResponse.builder().build(),
                AbortableInputStream.create(new ByteArrayInputStream(conteudo))
        );
        when(s3Client.getObject(any(GetObjectRequest.class))).thenReturn(responseStream);

        Path baixado = storage.carregar(uri);
        assertEquals("Catalogo oficial S3", Files.readString(baixado));

        storage.excluir(uri);
        verify(s3Client).deleteObject(any(DeleteObjectRequest.class));
    }
}
