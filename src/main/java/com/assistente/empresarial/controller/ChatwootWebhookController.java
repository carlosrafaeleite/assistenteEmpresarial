package com.assistente.empresarial.controller;

import com.assistente.empresarial.service.ChatwootAgentBotService;
import com.assistente.empresarial.service.ChatwootIntegrationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Endpoints públicos de Webhook e Agent Bot do Chatwoot (multi-tenant por empresaSlug + token secreto).
 * - Fluxo Widget -> WhatsApp: publica histórico do widget como Nota Privada ao identificar #Protocolo.
 * - Fluxo IA Direto no WhatsApp (Agent Bot): responde mensagens em conversas "pending" usando a IA
 *   e transfere automaticamente para humano (pending -> open + Nota Privada + equipe) quando solicitado.
 */
@RestController
@RequestMapping("/api/webhooks/chatwoot")
public class ChatwootWebhookController {

    private static final Logger log = LoggerFactory.getLogger(ChatwootWebhookController.class);

    private final ChatwootIntegrationService chatwootIntegrationService;
    private final ChatwootAgentBotService chatwootAgentBotService;

    @Autowired
    public ChatwootWebhookController(ChatwootIntegrationService chatwootIntegrationService,
                                     @Autowired(required = false) ChatwootAgentBotService chatwootAgentBotService) {
        this.chatwootIntegrationService = chatwootIntegrationService;
        this.chatwootAgentBotService = chatwootAgentBotService;
    }

    public ChatwootWebhookController(ChatwootIntegrationService chatwootIntegrationService) {
        this(chatwootIntegrationService, null);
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

            // Se não era protocolo do widget e há assistente com IA Direta ativa para esta Inbox, delega ao Agent Bot
            if (chatwootAgentBotService != null && !res.processado() && "SEM_PROTOCOLO".equals(res.acao())) {
                ChatwootIntegrationService.ChatwootWebhookResult botRes =
                        chatwootAgentBotService.processarEventoEmpresa(empresaSlug, token, payload);
                if (botRes.processado() || !"NENHUM_ASSISTENTE_WHATSAPP_ATIVO".equals(botRes.acao())) {
                    res = botRes;
                }
            }

            return ResponseEntity.ok(montarResposta(res));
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

            if (chatwootAgentBotService != null && !res.processado() && "SEM_PROTOCOLO".equals(res.acao())) {
                ChatwootIntegrationService.ChatwootWebhookResult botRes =
                        chatwootAgentBotService.processarEventoAssistente(empresaSlug, assistenteSlug, token, payload);
                if (botRes.processado() || !"IA_WHATSAPP_INATIVA".equals(botRes.acao())) {
                    res = botRes;
                }
            }

            return ResponseEntity.ok(montarResposta(res));
        } catch (SecurityException e) {
            log.warn("Webhook Chatwoot recusado (token inválido) para empresaSlug={} assistenteSlug={}", empresaSlug, assistenteSlug);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Token de webhook inválido."));
        }
    }

    /**
     * Endpoint dedicado para configurar no Chatwoot como Agent Bot (IA Direto no WhatsApp).
     */
    @PostMapping("/bot/{empresaSlug}/{assistenteSlug}")
    public ResponseEntity<Map<String, Object>> receberAgentBotAssistente(
            @PathVariable String empresaSlug,
            @PathVariable String assistenteSlug,
            @RequestParam(value = "token", required = false) String queryToken,
            @RequestHeader(value = "X-Chatwoot-Token", required = false) String headerToken,
            @RequestBody String payload) {

        if (chatwootAgentBotService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("erro", "Serviço de Agent Bot indisponível."));
        }

        String token = (headerToken != null && !headerToken.isBlank()) ? headerToken : queryToken;

        try {
            ChatwootIntegrationService.ChatwootWebhookResult res =
                    chatwootAgentBotService.processarEventoAssistente(empresaSlug, assistenteSlug, token, payload);
            return ResponseEntity.ok(montarResposta(res));
        } catch (SecurityException e) {
            log.warn("Agent Bot Chatwoot recusado (token inválido) para empresaSlug={} assistenteSlug={}", empresaSlug, assistenteSlug);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("erro", "Token do Agent Bot inválido."));
        }
    }

    private Map<String, Object> montarResposta(ChatwootIntegrationService.ChatwootWebhookResult res) {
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
        return body;
    }
}
