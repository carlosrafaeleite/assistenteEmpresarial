package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.LoginRequestDTO;
import com.assistente.empresarial.dto.LoginResponseDTO;
import com.assistente.empresarial.dto.UsuarioResponseDTO;
import com.assistente.empresarial.model.Usuario;
import com.assistente.empresarial.security.JwtService;
import com.assistente.empresarial.service.AuthService;
import com.assistente.empresarial.service.RateLimitService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final JwtService jwtService;
    private final RateLimitService rateLimitService;

    @Value("${app.security.trust-proxy-headers:false}")
    private boolean trustProxyHeaders = false;

    @Autowired
    public AuthController(AuthService authService,
                          JwtService jwtService,
                          @Autowired(required = false) RateLimitService rateLimitService) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.rateLimitService = rateLimitService != null ? rateLimitService : new RateLimitService();
    }

    public AuthController(AuthService authService, JwtService jwtService) {
        this(authService, jwtService, new RateLimitService());
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginRequestDTO request,
                                                  HttpServletRequest httpRequest) {
        String ip = extrairIpCliente(httpRequest);
        String emailKey = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";
        rateLimitService.verificarLimiteLogin("ip:" + ip);
        if (!emailKey.isEmpty()) {
            rateLimitService.verificarLimiteLogin("email:" + emailKey);
        }

        Usuario usuario = authService.validarCredenciais(request.getEmail(), request.getSenha());
        String token = jwtService.gerarToken(usuario);
        String refreshToken = authService.emitirRefreshToken(usuario);
        UsuarioResponseDTO usuarioDTO = authService.converterParaDTO(usuario);

        return ResponseEntity.ok(new LoginResponseDTO(token, refreshToken, usuarioDTO));
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponseDTO> refresh(@RequestBody Map<String, String> payload,
                                                    HttpServletRequest httpRequest) {
        rateLimitService.verificarLimiteLogin("refresh:" + extrairIpCliente(httpRequest));
        String refreshToken = payload != null ? payload.get("refreshToken") : null;
        AuthService.RefreshRotationResult rotated = authService.rotacionarRefreshToken(refreshToken);

        String novoAccessToken = jwtService.gerarToken(rotated.usuario());
        UsuarioResponseDTO usuarioDTO = authService.converterParaDTO(rotated.usuario());
        return ResponseEntity.ok(new LoginResponseDTO(novoAccessToken, rotated.refreshToken(), usuarioDTO));
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(@RequestBody(required = false) Map<String, String> payload) {
        String refreshToken = payload != null ? payload.get("refreshToken") : null;
        authService.revogarRefreshToken(refreshToken);
        return ResponseEntity.ok(Map.of("mensagem", "Sessão encerrada com sucesso."));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(@RequestBody Map<String, String> payload,
                                                              HttpServletRequest httpRequest) {
        rateLimitService.verificarLimiteLogin("forgot:" + extrairIpCliente(httpRequest));
        String email = payload != null ? payload.get("email") : null;
        authService.solicitarRecuperacaoSenha(email);
        // Resposta sempre genérica para não expor quais e-mails estão cadastrados
        return ResponseEntity.ok(Map.of(
                "mensagem", "Se o e-mail estiver cadastrado, você receberá as instruções para redefinir sua senha."
        ));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@RequestBody Map<String, String> payload,
                                                             HttpServletRequest httpRequest) {
        rateLimitService.verificarLimiteLogin("reset:" + extrairIpCliente(httpRequest));
        String token = payload != null ? payload.get("token") : null;
        String novaSenha = payload != null ? payload.get("novaSenha") : null;
        authService.redefinirSenha(token, novaSenha);
        return ResponseEntity.ok(Map.of("mensagem", "Senha redefinida com sucesso. Faça login com a nova senha."));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Map<String, String>> verifyEmail(@RequestBody Map<String, String> payload) {
        String token = payload != null ? payload.get("token") : null;
        authService.verificarEmail(token);
        return ResponseEntity.ok(Map.of("mensagem", "E-mail verificado com sucesso."));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Map<String, String>> resendVerification(@RequestBody Map<String, String> payload,
                                                                  HttpServletRequest httpRequest) {
        rateLimitService.verificarLimiteLogin("verify:" + extrairIpCliente(httpRequest));
        String email = payload != null ? payload.get("email") : null;
        authService.reenviarVerificacaoEmail(email);
        return ResponseEntity.ok(Map.of(
                "mensagem", "Se a conta existir e aguardar verificação, um novo link foi enviado."
        ));
    }

    private String extrairIpCliente(HttpServletRequest request) {
        if (request == null) return "unknown";
        if (trustProxyHeaders) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                return xff.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
