package com.assistente.empresarial.controller;

import com.assistente.empresarial.model.PedidoPagamento;
import com.assistente.empresarial.service.MercadoPagoBillingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private final MercadoPagoBillingService billingService;

    public BillingController(MercadoPagoBillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/planos")
    public ResponseEntity<List<MercadoPagoBillingService.PacoteComercial>> listarPacotes() {
        return ResponseEntity.ok(billingService.listarCatalogoComercial());
    }

    @PostMapping("/checkout")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PedidoPagamento> criarCheckout(@RequestBody Map<String, String> payload) {
        String codigoPacote = payload != null ? payload.get("codigoPacote") : null;
        PedidoPagamento pedido = billingService.criarCheckout(codigoPacote);
        return ResponseEntity.status(HttpStatus.CREATED).body(pedido);
    }

    @GetMapping("/pedidos")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<PedidoPagamento>> listarMeusPedidos() {
        return ResponseEntity.ok(billingService.listarPedidosEmpresaAtual());
    }

    /**
     * Webhook oficial do Mercado Pago (público, validado via HMAC x-signature + consulta ativa na API MP).
     */
    @PostMapping("/webhook/mercadopago")
    public ResponseEntity<Map<String, Object>> receberWebhookMercadoPago(
            @RequestHeader(value = "x-signature", required = false) String xSignature,
            @RequestHeader(value = "x-request-id", required = false) String xRequestId,
            @RequestParam(value = "data.id", required = false) String dataIdQuery,
            @RequestParam(value = "id", required = false) String idQuery,
            @RequestBody(required = false) Map<String, Object> body) {

        String paymentId = extrairPaymentId(dataIdQuery, idQuery, body);
        Map<String, Object> resultado = billingService.processarNotificacaoPagamento(paymentId, xSignature, xRequestId);
        return ResponseEntity.ok(resultado);
    }

    @SuppressWarnings("unchecked")
    private String extrairPaymentId(String dataIdQuery, String idQuery, Map<String, Object> body) {
        if (dataIdQuery != null && !dataIdQuery.isBlank()) {
            return dataIdQuery.trim();
        }
        if (body != null) {
            Object dataObj = body.get("data");
            if (dataObj instanceof Map<?, ?> dataMap && dataMap.get("id") != null) {
                return String.valueOf(dataMap.get("id")).trim();
            }
            if (body.get("id") != null) {
                return String.valueOf(body.get("id")).trim();
            }
        }
        if (idQuery != null && !idQuery.isBlank()) {
            return idQuery.trim();
        }
        return null;
    }
}
