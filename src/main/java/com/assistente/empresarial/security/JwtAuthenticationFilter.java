package com.assistente.empresarial.security;

import com.assistente.empresarial.model.Usuario;
import com.assistente.empresarial.repository.UsuarioRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtService jwtService;
    private final UsuarioRepository usuarioRepository;
    private final PermissaoAcessoService permissaoAcessoService;

    @Autowired
    public JwtAuthenticationFilter(JwtService jwtService,
                                   @Autowired(required = false) UsuarioRepository usuarioRepository,
                                   @Autowired(required = false) PermissaoAcessoService permissaoAcessoService) {
        this.jwtService = jwtService;
        this.usuarioRepository = usuarioRepository;
        this.permissaoAcessoService = permissaoAcessoService != null
                ? permissaoAcessoService
                : new PermissaoAcessoService(usuarioRepository);
    }

    public JwtAuthenticationFilter(JwtService jwtService) {
        this(jwtService, null, null);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null || path.isEmpty()) {
            path = request.getRequestURI();
        }
        if (path == null) {
            return false;
        }
        return path.startsWith("/api/auth/")
                || path.equals("/api/empresas/registrar")
                || path.startsWith("/api/publico/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String jwt = authHeader.substring(7).trim();
        if (jwt.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            final String userEmail = jwtService.extrairEmail(jwt);

            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                if (jwtService.isTokenValido(jwt, userEmail)) {
                    String empresaId = jwtService.extrairEmpresaId(jwt);
                    if (empresaId != null && !empresaId.isBlank()) {
                        TenantContext.setTenantId(UUID.fromString(empresaId));
                    }

                    List<GrantedAuthority> authorities;
                    if (usuarioRepository != null) {
                        Optional<Usuario> usuarioOpt = usuarioRepository.findByEmailIgnoreCase(userEmail.trim());
                        if (usuarioOpt.isEmpty()) {
                            usuarioOpt = usuarioRepository.findByEmail(userEmail.trim());
                        }
                        if (usuarioOpt.isPresent()) {
                            Usuario usuario = usuarioOpt.get();
                            if (!usuario.isStatus()) {
                                SecurityContextHolder.clearContext();
                                TenantContext.clear();
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                                response.setContentType("application/json;charset=UTF-8");
                                response.getWriter().write("{\"status\":401,\"error\":\"Não Autorizado\",\"message\":\"Usuário inativo ou acesso revogado.\"}");
                                return;
                            }
                            authorities = permissaoAcessoService.resolverAuthorities(usuario);
                        } else {
                            authorities = resolverAuthoritiesFallback(jwt);
                        }
                    } else {
                        authorities = resolverAuthoritiesFallback(jwt);
                    }

                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            userEmail, null, authorities
                    );
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }

            filterChain.doFilter(request, response);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Token JWT inválido ou expirado na rota {}: {}", request.getRequestURI(), ex.getMessage());
            SecurityContextHolder.clearContext();
            TenantContext.clear();
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":401,\"error\":\"Não Autorizado\",\"message\":\"Token de autenticação inválido ou expirado.\"}");
        } finally {
            TenantContext.clear();
        }
    }

    private List<GrantedAuthority> resolverAuthoritiesFallback(String jwt) {
        String perfil = jwtService.extrairPerfil(jwt);
        return (perfil != null && !perfil.trim().isEmpty())
                ? List.of(new SimpleGrantedAuthority("ROLE_" + perfil.trim().toUpperCase()))
                : Collections.emptyList();
    }
}
