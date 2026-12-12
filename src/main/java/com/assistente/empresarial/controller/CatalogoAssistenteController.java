package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.DisponibilidadeCatalogo;
import com.assistente.empresarial.enuns.TipoItemCatalogo;
import com.assistente.empresarial.service.AssistenteService;
import com.assistente.empresarial.service.CatalogoService;
import jakarta.validation.Valid;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/assistentes/{assistenteId}/catalogo")
public class CatalogoAssistenteController {

    private final AssistenteService assistenteService;
    private final CatalogoService catalogoService;

    public CatalogoAssistenteController(AssistenteService assistenteService, CatalogoService catalogoService) {
        this.assistenteService = assistenteService;
        this.catalogoService = catalogoService;
    }

    // =========================================================================
    // Ativação / Desativação do Módulo de Catálogo no Assistente
    // =========================================================================

    @PatchMapping("/status")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<AssistenteResponseDTO> atualizarStatusCatalogo(
            @PathVariable UUID assistenteId,
            @RequestBody Map<String, Object> body) {
        Boolean catalogoAtivo = body != null && body.containsKey("catalogoAtivo")
                ? Boolean.valueOf(String.valueOf(body.get("catalogoAtivo")))
                : null;
        return ResponseEntity.ok(assistenteService.atualizarConfigCatalogo(assistenteId, catalogoAtivo));
    }

    // =========================================================================
    // CRUD de Produtos e Serviços
    // =========================================================================

    @GetMapping("/itens")
    public ResponseEntity<List<CatalogoItemResponseDTO>> listarItens(
            @PathVariable UUID assistenteId,
            @RequestParam(required = false) String termo,
            @RequestParam(required = false) String categoria,
            @RequestParam(required = false) TipoItemCatalogo tipo,
            @RequestParam(required = false) DisponibilidadeCatalogo disponibilidade,
            @RequestParam(required = false) Boolean apenasDisponiveis) {
        return ResponseEntity.ok(catalogoService.listarPorAssistente(
                assistenteId, termo, categoria, tipo, disponibilidade, apenasDisponiveis));
    }

    @GetMapping("/itens/{itemId}")
    public ResponseEntity<CatalogoItemResponseDTO> buscarItem(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId) {
        return ResponseEntity.ok(catalogoService.buscarPorId(assistenteId, itemId));
    }

    @PostMapping("/itens")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoItemResponseDTO> criarItem(
            @PathVariable UUID assistenteId,
            @Valid @RequestBody CatalogoItemRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogoService.criar(assistenteId, request));
    }

    @PutMapping("/itens/{itemId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoItemResponseDTO> atualizarItem(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @Valid @RequestBody CatalogoItemRequestDTO request) {
        return ResponseEntity.ok(catalogoService.atualizar(assistenteId, itemId, request));
    }

    @DeleteMapping("/itens/{itemId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<Void> excluirItem(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId) {
        catalogoService.excluir(assistenteId, itemId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/itens/{itemId}/estoque")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoItemResponseDTO> atualizarEstoque(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @RequestBody CatalogoEstoqueRequestDTO request) {
        return ResponseEntity.ok(catalogoService.atualizarEstoque(assistenteId, itemId, request));
    }

    @GetMapping("/categorias")
    public ResponseEntity<List<CatalogoCategoriaResumoDTO>> listarCategorias(@PathVariable UUID assistenteId) {
        return ResponseEntity.ok(catalogoService.listarCategorias(assistenteId));
    }

    // =========================================================================
    // Importação em Lote via CSV e Planilha Modelo
    // =========================================================================

    @GetMapping(value = "/importar/modelo", produces = "text/csv; charset=UTF-8")
    public ResponseEntity<byte[]> baixarModeloCsv(@PathVariable UUID assistenteId) {
        byte[] csv = catalogoService.gerarModeloCsv();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"modelo-catalogo-inteligente.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }

    @PostMapping(value = "/importar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoImportacaoResponseDTO> importarCsv(
            @PathVariable UUID assistenteId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "atualizarExistentesPorSku", defaultValue = "true") boolean atualizarExistentesPorSku) {
        return ResponseEntity.ok(catalogoService.importarCsv(assistenteId, file, atualizarExistentesPorSku));
    }

    // =========================================================================
    // Variações de Produto/Serviço
    // =========================================================================

    @PostMapping("/itens/{itemId}/variacoes")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoVariacaoResponseDTO> adicionarVariacao(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @Valid @RequestBody CatalogoVariacaoRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(catalogoService.adicionarVariacao(assistenteId, itemId, request));
    }

    @PutMapping("/itens/{itemId}/variacoes/{variacaoId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoVariacaoResponseDTO> atualizarVariacao(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @PathVariable UUID variacaoId,
            @Valid @RequestBody CatalogoVariacaoRequestDTO request) {
        return ResponseEntity.ok(catalogoService.atualizarVariacao(assistenteId, itemId, variacaoId, request));
    }

    @DeleteMapping("/itens/{itemId}/variacoes/{variacaoId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<Void> removerVariacao(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @PathVariable UUID variacaoId) {
        catalogoService.removerVariacao(assistenteId, itemId, variacaoId);
        return ResponseEntity.noContent().build();
    }

    // =========================================================================
    // Imagens do Catálogo (Upload de arquivo ou URL externa)
    // =========================================================================

    @PostMapping(value = "/itens/{itemId}/imagens", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoImagemResponseDTO> uploadImagem(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "principal", required = false) Boolean principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(catalogoService.uploadImagem(assistenteId, itemId, file, principal));
    }

    @PostMapping("/itens/{itemId}/imagens/externa")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoImagemResponseDTO> adicionarImagemExterna(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @Valid @RequestBody CatalogoImagemExternaRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(catalogoService.adicionarImagemExterna(assistenteId, itemId, request));
    }

    @PatchMapping("/itens/{itemId}/imagens/{imagemId}/principal")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<CatalogoImagemResponseDTO> definirImagemPrincipal(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @PathVariable UUID imagemId) {
        return ResponseEntity.ok(catalogoService.definirImagemPrincipal(assistenteId, itemId, imagemId));
    }

    @DeleteMapping("/itens/{itemId}/imagens/{imagemId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_CATALOGO')")
    public ResponseEntity<Void> removerImagem(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @PathVariable UUID imagemId) {
        catalogoService.removerImagem(assistenteId, itemId, imagemId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/itens/{itemId}/imagens/{imagemId}/arquivo")
    public ResponseEntity<Resource> visualizarImagemAutenticada(
            @PathVariable UUID assistenteId,
            @PathVariable UUID itemId,
            @PathVariable UUID imagemId) {
        CatalogoService.ImagemArquivoResult img = catalogoService.carregarImagemAutenticada(assistenteId, itemId, imagemId);
        Resource resource = new FileSystemResource(img.path());
        if (!resource.exists()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + img.nomeOriginal().replace("\"", "") + "\"")
                .body(resource);
    }
}
