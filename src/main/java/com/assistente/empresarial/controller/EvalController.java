package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.BenchmarkReportDTO;
import com.assistente.empresarial.dto.EvalResultDTO;
import com.assistente.empresarial.security.SaasOwnerAuthorizationService;
import com.assistente.empresarial.service.LlmEvaluationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/evals")
public class EvalController {

    private final LlmEvaluationService evaluationService;
    private final SaasOwnerAuthorizationService saasOwnerAuthorizationService;

    @Autowired
    public EvalController(LlmEvaluationService evaluationService,
                          SaasOwnerAuthorizationService saasOwnerAuthorizationService) {
        this.evaluationService = evaluationService;
        this.saasOwnerAuthorizationService = saasOwnerAuthorizationService;
    }

    @PostMapping("/run-benchmark")
    public ResponseEntity<BenchmarkReportDTO> runBenchmark() {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        BenchmarkReportDTO report = evaluationService.runBenchmarkSuite();
        return ResponseEntity.ok(report);
    }

    @PostMapping("/evaluate")
    public ResponseEntity<EvalResultDTO> evaluateSingle(@RequestBody Map<String, String> payload) {
        saasOwnerAuthorizationService.assertCurrentUserIsSaasOwner();
        String pergunta = payload != null ? payload.getOrDefault("pergunta", "") : "";
        String contexto = payload != null ? payload.getOrDefault("contexto", "") : "";
        String resposta = payload != null ? payload.getOrDefault("resposta", "") : "";

        EvalResultDTO result = evaluationService.evaluate(pergunta, contexto, resposta);
        return ResponseEntity.ok(result);
    }
}
