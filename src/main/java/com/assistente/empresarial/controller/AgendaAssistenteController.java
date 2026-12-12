package com.assistente.empresarial.controller;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import com.assistente.empresarial.enuns.StatusAgendamento;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.service.AgendamentoService;
import com.assistente.empresarial.service.AssistenteService;
import com.assistente.empresarial.service.GoogleCalendarService;
import com.assistente.empresarial.service.ProfissionalAgendaService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/assistentes/{assistenteId}")
public class AgendaAssistenteController {

    private final AssistenteService assistenteService;
    private final GoogleCalendarService googleCalendarService;
    private final ProfissionalAgendaService profissionalAgendaService;
    private final AgendamentoService agendamentoService;

    public AgendaAssistenteController(
            AssistenteService assistenteService,
            GoogleCalendarService googleCalendarService,
            ProfissionalAgendaService profissionalAgendaService,
            AgendamentoService agendamentoService) {
        this.assistenteService = assistenteService;
        this.googleCalendarService = googleCalendarService;
        this.profissionalAgendaService = profissionalAgendaService;
        this.agendamentoService = agendamentoService;
    }

    // =========================================================================
    // Configuração do Módulo de Agenda & Google Calendar no Assistente
    // =========================================================================

    @PatchMapping("/agenda/status")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<AssistenteResponseDTO> atualizarStatusAgenda(
            @PathVariable UUID assistenteId,
            @RequestBody Map<String, Object> body) {
        Boolean agendaAtiva = body != null && body.containsKey("agendaAtiva")
                ? Boolean.valueOf(String.valueOf(body.get("agendaAtiva")))
                : null;
        String fusoHorario = body != null && body.get("fusoHorario") != null
                ? String.valueOf(body.get("fusoHorario"))
                : null;

        return ResponseEntity.ok(assistenteService.atualizarConfigAgenda(assistenteId, agendaAtiva, fusoHorario));
    }

    @DeleteMapping("/agenda/google")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<AssistenteResponseDTO> desconectarGoogle(@PathVariable UUID assistenteId) {
        return ResponseEntity.ok(assistenteService.desconectarGoogleAgenda(assistenteId));
    }

    @GetMapping("/google-calendars")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<List<GoogleCalendarItemDTO>> listarGoogleCalendars(@PathVariable UUID assistenteId) {
        Assistente assistente = assistenteService.buscarEntidadePorIdSeguro(assistenteId);
        return ResponseEntity.ok(googleCalendarService.listarCalendarios(assistente));
    }

    // =========================================================================
    // CRUD de Profissionais da Agenda
    // =========================================================================

    @GetMapping("/profissionais")
    public ResponseEntity<List<ProfissionalAgendaResponseDTO>> listarProfissionais(@PathVariable UUID assistenteId) {
        return ResponseEntity.ok(profissionalAgendaService.listarPorAssistente(assistenteId));
    }

    @GetMapping("/profissionais/{profissionalId}")
    public ResponseEntity<ProfissionalAgendaResponseDTO> buscarProfissional(
            @PathVariable UUID assistenteId,
            @PathVariable UUID profissionalId) {
        return ResponseEntity.ok(profissionalAgendaService.buscarPorId(assistenteId, profissionalId));
    }

    @PostMapping("/profissionais")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<ProfissionalAgendaResponseDTO> criarProfissional(
            @PathVariable UUID assistenteId,
            @Valid @RequestBody ProfissionalAgendaRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(profissionalAgendaService.criar(assistenteId, request));
    }

    @PutMapping("/profissionais/{profissionalId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<ProfissionalAgendaResponseDTO> atualizarProfissional(
            @PathVariable UUID assistenteId,
            @PathVariable UUID profissionalId,
            @Valid @RequestBody ProfissionalAgendaRequestDTO request) {
        return ResponseEntity.ok(profissionalAgendaService.atualizar(assistenteId, profissionalId, request));
    }

    @PostMapping("/profissionais/{profissionalId}/criar-agenda-google")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<ProfissionalAgendaResponseDTO> criarAgendaGoogleDedicada(
            @PathVariable UUID assistenteId,
            @PathVariable UUID profissionalId) {
        return ResponseEntity.ok(profissionalAgendaService.criarAgendaDedicadaNoGoogle(assistenteId, profissionalId));
    }

    @DeleteMapping("/profissionais/{profissionalId}")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<Void> excluirProfissional(
            @PathVariable UUID assistenteId,
            @PathVariable UUID profissionalId) {
        profissionalAgendaService.excluir(assistenteId, profissionalId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/profissionais/{profissionalId}/horarios-disponiveis")
    public ResponseEntity<List<HorarioDisponivelDTO>> consultarHorariosDisponiveis(
            @PathVariable UUID assistenteId,
            @PathVariable UUID profissionalId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
        return ResponseEntity.ok(agendamentoService.consultarHorariosDisponiveis(assistenteId, profissionalId, data));
    }

    // =========================================================================
    // Agendamentos & Trilha de Auditoria
    // =========================================================================

    @GetMapping("/agendamentos")
    public ResponseEntity<List<AgendamentoResponseDTO>> listarAgendamentos(
            @PathVariable UUID assistenteId,
            @RequestParam(required = false) UUID profissionalId,
            @RequestParam(required = false) StatusAgendamento status,
            @RequestParam(required = false) String protocolo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim) {
        return ResponseEntity.ok(
                agendamentoService.listarAgendamentos(assistenteId, profissionalId, status, protocolo, dataInicio, dataFim)
        );
    }

    @PostMapping("/agendamentos")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<AgendamentoResponseDTO> criarAgendamento(
            @PathVariable UUID assistenteId,
            @Valid @RequestBody AgendamentoRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(agendamentoService.criarAgendamento(assistenteId, request, OrigemAgendamento.PAINEL_ADMIN));
    }

    @PatchMapping("/agendamentos/{agendamentoId}/reagendar")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<AgendamentoResponseDTO> reagendar(
            @PathVariable UUID assistenteId,
            @PathVariable UUID agendamentoId,
            @Valid @RequestBody AgendamentoReagendarRequestDTO request) {
        return ResponseEntity.ok(
                agendamentoService.reagendar(assistenteId, agendamentoId, request, OrigemAgendamento.PAINEL_ADMIN)
        );
    }

    @PatchMapping("/agendamentos/{agendamentoId}/cancelar")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('PERM_GERENCIAR_AGENDA')")
    public ResponseEntity<AgendamentoResponseDTO> cancelar(
            @PathVariable UUID assistenteId,
            @PathVariable UUID agendamentoId,
            @RequestBody(required = false) AgendamentoCancelarRequestDTO request) {
        return ResponseEntity.ok(
                agendamentoService.cancelar(assistenteId, agendamentoId, request, OrigemAgendamento.PAINEL_ADMIN)
        );
    }

    @GetMapping("/agendamentos/auditoria")
    public ResponseEntity<List<AgendamentoAuditoriaResponseDTO>> listarAuditoria(
            @PathVariable UUID assistenteId,
            @RequestParam(required = false) UUID profissionalId,
            @RequestParam(required = false) AcaoAuditoriaAgendamento acao,
            @RequestParam(required = false) OrigemAgendamento origem,
            @RequestParam(required = false) String protocolo) {
        return ResponseEntity.ok(
                agendamentoService.listarAuditoria(assistenteId, profissionalId, acao, origem, protocolo)
        );
    }
}
