package com.assistente.empresarial.controller;

import com.assistente.empresarial.service.ChatwootIntegrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Endpoint público de Webhook do Chatwoot (multi-tenant por empresaSlug + token secreto).
 * Recebe eventos de novas mensagens no WhatsApp Cloud API (para publicar o histórico completo
 * do widget como Nota Privada no Chatwoot) e mudanças de status (para sincronizar encerramento).
 */
@RestController
@RequestMapping("/api/webhooks/chatwoot")
public class ChatwootWebhookController {

    private static final Logger log = LoggerFactory.getLogger(ChatwootWebhookController.class);

    private final ChatwootIntegrationService chatwootIntegrationService;

    public ChatwootWebhookController(ChatwootIntegrationService chatwootIntegrationService) {
        this.chatwootIntegrationService = chatwootIntegrationService;
    }

    @PostMapping("/{empresaSlug}")
    public ResponseEntity<Map<String, Object>> receberWebhook(
            @PathVariable String empresaSlug,
            @RequestParam(value = "token", required = false) String queryToken,
            @RequestHeader(value = "X-Chatwoot-Token", required = false) String headerToken,
            @RequestBody String payload) {

        String token = (headerToken != null && !headerToken.isBlank()) ? headerToken : queryToken;

        try {
            ChatwootIntegrationService.ChatwootWebhookResult res =
                    chatwootIntegrationService.processarWebhook(empresaSlug, token, payload);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("processado", res.processado());
            body.put("acao", res.acao());
            body.put("detalhe", res.detalhe());
            if (res.conversaId() != null) {
                body.put("conversaId", res.conversaId());
            }
            if (res.chatwootConversationId() != null) {
                body.put("chatwootConversationId", res.chatwootConversationId());
            }
            body.put("notasEnviadas", res.notasEnviadas());
            return ResponseEntity.ok(body);
        } catch (SecurityException e) {
            log.warn("Webhook Chatwoot recusado (token inválido) para empresaSlug={}", empresaSlug);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Token de webhook inválido."));
        }
    }

    @PostMapping("/{empresaSlug}/assistente/{assistenteSlug}")
    public ResponseEntity<Map<String, Object>> receberWebhookAssistente(
            @PathVariable String empresaSlug,
            @PathVariable String assistenteSlug,
            @RequestParam(value = "token", required = false) String queryToken,
            @RequestHeader(value = "X-Chatwoot-Token", required = false) String headerToken,
            @RequestBody String payload) {

        String token = (headerToken != null && !headerToken.isBlank()) ? headerToken : queryToken;

        try {
            ChatwootIntegrationService.ChatwootWebhookResult res =
                    chatwootIntegrationService.processarWebhookAssistente(empresaSlug, assistenteSlug, token, payload);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("processado", res.processado());
            body.put("acao", res.acao());
            body.put("detalhe", res.detalhe());
            if (res.conversaId() != null) {
                body.put("conversaId", res.conversaId());
            }
            if (res.chatwootConversationId() != null) {
                body.put("chatwootConversationId", res.chatwootConversationId());
            }
            body.put("notasEnviadas", res.notasEnviadas());
            return ResponseEntity.ok(body);
        } catch (SecurityException e) {
            log.warn("Webhook Chatwoot recusado (token inválido) para empresaSlug={} assistenteSlug={}", empresaSlug, assistenteSlug);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Token de webhook inválido."));
        }
    }
}
