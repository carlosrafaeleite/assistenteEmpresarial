package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.CatalogoItemResponseDTO;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import com.assistente.empresarial.service.CatalogoService;
import com.assistente.empresarial.service.RateLimitService;
import com.assistente.empresarial.service.WidgetOriginValidatorService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/publico/catalogo")
public class PublicCatalogoController {

    private final CatalogoService catalogoService;
    private final RateLimitService rateLimitService;
    private final WidgetOriginValidatorService widgetOriginValidatorService;

    @Value("${app.security.trust-proxy-headers:false}")
    private boolean trustProxyHeaders = false;

    @Autowired
    public PublicCatalogoController(CatalogoService catalogoService,
                                    @Autowired(required = false) RateLimitService rateLimitService,
                                    @Autowired(required = false) WidgetOriginValidatorService widgetOriginValidatorService) {
        this.catalogoService = catalogoService;
        this.rateLimitService = rateLimitService != null ? rateLimitService : new RateLimitService();
        this.widgetOriginValidatorService = widgetOriginValidatorService != null
                ? widgetOriginValidatorService
                : new WidgetOriginValidatorService();
    }

    @GetMapping("/imagens/{imagemId}")
    public ResponseEntity<Resource> servirImagemPublica(@PathVariable UUID imagemId) {
        CatalogoService.ImagemArquivoResult img = catalogoService.carregarImagemPublica(imagemId);
        Resource resource = new FileSystemResource(img.path());
        if (!resource.exists()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + img.nomeOriginal().replace("\"", "") + "\"")
                .body(resource);
    }

    @GetMapping("/{empresaSlug}/{assistenteSlug}/itens")
    public ResponseEntity<List<CatalogoItemResponseDTO>> listarCatalogoPublico(
            @PathVariable String empresaSlug,
            @PathVariable String assistenteSlug,
            @RequestParam(required = false) String termo,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) TipoItemCatalogo tipo,
            HttpServletRequest httpRequest) {
        rateLimitService.verificarLimiteEndpointPublico(extrairIpCliente(httpRequest));
        widgetOriginValidatorService.validarOrigemPorSlug(empresaSlug, httpRequest);
        return ResponseEntity.ok(catalogoService.listarPublicoPorSlug(empresaSlug, assistenteSlug, termo, categoria, tipo));
    }

    private String extrairIpCliente(HttpServletRequest request) {
        if (request == null) return "unknown";
        if (trustProxyHeaders) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                return xff.split(",")[0].trim();
            }
            String xRealIp = request.getHeader("X-Real-IP");
            if (xRealIp != null && !xRealIp.isBlank()) {
                return xRealIp.trim();
            }
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
