package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.ObservabilityMetricsDTO;
import com.assistente.empresarial.dto.ObservabilityTimeseriesDTO;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.ChatTrace;
import com.assistente.empresarial.security.SaasOwnerAuthorizationService;
import com.assistente.empresarial.security.TenantContext;
import com.assistente.empresarial.service.AiObservabilityService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/observability")
public class ObservabilityController {

    private final AiObservabilityService observabilityService;
    private final SaasOwnerAuthorizationService saasOwnerAuthorizationService;

    public ObservabilityController(AiObservabilityService observabilityService,
                                   SaasOwnerAuthorizationService saasOwnerAuthorizationService) {
        this.observabilityService = observabilityService;
        this.saasOwnerAuthorizationService = saasOwnerAuthorizationService;
    }

    @GetMapping("/metrics")
    public ResponseEntity<ObservabilityMetricsDTO> getMetrics(
            @RequestParam(value = "empresaId", required = false) UUID empresaIdFiltro) {
        if (saasOwnerAuthorizationService.isCurrentUserSaasOwner()) {
            if (empresaIdFiltro != null) {
                return ResponseEntity.ok(observabilityService.getAggregatedMetricsByEmpresa(empresaIdFiltro));
            }
            return ResponseEntity.ok(observabilityService.getAggregatedMetrics());
        }
        UUID tenantId = exigirTenantAtual();
        return ResponseEntity.ok(observabilityService.getAggregatedMetricsByEmpresa(tenantId));
    }

    @GetMapping("/traces")
    public ResponseEntity<List<ChatTrace>> getRecentTraces(
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(value = "empresaId", required = false) UUID empresaIdFiltro) {
        int safeLimit = Math.min(Math.max(limit, 1), 200);
        if (saasOwnerAuthorizationService.isCurrentUserSaasOwner()) {
            if (empresaIdFiltro != null) {
                return ResponseEntity.ok(observabilityService.getRecentTracesByEmpresa(empresaIdFiltro, safeLimit));
            }
            return ResponseEntity.ok(observabilityService.getRecentTraces(safeLimit));
        }
        UUID tenantId = exigirTenantAtual();
        return ResponseEntity.ok(observabilityService.getRecentTracesByEmpresa(tenantId, safeLimit));
    }

    @GetMapping("/timeseries")
    public ResponseEntity<ObservabilityTimeseriesDTO> getTimeseries(
            @RequestParam(defaultValue = "24h") String range,
            @RequestParam(value = "empresaId", required = false) UUID empresaIdFiltro) {
        if (saasOwnerAuthorizationService.isCurrentUserSaasOwner()) {
            return ResponseEntity.ok(observabilityService.getTimeseries(empresaIdFiltro, range));
        }
        UUID tenantId = exigirTenantAtual();
        return ResponseEntity.ok(observabilityService.getTimeseries(tenantId, range));
    }

    private UUID exigirTenantAtual() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto da empresa não identificado.");
        }
        return tenantId;
    }
}
