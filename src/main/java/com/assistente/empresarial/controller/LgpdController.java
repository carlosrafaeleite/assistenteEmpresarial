package com.assistente.empresarial.controller;

import com.assistente.empresarial.model.LgpdSolicitacaoLog;
import com.assistente.empresarial.service.LgpdService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/lgpd")
@PreAuthorize("hasRole('ADMIN')")
public class LgpdController {

    private final LgpdService lgpdService;

    public LgpdController(LgpdService lgpdService) {
        this.lgpdService = lgpdService;
    }

    @GetMapping("/titular/exportar")
    public ResponseEntity<Map<String, Object>> exportarDadosTitular(
            @RequestParam(value = "email", required = false) String email,
            @RequestParam(value = "identificador", required = false) String identificador) {
        return ResponseEntity.ok(lgpdService.exportarDadosTitular(email, identificador));
    }

    @DeleteMapping("/titular/esquecimento")
    public ResponseEntity<Map<String, Object>> esquecerTitular(
            @RequestParam(value = "email", required = false) String email,
            @RequestParam(value = "identificador", required = false) String identificador) {
        return ResponseEntity.ok(lgpdService.executarDireitoEsquecimento(email, identificador));
    }

    @PostMapping("/retencao/expurgar")
    public ResponseEntity<Map<String, Object>> expurgarAntigas(
            @RequestParam(value = "dias", defaultValue = "180") int dias) {
        return ResponseEntity.ok(lgpdService.expurgarConversasAntigas(dias));
    }

    @DeleteMapping("/empresa/encerrar-conta")
    public ResponseEntity<Map<String, Object>> encerrarConta(@RequestBody Map<String, String> payload) {
        String confirmacao = payload != null ? payload.get("confirmacao") : null;
        return ResponseEntity.ok(lgpdService.encerrarContaEmpresa(confirmacao));
    }

    @GetMapping("/auditoria")
    public ResponseEntity<List<LgpdSolicitacaoLog>> listarAuditoria() {
        return ResponseEntity.ok(lgpdService.listarAuditoriaEmpresa());
    }
}
