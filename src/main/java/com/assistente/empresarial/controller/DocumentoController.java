package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.DocumentoResponseDTO;
import com.assistente.empresarial.security.PermissaoAcessoService;
import com.assistente.empresarial.service.DocumentoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documentos")
public class DocumentoController {

    private final DocumentoService documentoService;
    private final PermissaoAcessoService permissaoAcessoService;

    @Autowired
    public DocumentoController(DocumentoService documentoService,
                               @Autowired(required = false) PermissaoAcessoService permissaoAcessoService) {
        this.documentoService = documentoService;
        this.permissaoAcessoService = permissaoAcessoService;
    }

    public DocumentoController(DocumentoService documentoService) {
        this(documentoService, null);
    }

    @PostMapping(value = "/upload/{assistenteId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_DOCUMENTOS')")
    public ResponseEntity<DocumentoResponseDTO> uploadDocumento(
            @PathVariable("assistenteId") UUID assistenteId,
            @RequestParam("file") MultipartFile file) {
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirAcessoAssistente(assistenteId);
        }
        DocumentoResponseDTO response = documentoService.fazerUploadEProcessar(file, assistenteId);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<DocumentoResponseDTO>> listarDocumentos() {
        List<DocumentoResponseDTO> documentos = documentoService.listarPorEmpresa();
        if (permissaoAcessoService != null) {
            documentos = documentos.stream()
                    .filter(d -> d.getAssistenteId() == null || permissaoAcessoService.podeAcessarAssistente(d.getAssistenteId()))
                    .toList();
        }
        return ResponseEntity.ok(documentos);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_DOCUMENTOS')")
    public ResponseEntity<Void> excluirDocumento(@PathVariable UUID id) {
        documentoService.excluir(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/assistente/{assistenteId}")
    public ResponseEntity<List<DocumentoResponseDTO>> listarPorAssistente(@PathVariable("assistenteId") UUID assistenteId) {
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirAcessoAssistente(assistenteId);
        }
        List<DocumentoResponseDTO> documentos = documentoService.listarPorAssistente(assistenteId);
        return ResponseEntity.ok(documentos);
    }
}
