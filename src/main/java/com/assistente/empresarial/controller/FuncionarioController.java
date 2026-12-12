package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.FuncionarioPermissoesRequestDTO;
import com.assistente.empresarial.dto.FuncionarioRequestDTO;
import com.assistente.empresarial.dto.FuncionarioResponseDTO;
import com.assistente.empresarial.service.FuncionarioService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/funcionarios")
@PreAuthorize("hasRole('ADMIN')")
public class FuncionarioController {

    @Autowired
    private FuncionarioService funcionarioService;

    @GetMapping
    public ResponseEntity<List<FuncionarioResponseDTO>> listar() {
        return ResponseEntity.ok(funcionarioService.listarDaEmpresa());
    }

    @GetMapping("/permissoes-disponiveis")
    public ResponseEntity<List<Map<String, String>>> listarPermissoesDisponiveis() {
        return ResponseEntity.ok(funcionarioService.listarPermissoesDisponiveis());
    }

    @GetMapping("/{id}")
    public ResponseEntity<FuncionarioResponseDTO> buscarPorId(@PathVariable Long id) {
        return ResponseEntity.ok(funcionarioService.buscarDtoPorId(id));
    }

    @PostMapping
    public ResponseEntity<FuncionarioResponseDTO> criar(@Valid @RequestBody FuncionarioRequestDTO dto) {
        return ResponseEntity.ok(funcionarioService.criar(dto));
    }

    @PutMapping("/{id}")
    public ResponseEntity<FuncionarioResponseDTO> atualizar(@PathVariable Long id, @Valid @RequestBody FuncionarioRequestDTO dto) {
        return ResponseEntity.ok(funcionarioService.atualizar(id, dto));
    }

    @PutMapping("/{id}/permissoes")
    public ResponseEntity<FuncionarioResponseDTO> atualizarPermissoes(
            @PathVariable Long id,
            @RequestBody FuncionarioPermissoesRequestDTO dto) {
        return ResponseEntity.ok(funcionarioService.atualizarPermissoes(id, dto));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(@PathVariable Long id) {
        funcionarioService.excluir(id);
        return ResponseEntity.noContent().build();
    }
}
