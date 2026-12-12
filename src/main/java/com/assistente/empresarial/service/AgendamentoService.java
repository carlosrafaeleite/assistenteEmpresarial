package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import com.assistente.empresarial.enuns.StatusAgendamento;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.Agendamento;
import com.assistente.empresarial.model.AgendamentoAuditoria;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.ProfissionalAgenda;
import com.assistente.empresarial.repository.AgendamentoAuditoriaRepository;
import com.assistente.empresarial.repository.AgendamentoRepository;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.ProfissionalAgendaRepository;
import com.assistente.empresarial.security.PermissaoAcessoService;
import com.assistente.empresarial.security.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AgendamentoService {

    private static final Logger log = LoggerFactory.getLogger(AgendamentoService.class);
    private static final DateTimeFormatter PROTOCOLO_DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final AgendamentoRepository agendamentoRepository;
    private final AgendamentoAuditoriaRepository auditoriaRepository;
    private final AgendamentoAuditoriaService auditoriaService;
    private final AssistenteRepository assistenteRepository;
    private final ProfissionalAgendaRepository profissionalRepository;
    private final GoogleCalendarService googleCalendarService;
    private final SecureRandom secureRandom = new SecureRandom();

    public AgendamentoService(
            AgendamentoRepository agendamentoRepository,
            AgendamentoAuditoriaRepository auditoriaRepository,
            AgendamentoAuditoriaService auditoriaService,
            AssistenteRepository assistenteRepository,
            ProfissionalAgendaRepository profissionalRepository,
            GoogleCalendarService googleCalendarService) {
        this.agendamentoRepository = agendamentoRepository;
        this.auditoriaRepository = auditoriaRepository;
        this.auditoriaService = auditoriaService;
        this.assistenteRepository = assistenteRepository;
        this.profissionalRepository = profissionalRepository;
        this.googleCalendarService = googleCalendarService;
    }

    // =========================================================================
    // Consultas (Painel Admin e Tools IA)
    // =========================================================================

    public List<ProfissionalAgenda> listarProfissionaisAtivos(UUID empresaId, UUID assistenteId) {
        buscarAssistenteSeguro(assistenteId, empresaId);
        return profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId);
    }

    public UUID resolverProfissionalId(UUID empresaId, UUID assistenteId, String idOuNome) {
        if (idOuNome == null || idOuNome.isBlank()) {
            throw new BusinessException("Informe o identificador ou nome do profissional.");
        }
        String valor = idOuNome.trim();
        try {
            return UUID.fromString(valor);
        } catch (IllegalArgumentException ignored) {
            // Fallback inteligente caso a LLM passe o nome do profissional
        }

        List<ProfissionalAgenda> ativos = profissionalRepository
                .findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId);
        String buscaNorm = normalizarTexto(valor);

        List<ProfissionalAgenda> exatos = ativos.stream()
                .filter(p -> normalizarTexto(p.getNome()).equals(buscaNorm))
                .toList();
        if (exatos.size() == 1) {
            return exatos.get(0).getId();
        }

        List<ProfissionalAgenda> parciais = ativos.stream()
                .filter(p -> {
                    String nomeNorm = normalizarTexto(p.getNome());
                    String espNorm = p.getEspecialidade() != null ? normalizarTexto(p.getEspecialidade()) : "";
                    return nomeNorm.contains(buscaNorm)
                            || (!nomeNorm.isBlank() && buscaNorm.contains(nomeNorm))
                            || (!espNorm.isBlank() && (espNorm.contains(buscaNorm) || buscaNorm.contains(espNorm)));
                })
                .toList();
        if (parciais.size() == 1) {
            return parciais.get(0).getId();
        }

        // Fallback por tokens relevantes (ex: "Doutor Ruan" -> "Dr Ruan")
        Set<String> tokensBusca = Arrays.stream(buscaNorm.split("\\s+"))
                .filter(t -> t.length() >= 3 && !t.equals("doutor") && !t.equals("doutora") && !t.equals("dra"))
                .collect(Collectors.toSet());
        if (!tokensBusca.isEmpty()) {
            List<ProfissionalAgenda> porToken = ativos.stream()
                    .filter(p -> {
                        String combinado = normalizarTexto(p.getNome() + " " + (p.getEspecialidade() != null ? p.getEspecialidade() : ""));
                        return tokensBusca.stream().anyMatch(combinado::contains);
                    })
                    .toList();
            if (porToken.size() == 1) {
                return porToken.get(0).getId();
            }
        }

        // Se há apenas 1 profissional ativo e a LLM enviou um ID genérico/numérico (ex: "1", "profissional")
        if (ativos.size() == 1 && (buscaNorm.matches("\\d+") || buscaNorm.equals("profissional") || buscaNorm.equals("default") || buscaNorm.equals("primary"))) {
            return ativos.get(0).getId();
        }

        throw new BusinessException("Profissional '" + valor + "' não encontrado de forma única. Consulte listarProfissionais e utilize o ID exato.");
    }

    public List<AgendamentoResponseDTO> listarAgendamentos(
            UUID assistenteId,
            UUID profissionalId,
            StatusAgendamento status,
            String protocolo,
            LocalDate dataInicio,
            LocalDate dataFim) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarAssistenteSeguro(assistenteId, empresaId);

        String protocoloNorm = (protocolo != null && !protocolo.isBlank()) ? protocolo.trim().toUpperCase() : null;

        return agendamentoRepository.findByEmpresaIdAndAssistenteIdOrderByDataHoraInicioDesc(empresaId, assistenteId)
                .stream()
                .filter(a -> profissionalId == null || a.getProfissional().getId().equals(profissionalId))
                .filter(a -> status == null || a.getStatus() == status)
                .filter(a -> protocoloNorm == null || (a.getProtocolo() != null && a.getProtocolo().toUpperCase().contains(protocoloNorm)))
                .filter(a -> dataInicio == null || !a.getDataHoraInicio().toLocalDate().isBefore(dataInicio))
                .filter(a -> dataFim == null || !a.getDataHoraInicio().toLocalDate().isAfter(dataFim))
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    public List<AgendamentoResponseDTO> buscarAgendamentosAtivosPorTelefone(
            UUID empresaId,
            UUID assistenteId,
            String clienteTelefone) {
        buscarAssistenteSeguro(assistenteId, empresaId);
        String digitosBusca = extrairDigitos(clienteTelefone);
        if (digitosBusca.length() < 8) {
            throw new BusinessException("Informe um telefone válido com DDD (pelo menos 8 dígitos) para consultar seus agendamentos.");
        }

        List<Agendamento> ativos = agendamentoRepository
                .findByEmpresaIdAndAssistenteIdAndStatusNotOrderByDataHoraInicioAsc(
                        empresaId,
                        assistenteId,
                        StatusAgendamento.CANCELADO
                );

        return ativos.stream()
                .filter(a -> telefonesCompativeis(a.getClienteTelefone(), digitosBusca))
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    public List<AgendamentoAuditoriaResponseDTO> listarAuditoria(
            UUID assistenteId,
            UUID profissionalId,
            AcaoAuditoriaAgendamento acao,
            OrigemAgendamento origem,
            String protocolo) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarAssistenteSeguro(assistenteId, empresaId);

        String protocoloNorm = (protocolo != null && !protocolo.isBlank()) ? protocolo.trim().toUpperCase() : null;

        return auditoriaRepository.findByEmpresaIdAndAssistenteIdOrderByRegistradoEmDesc(empresaId, assistenteId)
                .stream()
                .filter(a -> profissionalId == null || profissionalId.equals(a.getProfissionalId()))
                .filter(a -> acao == null || a.getAcao() == acao)
                .filter(a -> origem == null || a.getOrigem() == origem)
                .filter(a -> protocoloNorm == null || (a.getProtocolo() != null && a.getProtocolo().toUpperCase().contains(protocoloNorm)))
                .map(this::toAuditoriaDTO)
                .collect(Collectors.toList());
    }

    public List<HorarioDisponivelDTO> consultarHorariosDisponiveis(UUID assistenteId, UUID profissionalId, LocalDate data) {
        return consultarHorariosDisponiveis(obterEmpresaIdContexto(), assistenteId, profissionalId, data);
    }

    public List<HorarioDisponivelDTO> consultarHorariosDisponiveis(
            UUID empresaId,
            UUID assistenteId,
            UUID profissionalId,
            LocalDate data) {
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);
        if (!assistente.isAgendaAtiva()) {
            throw new BusinessException("O módulo de agenda não está ativo neste assistente.");
        }

        ProfissionalAgenda profissional = buscarProfissionalSeguro(assistenteId, profissionalId, empresaId);
        if (!profissional.isAtivo()) {
            return List.of();
        }

        if (!atendeNoDia(profissional, data.getDayOfWeek())) {
            return List.of();
        }

        LocalDateTime inicioDia = LocalDateTime.of(data, profissional.getHorarioInicio());
        LocalDateTime fimDia = LocalDateTime.of(data, profissional.getHorarioFim());

        List<Agendamento> agendamentosLocais = agendamentoRepository.findConflitosHorario(
                empresaId,
                profissional.getId(),
                inicioDia,
                fimDia,
                StatusAgendamento.CANCELADO,
                null
        );

        List<GoogleCalendarService.IntervaloOcupado> ocupadosGoogle = new ArrayList<>();
        if (assistente.isGoogleConectado()) {
            try {
                ocupadosGoogle = googleCalendarService.consultarIntervalosOcupados(
                        assistente,
                        profissional.getGoogleCalendarId(),
                        inicioDia,
                        fimDia,
                        null
                );
            } catch (Exception e) {
                log.warn("Falha ao consultar eventos do Google Calendar para profissional {}: {}", profissional.getId(), e.getMessage());
            }
        }

        ZoneId zoneId = googleCalendarService.resolverZoneId(assistente.getFusoHorario());
        LocalDateTime agora = LocalDateTime.now(zoneId);
        int duracao = profissional.getDuracaoMinutos();

        List<HorarioDisponivelDTO> livres = new ArrayList<>();
        LocalDateTime cursor = inicioDia;

        while (!cursor.plusMinutes(duracao).isAfter(fimDia)) {
            LocalDateTime slotInicio = cursor;
            LocalDateTime slotFim = cursor.plusMinutes(duracao);

            boolean noPassado = slotInicio.isBefore(agora);
            boolean emIntervaloAlmoco = conflitaComIntervaloAlmoco(profissional, slotInicio.toLocalTime(), slotFim.toLocalTime());
            boolean conflitoLocal = agendamentosLocais.stream()
                    .anyMatch(a -> a.getDataHoraInicio().isBefore(slotFim) && a.getDataHoraFim().isAfter(slotInicio));
            boolean conflitoGoogle = ocupadosGoogle.stream()
                    .anyMatch(g -> g.inicio().isBefore(slotFim) && g.fim().isAfter(slotInicio));

            if (!noPassado && !emIntervaloAlmoco && !conflitoLocal && !conflitoGoogle) {
                String label = slotInicio.toLocalTime().format(HORA_FMT) + " - " + slotFim.toLocalTime().format(HORA_FMT);
                livres.add(new HorarioDisponivelDTO(slotInicio, slotFim, label));
            }

            cursor = cursor.plusMinutes(duracao);
        }

        return livres;
    }

    // =========================================================================
    // Comandos: Criar, Reagendar e Cancelar com Auditoria Completa
    // =========================================================================

    @Transactional
    public AgendamentoResponseDTO criarAgendamento(UUID assistenteId, AgendamentoRequestDTO request, OrigemAgendamento origem) {
        return criarAgendamento(obterEmpresaIdContexto(), assistenteId, request, origem);
    }

    @Transactional
    public AgendamentoResponseDTO criarAgendamento(
            UUID empresaId,
            UUID assistenteId,
            AgendamentoRequestDTO request,
            OrigemAgendamento origem) {
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);

        if (!assistente.isAgendaAtiva()) {
            throw new BusinessException("O módulo de agenda está desativado neste assistente.");
        }

        ProfissionalAgenda profissional = buscarProfissionalSeguro(assistenteId, request.getProfissionalId(), empresaId);
        if (!profissional.isAtivo()) {
            throw new BusinessException("O profissional selecionado está inativo para agendamentos.");
        }

        LocalDateTime inicio = request.getDataHoraInicio();
        LocalDateTime fim = request.getDataHoraFim() != null
                ? request.getDataHoraFim()
                : inicio.plusMinutes(profissional.getDuracaoMinutos());

        validarHorarioDentroExpediente(profissional, inicio, fim);
        validarSemConflitoLocal(empresaId, profissional.getId(), inicio, fim, null);
        validarSemConflitoGoogle(empresaId, assistente, profissional, inicio, fim, null, origem, request.getSessaoChatId());

        String protocolo = gerarProtocoloUnico(inicio.toLocalDate());

        Agendamento agendamento = new Agendamento();
        agendamento.setEmpresaId(empresaId);
        agendamento.setAssistente(assistente);
        agendamento.setProfissional(profissional);
        agendamento.setProtocolo(protocolo);
        agendamento.setClienteNome(request.getClienteNome().trim());
        agendamento.setClienteTelefone(request.getClienteTelefone().trim());
        agendamento.setClienteEmail(request.getClienteEmail() != null && !request.getClienteEmail().isBlank() ? request.getClienteEmail().trim() : null);
        agendamento.setObservacoes(request.getObservacoes() != null && !request.getObservacoes().isBlank() ? request.getObservacoes().trim() : null);
        agendamento.setSessaoChatId(request.getSessaoChatId());
        agendamento.setDataHoraInicio(inicio);
        agendamento.setDataHoraFim(fim);
        agendamento.setStatus(StatusAgendamento.CONFIRMADO);
        agendamento.setCriadoEm(LocalDateTime.now());
        agendamento.setAtualizadoEm(LocalDateTime.now());

        if (assistente.isGoogleConectado()) {
            try {
                String googleEventId = googleCalendarService.criarEvento(assistente, profissional, agendamento);
                agendamento.setGoogleEventId(googleEventId);
            } catch (Exception e) {
                Map<String, Object> erroDetalhes = montarSnapshotCliente(agendamento);
                erroDetalhes.put("operacao", "CRIAR_EVENTO_GOOGLE");
                erroDetalhes.put("erro", e.getMessage());

                auditoriaService.registrar(
                        empresaId,
                        assistente.getId(),
                        null,
                        profissional.getId(),
                        profissional.getNome(),
                        protocolo,
                        request.getSessaoChatId(),
                        origem,
                        AcaoAuditoriaAgendamento.ERRO_INTEGRACAO,
                        null,
                        null,
                        null,
                        inicio,
                        fim,
                        erroDetalhes
                );
                throw new BusinessException("Não foi possível registrar o agendamento no Google Calendar: " + e.getMessage());
            }
        }

        Agendamento salvo = agendamentoRepository.save(agendamento);

        Map<String, Object> detalhes = montarSnapshotCliente(salvo);
        detalhes.put("sincronizadoGoogle", salvo.getGoogleEventId() != null);
        detalhes.put("googleCalendarId", profissional.getGoogleCalendarId());
        detalhes.put("corEventoGoogle", profissional.getCorEventoGoogle());

        auditoriaService.registrar(
                empresaId,
                assistente.getId(),
                salvo.getId(),
                profissional.getId(),
                profissional.getNome(),
                salvo.getProtocolo(),
                salvo.getSessaoChatId(),
                origem,
                AcaoAuditoriaAgendamento.CRIADO,
                salvo.getGoogleEventId(),
                null,
                null,
                salvo.getDataHoraInicio(),
                salvo.getDataHoraFim(),
                detalhes
        );

        return toDTO(salvo);
    }

    @Transactional
    public AgendamentoResponseDTO reagendar(
            UUID assistenteId,
            UUID agendamentoId,
            AgendamentoReagendarRequestDTO request,
            OrigemAgendamento origem) {
        return reagendarInterno(obterEmpresaIdContexto(), assistenteId, agendamentoId, request, origem);
    }

    @Transactional
    public AgendamentoResponseDTO reagendarPorProtocoloOuId(
            UUID empresaId,
            UUID assistenteId,
            String protocoloOuId,
            AgendamentoReagendarRequestDTO request,
            OrigemAgendamento origem) {
        Agendamento agendamento = buscarAgendamentoPorProtocoloOuId(empresaId, assistenteId, protocoloOuId);
        return reagendarInterno(empresaId, assistenteId, agendamento.getId(), request, origem);
    }

    private AgendamentoResponseDTO reagendarInterno(
            UUID empresaId,
            UUID assistenteId,
            UUID agendamentoId,
            AgendamentoReagendarRequestDTO request,
            OrigemAgendamento origem) {
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);

        Agendamento agendamento = agendamentoRepository.findByIdAndEmpresaIdAndAssistenteId(agendamentoId, empresaId, assistenteId)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado."));

        if (agendamento.getStatus() == StatusAgendamento.CANCELADO) {
            throw new BusinessException("Não é possível reagendar um agendamento já cancelado.");
        }

        ProfissionalAgenda profissional = agendamento.getProfissional();
        LocalDateTime anteriorInicio = agendamento.getDataHoraInicio();
        LocalDateTime anteriorFim = agendamento.getDataHoraFim();

        LocalDateTime novaInicio = request.getNovaDataHoraInicio();
        LocalDateTime novaFim = request.getNovaDataHoraFim() != null
                ? request.getNovaDataHoraFim()
                : novaInicio.plusMinutes(profissional.getDuracaoMinutos());

        validarHorarioDentroExpediente(profissional, novaInicio, novaFim);
        validarSemConflitoLocal(empresaId, profissional.getId(), novaInicio, novaFim, agendamento.getId());
        validarSemConflitoGoogle(
                empresaId,
                assistente,
                profissional,
                novaInicio,
                novaFim,
                agendamento.getGoogleEventId(),
                origem,
                request.getSessaoChatId() != null ? request.getSessaoChatId() : agendamento.getSessaoChatId()
        );

        agendamento.setDataHoraInicio(novaInicio);
        agendamento.setDataHoraFim(novaFim);
        agendamento.setStatus(StatusAgendamento.REAGENDADO);
        agendamento.setAtualizadoEm(LocalDateTime.now());

        if (assistente.isGoogleConectado()) {
            try {
                googleCalendarService.atualizarEvento(assistente, profissional, agendamento);
            } catch (Exception e) {
                Map<String, Object> erroDetalhes = montarSnapshotCliente(agendamento);
                erroDetalhes.put("operacao", "REAGENDAR_EVENTO_GOOGLE");
                erroDetalhes.put("motivo", request.getMotivo());
                erroDetalhes.put("erro", e.getMessage());

                auditoriaService.registrar(
                        empresaId,
                        assistente.getId(),
                        agendamento.getId(),
                        profissional.getId(),
                        profissional.getNome(),
                        agendamento.getProtocolo(),
                        request.getSessaoChatId() != null ? request.getSessaoChatId() : agendamento.getSessaoChatId(),
                        origem,
                        AcaoAuditoriaAgendamento.ERRO_INTEGRACAO,
                        agendamento.getGoogleEventId(),
                        anteriorInicio,
                        anteriorFim,
                        novaInicio,
                        novaFim,
                        erroDetalhes
                );
                throw new BusinessException("Não foi possível atualizar o evento no Google Calendar: " + e.getMessage());
            }
        }

        Agendamento salvo = agendamentoRepository.save(agendamento);

        Map<String, Object> detalhes = montarSnapshotCliente(salvo);
        if (request.getMotivo() != null && !request.getMotivo().isBlank()) {
            detalhes.put("motivo", request.getMotivo().trim());
        }

        auditoriaService.registrar(
                empresaId,
                assistente.getId(),
                salvo.getId(),
                profissional.getId(),
                profissional.getNome(),
                salvo.getProtocolo(),
                request.getSessaoChatId() != null ? request.getSessaoChatId() : salvo.getSessaoChatId(),
                origem,
                AcaoAuditoriaAgendamento.REAGENDADO,
                salvo.getGoogleEventId(),
                anteriorInicio,
                anteriorFim,
                salvo.getDataHoraInicio(),
                salvo.getDataHoraFim(),
                detalhes
        );

        return toDTO(salvo);
    }

    @Transactional
    public AgendamentoResponseDTO cancelar(
            UUID assistenteId,
            UUID agendamentoId,
            AgendamentoCancelarRequestDTO request,
            OrigemAgendamento origem) {
        return cancelarInterno(obterEmpresaIdContexto(), assistenteId, agendamentoId, request, origem);
    }

    @Transactional
    public AgendamentoResponseDTO cancelarPorProtocoloOuId(
            UUID empresaId,
            UUID assistenteId,
            String protocoloOuId,
            AgendamentoCancelarRequestDTO request,
            OrigemAgendamento origem) {
        Agendamento agendamento = buscarAgendamentoPorProtocoloOuId(empresaId, assistenteId, protocoloOuId);
        return cancelarInterno(empresaId, assistenteId, agendamento.getId(), request, origem);
    }

    private AgendamentoResponseDTO cancelarInterno(
            UUID empresaId,
            UUID assistenteId,
            UUID agendamentoId,
            AgendamentoCancelarRequestDTO request,
            OrigemAgendamento origem) {
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);

        Agendamento agendamento = agendamentoRepository.findByIdAndEmpresaIdAndAssistenteId(agendamentoId, empresaId, assistenteId)
                .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado."));

        if (agendamento.getStatus() == StatusAgendamento.CANCELADO) {
            return toDTO(agendamento);
        }

        ProfissionalAgenda profissional = agendamento.getProfissional();
        String motivo = (request != null && request.getMotivo() != null && !request.getMotivo().isBlank())
                ? request.getMotivo().trim()
                : null;
        String sessaoChatId = (request != null && request.getSessaoChatId() != null)
                ? request.getSessaoChatId()
                : agendamento.getSessaoChatId();

        if (assistente.isGoogleConectado() && agendamento.getGoogleEventId() != null && !agendamento.getGoogleEventId().isBlank()) {
            try {
                googleCalendarService.cancelarEvento(assistente, profissional, agendamento.getGoogleEventId());
            } catch (Exception e) {
                Map<String, Object> erroDetalhes = montarSnapshotCliente(agendamento);
                erroDetalhes.put("operacao", "CANCELAR_EVENTO_GOOGLE");
                erroDetalhes.put("motivo", motivo);
                erroDetalhes.put("erro", e.getMessage());

                auditoriaService.registrar(
                        empresaId,
                        assistente.getId(),
                        agendamento.getId(),
                        profissional.getId(),
                        profissional.getNome(),
                        agendamento.getProtocolo(),
                        sessaoChatId,
                        origem,
                        AcaoAuditoriaAgendamento.ERRO_INTEGRACAO,
                        agendamento.getGoogleEventId(),
                        agendamento.getDataHoraInicio(),
                        agendamento.getDataHoraFim(),
                        null,
                        null,
                        erroDetalhes
                );
                throw new BusinessException("Não foi possível cancelar o evento no Google Calendar: " + e.getMessage());
            }
        }

        agendamento.setStatus(StatusAgendamento.CANCELADO);
        agendamento.setAtualizadoEm(LocalDateTime.now());
        Agendamento salvo = agendamentoRepository.save(agendamento);

        Map<String, Object> detalhes = montarSnapshotCliente(salvo);
        if (motivo != null) {
            detalhes.put("motivo", motivo);
        }

        auditoriaService.registrar(
                empresaId,
                assistente.getId(),
                salvo.getId(),
                profissional.getId(),
                profissional.getNome(),
                salvo.getProtocolo(),
                sessaoChatId,
                origem,
                AcaoAuditoriaAgendamento.CANCELADO,
                salvo.getGoogleEventId(),
                salvo.getDataHoraInicio(),
                salvo.getDataHoraFim(),
                null,
                null,
                detalhes
        );

        return toDTO(salvo);
    }

    // =========================================================================
    // Helpers de Validação e Lookup
    // =========================================================================

    private Agendamento buscarAgendamentoPorProtocoloOuId(UUID empresaId, UUID assistenteId, String protocoloOuId) {
        if (protocoloOuId == null || protocoloOuId.isBlank()) {
            throw new BusinessException("Informe o protocolo (ex: AGD-...) ou ID do agendamento.");
        }
        String chave = protocoloOuId.trim();

        Optional<Agendamento> porProtocolo = agendamentoRepository
                .findByProtocoloIgnoreCaseAndEmpresaIdAndAssistenteId(chave, empresaId, assistenteId);
        if (porProtocolo.isPresent()) {
            return porProtocolo.get();
        }

        try {
            UUID id = UUID.fromString(chave);
            return agendamentoRepository.findByIdAndEmpresaIdAndAssistenteId(id, empresaId, assistenteId)
                    .orElseThrow(() -> new ResourceNotFoundException("Agendamento não encontrado com o identificador informado."));
        } catch (IllegalArgumentException e) {
            throw new ResourceNotFoundException("Agendamento não encontrado para o protocolo '" + chave + "'.");
        }
    }

    private void validarSemConflitoGoogle(
            UUID empresaId,
            Assistente assistente,
            ProfissionalAgenda profissional,
            LocalDateTime inicio,
            LocalDateTime fim,
            String ignorarGoogleEventId,
            OrigemAgendamento origem,
            String sessaoChatId) {
        if (!assistente.isGoogleConectado()) {
            return;
        }
        List<GoogleCalendarService.IntervaloOcupado> ocupados;
        try {
            ocupados = googleCalendarService.consultarIntervalosOcupados(
                    assistente,
                    profissional.getGoogleCalendarId(),
                    inicio,
                    fim,
                    ignorarGoogleEventId
            );
        } catch (Exception e) {
            log.warn("Falha técnica ao consultar Google Calendar durante validação de conflito (profissional={}, inicio={}): {}",
                    profissional.getId(), inicio, e.getMessage());
            Map<String, Object> erroDetalhes = new LinkedHashMap<>();
            erroDetalhes.put("operacao", "VALIDAR_CONFLITO_GOOGLE");
            erroDetalhes.put("googleCalendarId", profissional.getGoogleCalendarId());
            erroDetalhes.put("erro", e.getMessage());
            try {
                auditoriaService.registrar(
                        empresaId,
                        assistente.getId(),
                        null,
                        profissional.getId(),
                        profissional.getNome(),
                        null,
                        sessaoChatId,
                        origem != null ? origem : OrigemAgendamento.SISTEMA,
                        AcaoAuditoriaAgendamento.ERRO_INTEGRACAO,
                        ignorarGoogleEventId,
                        null,
                        null,
                        inicio,
                        fim,
                        erroDetalhes
                );
            } catch (Exception auditEx) {
                log.warn("Não foi possível registrar auditoria de ERRO_INTEGRACAO na validação Google: {}", auditEx.getMessage());
            }
            throw new BusinessException("Erro técnico de integração com o Google Agenda ao verificar disponibilidade (não significa que o horário esteja ocupado): " + e.getMessage());
        }
        boolean conflito = ocupados.stream()
                .anyMatch(g -> g.inicio().isBefore(fim) && g.fim().isAfter(inicio));
        if (conflito) {
            throw new BusinessException("Este horário já está ocupado no Google Agenda do profissional. Por favor, consulte novamente os horários disponíveis.");
        }
    }

    public String gerarProtocoloUnico(LocalDate dataRef) {
        String prefixo = "AGD-" + dataRef.format(PROTOCOLO_DATE_FMT) + "-";
        for (int tentativa = 0; tentativa < 20; tentativa++) {
            int numero = 1000 + secureRandom.nextInt(9000);
            String candidato = prefixo + numero;
            if (!agendamentoRepository.existsByProtocolo(candidato)) {
                return candidato;
            }
        }
        return prefixo + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private void validarHorarioDentroExpediente(ProfissionalAgenda profissional, LocalDateTime inicio, LocalDateTime fim) {
        if (inicio == null || fim == null || !fim.isAfter(inicio)) {
            throw new BusinessException("A data/hora de término deve ser posterior à data/hora de início.");
        }
        if (!inicio.toLocalDate().equals(fim.toLocalDate())) {
            throw new BusinessException("O agendamento deve iniciar e terminar no mesmo dia.");
        }
        if (!atendeNoDia(profissional, inicio.getDayOfWeek())) {
            throw new BusinessException("O profissional " + profissional.getNome() + " não atende neste dia da semana.");
        }
        if (inicio.toLocalTime().isBefore(profissional.getHorarioInicio()) || fim.toLocalTime().isAfter(profissional.getHorarioFim())) {
            throw new BusinessException(String.format(
                    "Horário fora do expediente de %s (%s às %s).",
                    profissional.getNome(),
                    profissional.getHorarioInicio().format(HORA_FMT),
                    profissional.getHorarioFim().format(HORA_FMT)
            ));
        }
        if (conflitaComIntervaloAlmoco(profissional, inicio.toLocalTime(), fim.toLocalTime())) {
            throw new BusinessException("O horário selecionado coincide com o intervalo de pausa do profissional.");
        }
    }

    private void validarSemConflitoLocal(UUID empresaId, UUID profissionalId, LocalDateTime inicio, LocalDateTime fim, UUID ignorarId) {
        List<Agendamento> conflitos = agendamentoRepository.findConflitosHorario(
                empresaId,
                profissionalId,
                inicio,
                fim,
                StatusAgendamento.CANCELADO,
                ignorarId
        );
        if (!conflitos.isEmpty()) {
            throw new BusinessException("Já existe um agendamento confirmado para este profissional nesse horário.");
        }
    }

    private boolean atendeNoDia(ProfissionalAgenda profissional, DayOfWeek dayOfWeek) {
        if (profissional.getDiasAtendimento() == null || profissional.getDiasAtendimento().isBlank()) {
            return false;
        }
        String codigoDia = switch (dayOfWeek) {
            case MONDAY -> "MON";
            case TUESDAY -> "TUE";
            case WEDNESDAY -> "WED";
            case THURSDAY -> "THU";
            case FRIDAY -> "FRI";
            case SATURDAY -> "SAT";
            case SUNDAY -> "SUN";
        };
        return Arrays.stream(profissional.getDiasAtendimento().split(","))
                .map(String::trim)
                .map(String::toUpperCase)
                .anyMatch(codigoDia::equals);
    }

    private boolean conflitaComIntervaloAlmoco(ProfissionalAgenda profissional, LocalTime slotInicio, LocalTime slotFim) {
        if (profissional.getIntervaloInicio() == null || profissional.getIntervaloFim() == null) {
            return false;
        }
        return slotInicio.isBefore(profissional.getIntervaloFim()) && slotFim.isAfter(profissional.getIntervaloInicio());
    }

    private boolean telefonesCompativeis(String telefoneSalvo, String digitosBusca) {
        String salvo = extrairDigitos(telefoneSalvo);
        if (salvo.isEmpty() || digitosBusca.isEmpty()) {
            return false;
        }
        if (salvo.equals(digitosBusca) || salvo.endsWith(digitosBusca) || digitosBusca.endsWith(salvo)) {
            return true;
        }
        String sufixoSalvo = salvo.length() > 9 ? salvo.substring(salvo.length() - 9) : salvo;
        String sufixoBusca = digitosBusca.length() > 9 ? digitosBusca.substring(digitosBusca.length() - 9) : digitosBusca;
        return sufixoSalvo.equals(sufixoBusca);
    }

    private String extrairDigitos(String texto) {
        return texto == null ? "" : texto.replaceAll("\\D", "");
    }

    private String normalizarTexto(String texto) {
        if (texto == null) return "";
        return Normalizer.normalize(texto.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private Map<String, Object> montarSnapshotCliente(Agendamento agendamento) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("clienteNome", agendamento.getClienteNome());
        snapshot.put("clienteTelefone", agendamento.getClienteTelefone());
        if (agendamento.getClienteEmail() != null) {
            snapshot.put("clienteEmail", agendamento.getClienteEmail());
        }
        if (agendamento.getObservacoes() != null) {
            snapshot.put("observacoes", agendamento.getObservacoes());
        }
        snapshot.put("status", agendamento.getStatus() != null ? agendamento.getStatus().name() : null);
        return snapshot;
    }

    private AgendamentoResponseDTO toDTO(Agendamento a) {
        AgendamentoResponseDTO dto = new AgendamentoResponseDTO();
        dto.setId(a.getId());
        dto.setAssistenteId(a.getAssistente().getId());
        dto.setProfissionalId(a.getProfissional().getId());
        dto.setProfissionalNome(a.getProfissional().getNome());
        dto.setProfissionalEspecialidade(a.getProfissional().getEspecialidade());
        dto.setProfissionalCorEventoGoogle(a.getProfissional().getCorEventoGoogle());
        dto.setGoogleEventId(a.getGoogleEventId());
        dto.setProtocolo(a.getProtocolo());
        dto.setClienteNome(a.getClienteNome());
        dto.setClienteTelefone(a.getClienteTelefone());
        dto.setClienteEmail(a.getClienteEmail());
        dto.setObservacoes(a.getObservacoes());
        dto.setSessaoChatId(a.getSessaoChatId());
        dto.setDataHoraInicio(a.getDataHoraInicio());
        dto.setDataHoraFim(a.getDataHoraFim());
        dto.setStatus(a.getStatus());
        dto.setCriadoEm(a.getCriadoEm());
        dto.setAtualizadoEm(a.getAtualizadoEm());
        return dto;
    }

    private AgendamentoAuditoriaResponseDTO toAuditoriaDTO(AgendamentoAuditoria a) {
        AgendamentoAuditoriaResponseDTO dto = new AgendamentoAuditoriaResponseDTO();
        dto.setId(a.getId());
        dto.setAgendamentoId(a.getAgendamentoId());
        dto.setProtocolo(a.getProtocolo());
        dto.setAssistenteId(a.getAssistenteId());
        dto.setProfissionalId(a.getProfissionalId());
        dto.setProfissionalNome(a.getProfissionalNome());
        dto.setSessaoChatId(a.getSessaoChatId());
        dto.setOrigem(a.getOrigem());
        dto.setAcao(a.getAcao());
        dto.setGoogleEventId(a.getGoogleEventId());
        dto.setDataHoraAnteriorInicio(a.getDataHoraAnteriorInicio());
        dto.setDataHoraAnteriorFim(a.getDataHoraAnteriorFim());
        dto.setDataHoraNovaInicio(a.getDataHoraNovaInicio());
        dto.setDataHoraNovaFim(a.getDataHoraNovaFim());
        dto.setDetalhesJson(a.getDetalhesJson());
        dto.setRegistradoEm(a.getRegistradoEm());
        return dto;
    }

    private Assistente buscarAssistenteSeguro(UUID assistenteId, UUID empresaId) {
        Assistente assistente = assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)
                .orElseThrow(() -> new ResourceNotFoundException("Assistente não encontrado ou não pertence à empresa."));
        if (permissaoAcessoService != null) {
            permissaoAcessoService.exigirAcessoAssistente(assistente.getId());
        }
        return assistente;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PermissaoAcessoService permissaoAcessoService;

    private ProfissionalAgenda buscarProfissionalSeguro(UUID assistenteId, UUID profissionalId, UUID empresaId) {
        return profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId)
                .orElseThrow(() -> new ResourceNotFoundException("Profissional não encontrado para este assistente."));
    }

    private UUID obterEmpresaIdContexto() {
        UUID tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BusinessException("Contexto de empresa não identificado para esta operação.");
        }
        return tenantId;
    }
}
