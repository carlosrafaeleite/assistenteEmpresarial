package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.AnaliseSentimentoDTO;
import com.assistente.empresarial.dto.ChatRequestDTO;
import com.assistente.empresarial.dto.ChatResponseDTO;
import com.assistente.empresarial.dto.LeadQualificadoDTO;
import com.assistente.empresarial.dto.TicketSuporteDTO;
import com.assistente.empresarial.enuns.LlmProvider;
import com.assistente.empresarial.model.Conversa;
import com.assistente.empresarial.model.Mensagem;
import com.assistente.empresarial.repository.EmpresaRepository;
import com.assistente.empresarial.repository.VectorStoreRepository;
import com.assistente.empresarial.security.SaasOwnerAuthorizationService;
import com.assistente.empresarial.service.ChatService;
import com.assistente.empresarial.service.StructuredOutputService;
import com.assistente.empresarial.service.llm.LlmRouterService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;
    private final EmpresaRepository empresaRepository;
    private final LlmRouterService llmRouterService;
    private final VectorStoreRepository vectorStoreRepository;
    private final StructuredOutputService structuredOutputService;
    private final SaasOwnerAuthorizationService saasOwnerAuthorizationService;

    @Autowired
    public ChatController(ChatService chatService,
                          EmpresaRepository empresaRepository,
                          LlmRouterService llmRouterService,
                          VectorStoreRepository vectorStoreRepository,
                          StructuredOutputService structuredOutputService,
                          SaasOwnerAuthorizationService saasOwnerAuthorizationService) {
        this.chatService = chatService;
        this.empresaRepository = empresaRepository;
        this.llmRouterService = llmRouterService;
        this.vectorStoreRepository = vectorStoreRepository;
        this.structuredOutputService = structuredOutputService;
        this.saasOwnerAuthorizationService = saasOwnerAuthorizationService;
    }

    @GetMapping("/llm/status")
    public ResponseEntity<Map<String, Object>> obterStatusLlm() {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        return ResponseEntity.ok(llmRouterService.getStatus());
    }

    @PostMapping("/llm/provedor")
    public ResponseEntity<Map<String, Object>> alterarProvedorLlm(@RequestParam String provedor) {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        llmRouterService.setActiveProvider(LlmProvider.fromString(provedor));
        return ResponseEntity.ok(llmRouterService.getStatus());
    }

    @GetMapping("/vetores/status")
    public ResponseEntity<Map<String, Object>> obterStatusBancoVetorial() {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        return ResponseEntity.ok(vectorStoreRepository.getHealthAndStats());
    }

    @PostMapping("/mensagem")
    public ResponseEntity<ChatResponseDTO> enviarMensagemInterna(@Valid @RequestBody ChatRequestDTO request) {
        ChatResponseDTO response = chatService.responderInterno(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/structured/lead")
    public ResponseEntity<LeadQualificadoDTO> extrairLead(@RequestBody Map<String, String> payload) {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        String texto = payload != null ? payload.getOrDefault("texto", "") : "";
        return ResponseEntity.ok(structuredOutputService.qualificarLead(texto));
    }

    @PostMapping("/structured/sentimento")
    public ResponseEntity<AnaliseSentimentoDTO> analisarSentimento(@RequestBody Map<String, String> payload) {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        String texto = payload != null ? payload.getOrDefault("texto", "") : "";
        return ResponseEntity.ok(structuredOutputService.analisarSentimento(texto));
    }

    @PostMapping("/structured/ticket")
    public ResponseEntity<TicketSuporteDTO> classificarTicket(@RequestBody Map<String, String> payload) {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        String texto = payload != null ? payload.getOrDefault("texto", "") : "";
        return ResponseEntity.ok(structuredOutputService.classificarTicket(texto));
    }

    @GetMapping("/conversas")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public ResponseEntity<List<Conversa>> listarConversas() {
        return ResponseEntity.ok(chatService.listarConversasEmpresa());
    }

    @GetMapping("/conversas/{id}/mensagens")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public ResponseEntity<List<Mensagem>> listarMensagens(@PathVariable UUID id) {
        return ResponseEntity.ok(chatService.listarMensagensConversa(id));
    }

    // =========================================================================
    // Endpoints do Painel de Transbordo Humano em Tempo Real (SSE)
    // =========================================================================

    @GetMapping(value = "/transbordo/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public SseEmitter streamTransbordoPainel() {
        return chatService.conectarPainelTransbordoEmpresa();
    }

    @GetMapping("/transbordo/fila")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public ResponseEntity<List<Conversa>> listarFilaTransbordo() {
        return ResponseEntity.ok(chatService.listarFilaTransbordoHumano());
    }

    @PostMapping("/conversas/{id}/assumir")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public ResponseEntity<Conversa> assumirAtendimentoHumano(@PathVariable UUID id) {
        return ResponseEntity.ok(chatService.assumirAtendimentoHumano(id));
    }

    @PostMapping("/conversas/{id}/responder-humano")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public ResponseEntity<Mensagem> responderAtendenteHumano(
            @PathVariable UUID id,
            @RequestBody Map<String, String> payload) {
        String mensagem = payload != null ? payload.get("mensagem") : "";
        return ResponseEntity.ok(chatService.responderComoAtendenteHumano(id, mensagem));
    }

    @PostMapping("/conversas/{id}/encerrar-humano")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_ATENDIMENTO_HUMANO')")
    public ResponseEntity<Conversa> encerrarAtendimentoHumano(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "false") boolean devolverParaBot) {
        return ResponseEntity.ok(chatService.encerrarAtendimentoHumano(id, devolverParaBot));
    }

    @GetMapping("/widget/{empresaSlug}")
    public ResponseEntity<?> obterDadosWidget(@PathVariable String empresaSlug) {
        return empresaRepository.findBySlug(empresaSlug)
                .map(empresa -> {
                    Map<String, Object> widgetData = new HashMap<>();
                    widgetData.put("empresaNome", empresa.getNome());
                    widgetData.put("razaoSocial", empresa.getRazaoSocial());
                    widgetData.put("corPrimaria", "#0d9488");
                    widgetData.put("nomeBot", empresa.getNomeBot());
                    return ResponseEntity.ok(widgetData);
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
