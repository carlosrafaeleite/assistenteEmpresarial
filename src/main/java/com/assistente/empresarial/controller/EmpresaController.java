package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.EmpresaRegistroRequestDTO;
import com.assistente.empresarial.dto.EmpresaResponseDTO;
import com.assistente.empresarial.dto.EmpresaUpdateRequestDTO;
import com.assistente.empresarial.enuns.PlanoEmpresa;
import com.assistente.empresarial.service.EmpresaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/empresas")
public class EmpresaController {

    private final EmpresaService empresaService;

    public EmpresaController(EmpresaService empresaService) {
        this.empresaService = empresaService;
    }

    @PostMapping("/registrar")
    public ResponseEntity<EmpresaResponseDTO> registrar(@Valid @RequestBody EmpresaRegistroRequestDTO dto) {
        EmpresaResponseDTO response = empresaService.registarNovaEmpresa(dto);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/me")
    public ResponseEntity<EmpresaResponseDTO> obterMeuPerfil() {
        EmpresaResponseDTO response = empresaService.obterMeuPerfil();
        return ResponseEntity.ok(response);
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> atualizarMeuPerfil(@Valid @RequestBody EmpresaUpdateRequestDTO dto) {
        EmpresaResponseDTO response = empresaService.atualizarMeuPerfil(dto);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/me/plano")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> alterarPlano(@RequestParam("plano") String plano) {
        EmpresaResponseDTO response = empresaService.alterarPlano(PlanoEmpresa.fromString(plano));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/me/creditos")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> adicionarCreditos(
            @RequestParam(value = "quantidade", required = false) Long quantidade,
            @RequestBody(required = false) Map<String, Long> body) {
        long tokens = 0L;
        if (quantidade != null) {
            tokens = quantidade;
        } else if (body != null && body.get("tokens") != null) {
            tokens = body.get("tokens");
        } else if (body != null && body.get("quantidade") != null) {
            tokens = body.get("quantidade");
        }
        return ResponseEntity.ok(empresaService.recarregarCreditos(tokens));
    }

    @PatchMapping("/me/dominios")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> atualizarDominiosPermitidos(@RequestBody Map<String, String> body) {
        String dominios = body != null ? body.get("dominiosPermitidos") : null;
        return ResponseEntity.ok(empresaService.atualizarDominiosPermitidos(dominios));
    }

    @PatchMapping("/me/telegram")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> atualizarConfiguracaoTelegram(@RequestBody Map<String, Object> body) {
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

        return ResponseEntity.ok(empresaService.atualizarConfiguracaoTelegram(botToken, chatId, ativo, limpar));
    }

    @PostMapping("/me/telegram/testar")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> testarTelegram(@RequestBody(required = false) Map<String, String> body) {
        String botToken = body != null ? body.get("telegramBotToken") : null;
        String chatId = body != null ? body.get("telegramChatId") : null;
        var resultado = empresaService.testarTelegram(botToken, chatId);
        return ResponseEntity.ok(Map.of(
                "sucesso", resultado.sucesso(),
                "statusCode", resultado.statusCode(),
                "detalhe", resultado.detalhe(),
                "mensagem", resultado.sucesso()
                        ? "Alerta de teste enviado com sucesso! Confira seu Telegram."
                        : "Não foi possível enviar o alerta no Telegram: " + resultado.detalhe()
        ));
    }

    @PostMapping("/me/telegram/detectar-chats")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> detectarChatsTelegram(@RequestBody(required = false) Map<String, String> body) {
        String botToken = body != null ? body.get("telegramBotToken") : null;
        var chats = empresaService.detectarChatsTelegram(botToken);
        return ResponseEntity.ok(Map.of(
                "chats", chats,
                "mensagem", chats.isEmpty()
                        ? "Nenhum chat recente encontrado. Abra seu bot no Telegram, envie /start e tente novamente."
                        : chats.size() + " chat(s) encontrado(s)!"
        ));
    }

    @PatchMapping("/me/whatsapp")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> atualizarConfiguracaoWhatsapp(@RequestBody Map<String, Object> body) {
        String numero = body != null && body.get("whatsappTransbordo") != null
                ? String.valueOf(body.get("whatsappTransbordo"))
                : null;
        Boolean ativo = null;
        if (body != null && body.containsKey("whatsappAtivo") && body.get("whatsappAtivo") != null) {
            Object rawAtivo = body.get("whatsappAtivo");
            ativo = rawAtivo instanceof Boolean ? (Boolean) rawAtivo : Boolean.parseBoolean(String.valueOf(rawAtivo));
        }
        boolean limpar = body != null && Boolean.TRUE.equals(body.get("limparNumero"));

        return ResponseEntity.ok(empresaService.atualizarConfiguracaoWhatsapp(numero, ativo, limpar));
    }

    @PatchMapping("/me/chatwoot")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmpresaResponseDTO> atualizarConfiguracaoChatwoot(@RequestBody Map<String, Object> body) {
        String url = body != null && body.get("chatwootUrl") != null
                ? String.valueOf(body.get("chatwootUrl"))
                : null;
        String accountId = body != null && body.get("chatwootAccountId") != null
                ? String.valueOf(body.get("chatwootAccountId"))
                : null;
        String inboxId = body != null && body.containsKey("chatwootInboxId")
                ? (body.get("chatwootInboxId") != null ? String.valueOf(body.get("chatwootInboxId")) : "")
                : null;
        String apiToken = body != null && body.get("chatwootApiToken") != null
                ? String.valueOf(body.get("chatwootApiToken"))
                : null;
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

        return ResponseEntity.ok(empresaService.atualizarConfiguracaoChatwoot(
                url, accountId, inboxId, apiToken, teamId, ativo, limpar, regenerarSecret));
    }

    @PostMapping("/me/chatwoot/testar")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> testarChatwoot(@RequestBody(required = false) Map<String, String> body) {
        String url = body != null ? body.get("chatwootUrl") : null;
        String accountId = body != null ? body.get("chatwootAccountId") : null;
        String apiToken = body != null ? body.get("chatwootApiToken") : null;

        var resultado = empresaService.testarChatwoot(url, accountId, apiToken);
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
}
