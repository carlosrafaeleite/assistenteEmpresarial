package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.AssistenteRequestDTO;
import com.assistente.empresarial.dto.AssistenteResponseDTO;
import com.assistente.empresarial.dto.AssistenteSenhaDTO;
import com.assistente.empresarial.enuns.ModoIdentificacaoChat;
import com.assistente.empresarial.service.AssistenteService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/assistentes")
public class AssistenteController {

    private final AssistenteService assistenteService;

    public AssistenteController(AssistenteService assistenteService) {
        this.assistenteService = assistenteService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AssistenteResponseDTO> criar(@Valid @RequestBody AssistenteRequestDTO request) {
        AssistenteResponseDTO response = assistenteService.criar(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<AssistenteResponseDTO>> listar() {
        return ResponseEntity.ok(assistenteService.listarTodos());
    }

    @GetMapping("/{id}")
    public ResponseEntity<AssistenteResponseDTO> buscarPorId(@PathVariable UUID id) {
        return ResponseEntity.ok(assistenteService.buscarPorId(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> atualizar(@PathVariable UUID id, @Valid @RequestBody AssistenteRequestDTO request) {
        return ResponseEntity.ok(assistenteService.atualizar(id, request));
    }

    @PatchMapping("/{id}/senha")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<Void> alterarSenha(@PathVariable UUID id, @RequestBody AssistenteSenhaDTO request) {
        assistenteService.alterarSenha(id, request != null ? request.getSenha() : null);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/identificacao")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> alterarModoIdentificacao(
            @PathVariable UUID id,
            @RequestBody Map<String, String> body) {
        String modoStr = body != null ? body.get("modoIdentificacao") : null;
        return ResponseEntity.ok(
                assistenteService.alterarModoIdentificacao(id, ModoIdentificacaoChat.fromString(modoStr))
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> excluir(@PathVariable UUID id) {
        assistenteService.excluir(id);
        return ResponseEntity.noContent().build();
    }

    // =========================================================================
    // Canais & Transbordo Individuais por Assistente (Prevalecem sobre a Empresa)
    // =========================================================================

    @PatchMapping("/{id}/whatsapp")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> atualizarWhatsapp(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body) {
        String numero = body != null && body.get("whatsappTransbordo") != null
                ? String.valueOf(body.get("whatsappTransbordo"))
                : null;
        Boolean ativo = null;
        if (body != null && body.containsKey("whatsappAtivo") && body.get("whatsappAtivo") != null) {
            Object rawAtivo = body.get("whatsappAtivo");
            ativo = rawAtivo instanceof Boolean ? (Boolean) rawAtivo : Boolean.parseBoolean(String.valueOf(rawAtivo));
        }
        boolean limpar = body != null && Boolean.TRUE.equals(body.get("limparNumero"));
        return ResponseEntity.ok(assistenteService.atualizarConfiguracaoWhatsapp(id, numero, ativo, limpar));
    }

    @PatchMapping("/{id}/telegram")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> atualizarTelegram(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body) {
        String botToken = body != null && body.get("telegramBotToken") != null
                ? String.valueOf(body.get("telegramBotToken"))
                : null;
        String chatId = body != null && body.get("telegramChatId") != null
                ? String.valueOf(body.get("telegramChatId"))
                : null;
        Boolean ativo = null;
        if (body != null && body.containsKey("telegramAtivo") && body.get("telegramAtivo") != null) {
            Object rawAtivo = body.get("telegramAtivo");
            ativo = rawAtivo instanceof Boolean ? (Boolean) rawAtivo : Boolean.parseBoolean(String.valueOf(rawAtivo));
        }
        boolean limpar = body != null && Boolean.TRUE.equals(body.get("limparCredenciais"));
        return ResponseEntity.ok(assistenteService.atualizarConfiguracaoTelegram(id, botToken, chatId, ativo, limpar));
    }

    @PostMapping("/{id}/telegram/testar")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<Map<String, Object>> testarTelegram(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body) {
        String botToken = body != null ? body.get("telegramBotToken") : null;
        String chatId = body != null ? body.get("telegramChatId") : null;
        var resultado = assistenteService.testarTelegram(id, botToken, chatId);
        return ResponseEntity.ok(Map.of(
                "sucesso", resultado.sucesso(),
                "statusCode", resultado.statusCode(),
                "detalhe", resultado.detalhe(),
                "mensagem", resultado.sucesso()
                        ? "Alerta de teste enviado com sucesso! Confira seu Telegram."
                        : "Não foi possível enviar o alerta no Telegram: " + resultado.detalhe()
        ));
    }

    @PostMapping("/{id}/telegram/detectar-chats")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<Map<String, Object>> detectarChatsTelegram(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body) {
        String botToken = body != null ? body.get("telegramBotToken") : null;
        var chats = assistenteService.detectarChatsTelegram(id, botToken);
        return ResponseEntity.ok(Map.of(
                "chats", chats,
                "mensagem", chats.isEmpty()
                        ? "Nenhum chat recente encontrado. Abra seu bot no Telegram, envie /start e tente novamente."
                        : chats.size() + " chat(s) encontrado(s)!"
        ));
    }

    @PatchMapping("/{id}/chatwoot")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> atualizarChatwoot(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body) {
        String url = body != null && body.get("chatwootUrl") != null ? String.valueOf(body.get("chatwootUrl")) : null;
        String accountId = body != null && body.get("chatwootAccountId") != null ? String.valueOf(body.get("chatwootAccountId")) : null;
        String inboxId = body != null && body.containsKey("chatwootInboxId")
                ? (body.get("chatwootInboxId") != null ? String.valueOf(body.get("chatwootInboxId")) : "")
                : null;
        String apiToken = body != null && body.get("chatwootApiToken") != null ? String.valueOf(body.get("chatwootApiToken")) : null;
        String teamId = body != null && body.containsKey("chatwootTeamId")
                ? (body.get("chatwootTeamId") != null ? String.valueOf(body.get("chatwootTeamId")) : "")
                : null;
        Boolean ativo = null;
        if (body != null && body.containsKey("chatwootAtivo") && body.get("chatwootAtivo") != null) {
            Object rawAtivo = body.get("chatwootAtivo");
            ativo = rawAtivo instanceof Boolean ? (Boolean) rawAtivo : Boolean.parseBoolean(String.valueOf(rawAtivo));
        }
        boolean limpar = body != null && Boolean.TRUE.equals(body.get("limparCredenciais"));
        boolean regenerarSecret = body != null && Boolean.TRUE.equals(body.get("regenerarWebhookSecret"));

        return ResponseEntity.ok(assistenteService.atualizarConfiguracaoChatwoot(
                id, url, accountId, inboxId, apiToken, teamId, ativo, limpar, regenerarSecret));
    }

    @PostMapping("/{id}/chatwoot/testar")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<Map<String, Object>> testarChatwoot(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body) {
        String url = body != null ? body.get("chatwootUrl") : null;
        String accountId = body != null ? body.get("chatwootAccountId") : null;
        String apiToken = body != null ? body.get("chatwootApiToken") : null;
        var resultado = assistenteService.testarChatwoot(id, url, accountId, apiToken);
        return ResponseEntity.ok(Map.of(
                "sucesso", resultado.sucesso(),
                "statusCode", resultado.statusCode(),
                "detalhe", resultado.detalhe(),
                "inboxes", resultado.inboxes(),
                "teams", resultado.teams(),
                "mensagem", resultado.sucesso()
                        ? "✅ Conexão com o Chatwoot validada! " + resultado.detalhe()
                        : "Não foi possível conectar ao Chatwoot: " + resultado.detalhe()
        ));
    }

    // =========================================================================
    // Canais Independentes do Assistente: Widget no Site & IA Direto no WhatsApp
    // =========================================================================

    @PatchMapping("/{id}/canais/widget")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> atualizarCanalWidget(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body) {
        Boolean widgetAtivo = null;
        if (body != null && body.containsKey("widgetAtivo") && body.get("widgetAtivo") != null) {
            Object raw = body.get("widgetAtivo");
            widgetAtivo = raw instanceof Boolean ? (Boolean) raw : Boolean.parseBoolean(String.valueOf(raw));
        }
        String corPrimaria = body != null && body.get("corPrimaria") != null ? String.valueOf(body.get("corPrimaria")) : null;
        String corSecundaria = body != null && body.get("corSecundaria") != null ? String.valueOf(body.get("corSecundaria")) : null;
        String avatarUrl = body != null && body.containsKey("avatarUrl")
                ? (body.get("avatarUrl") != null ? String.valueOf(body.get("avatarUrl")) : "")
                : null;
        String mensagemBoasVindas = body != null && body.containsKey("mensagemBoasVindas")
                ? (body.get("mensagemBoasVindas") != null ? String.valueOf(body.get("mensagemBoasVindas")) : "")
                : null;
        ModoIdentificacaoChat modo = null;
        if (body != null && body.get("modoIdentificacao") != null) {
            modo = ModoIdentificacaoChat.fromString(String.valueOf(body.get("modoIdentificacao")));
        }
        return ResponseEntity.ok(assistenteService.atualizarCanalWidget(
                id, widgetAtivo, corPrimaria, corSecundaria, avatarUrl, mensagemBoasVindas, modo));
    }

    @PatchMapping("/{id}/canais/whatsapp-direto")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_CONFIGURAR_ASSISTENTES')")
    public ResponseEntity<AssistenteResponseDTO> atualizarCanalWhatsappDireto(
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body) {
        Boolean ativo = null;
        if (body != null && body.containsKey("whatsappIaDiretaAtivo") && body.get("whatsappIaDiretaAtivo") != null) {
            Object raw = body.get("whatsappIaDiretaAtivo");
            ativo = raw instanceof Boolean ? (Boolean) raw : Boolean.parseBoolean(String.valueOf(raw));
        }
        String mensagemTransbordo = body != null && body.containsKey("whatsappMensagemTransbordo")
                ? (body.get("whatsappMensagemTransbordo") != null ? String.valueOf(body.get("whatsappMensagemTransbordo")) : "")
                : null;
        Integer debounceSegundos = null;
        if (body != null && body.containsKey("whatsappDebounceSegundos") && body.get("whatsappDebounceSegundos") != null) {
            Object raw = body.get("whatsappDebounceSegundos");
            debounceSegundos = raw instanceof Number ? ((Number) raw).intValue() : Integer.parseInt(String.valueOf(raw).trim());
        }
        String transbordoTeamId = body != null && body.containsKey("whatsappTransbordoTeamId")
                ? (body.get("whatsappTransbordoTeamId") != null ? String.valueOf(body.get("whatsappTransbordoTeamId")) : "")
                : null;
        String chatwootInboxId = body != null && body.containsKey("chatwootInboxId")
                ? (body.get("chatwootInboxId") != null ? String.valueOf(body.get("chatwootInboxId")) : "")
                : null;
        boolean substituir = body != null && Boolean.TRUE.equals(body.get("substituirAssistenteConflitante"));

        return ResponseEntity.ok(assistenteService.atualizarCanalWhatsappDireto(
                id, ativo, mensagemTransbordo, debounceSegundos, transbordoTeamId, chatwootInboxId, substituir));
    }
}