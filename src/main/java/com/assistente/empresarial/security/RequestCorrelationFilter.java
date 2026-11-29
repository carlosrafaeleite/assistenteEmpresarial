package com.assistente.empresarial.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Filtro de correlação de requisições para Observabilidade em Produção:
 * - Propaga ou gera X-Request-Id único por requisição.
 * - Injeta requestId e tenantId no MDC do SLF4J para rastreamento em logs centralizados.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestCorrelationFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String incomingId = request.getHeader(REQUEST_ID_HEADER);
        String requestId = (incomingId != null && !incomingId.isBlank() && incomingId.length() <= 64)
                ? incomingId.replaceAll("[^a-zA-Z0-9._-]", "")
                : UUID.randomUUID().toString();

        MDC.put("requestId", requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.clear();
        }
    }
}
