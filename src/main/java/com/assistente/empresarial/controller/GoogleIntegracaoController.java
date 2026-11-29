package com.assistente.empresarial.controller;

import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.security.TenantContext;
import com.assistente.empresarial.service.GoogleCalendarService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/integracoes/google")
public class GoogleIntegracaoController {

    private final GoogleCalendarService googleCalendarService;

    public GoogleIntegracaoController(GoogleCalendarService googleCalendarService) {
        this.googleCalendarService = googleCalendarService;
    }

    @GetMapping("/auth-url")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, String>> gerarAuthUrl(@RequestParam UUID assistenteId) {
        UUID empresaId = TenantContext.getTenantId();
        if (empresaId == null) {
            throw new BusinessException("Contexto de empresa não identificado.");
        }
        String authUrl = googleCalendarService.gerarAuthUrl(assistenteId, empresaId);
        return ResponseEntity.ok(Map.of("authUrl", authUrl));
    }

    @GetMapping("/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error) {
        String redirectUrl = googleCalendarService.processarCallback(code, state, error);
        HttpHeaders headers = new HttpHeaders();
        headers.setLocation(URI.create(redirectUrl));
        return new ResponseEntity<>(headers, HttpStatus.FOUND);
    }
}
