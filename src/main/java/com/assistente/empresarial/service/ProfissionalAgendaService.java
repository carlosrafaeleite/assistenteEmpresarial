package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.GoogleCalendarItemDTO;
import com.assistente.empresarial.dto.ProfissionalAgendaRequestDTO;
import com.assistente.empresarial.dto.ProfissionalAgendaResponseDTO;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.exception.ResourceNotFoundException;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.ProfissionalAgenda;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.ProfissionalAgendaRepository;
import com.assistente.empresarial.security.PermissaoAcessoService;
import com.assistente.empresarial.security.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ProfissionalAgendaService {

    private static final List<String> DIAS_ORDEM = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
    private static final Set<String> DIAS_VALIDOS = new HashSet<>(DIAS_ORDEM);

    private final ProfissionalAgendaRepository profissionalRepository;
    private final AssistenteRepository assistenteRepository;
    private final GoogleCalendarService googleCalendarService;

    public ProfissionalAgendaService(
            ProfissionalAgendaRepository profissionalRepository,
            AssistenteRepository assistenteRepository,
            GoogleCalendarService googleCalendarService) {
        this.profissionalRepository = profissionalRepository;
        this.assistenteRepository = assistenteRepository;
        this.googleCalendarService = googleCalendarService;
    }

    public List<ProfissionalAgendaResponseDTO> listarPorAssistente(UUID assistenteId) {
        UUID empresaId = obterEmpresaIdContexto();
        buscarAssistenteSeguro(assistenteId, empresaId);

        return profissionalRepository.findByEmpresaIdAndAssistenteIdOrderByNomeAsc(empresaId, assistenteId)
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    public ProfissionalAgendaResponseDTO buscarPorId(UUID assistenteId, UUID profissionalId) {
        UUID empresaId = obterEmpresaIdContexto();
        ProfissionalAgenda entidade = buscarProfissionalSeguro(assistenteId, profissionalId, empresaId);
        return toDTO(entidade);
    }

    @Transactional
    public ProfissionalAgendaResponseDTO criar(UUID assistenteId, ProfissionalAgendaRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();
        Assistente assistente = buscarAssistenteSeguro(assistenteId, empresaId);

        validarRegrasProfissional(request);

        ProfissionalAgenda entidade = new ProfissionalAgenda();
        entidade.setEmpresaId(empresaId);
        entidade.setAssistente(assistente);
        aplicarDados(entidade, request);

        if (Boolean.TRUE.equals(request.getCriarAgendaGoogleAutomatica())) {
            String novoCalendarId = criarSubAgendaGoogleParaProfissional(assistente, entidade);
            entidade.setGoogleCalendarId(novoCalendarId);
        }

        entidade.setCreatedAt(LocalDateTime.now());
        entidade.setUpdatedAt(LocalDateTime.now());

        return toDTO(profissionalRepository.save(entidade));
    }

    @Transactional
    public ProfissionalAgendaResponseDTO atualizar(UUID assistenteId, UUID profissionalId, ProfissionalAgendaRequestDTO request) {
        UUID empresaId = obterEmpresaIdContexto();
        ProfissionalAgenda entidade = buscarProfissionalSeguro(assistenteId, profissionalId, empresaId);
        Assistente assistente = entidade.getAssistente();
        String corAnterior = entidade.getCorEventoGoogle();
        String calendarAnterior = entidade.getGoogleCalendarId();

        validarRegrasProfissional(request);
        aplicarDados(entidade, request);

        if (Boolean.TRUE.equals(request.getCriarAgendaGoogleAutomatica())) {
            String novoCalendarId = criarSubAgendaGoogleParaProfissional(assistente, entidade);
            entidade.setGoogleCalendarId(novoCalendarId);
        } else if (!Objects.equals(corAnterior, entidade.getCorEventoGoogle())
                || !Objects.equals(calendarAnterior, entidade.getGoogleCalendarId())) {
            googleCalendarService.atualizarCorCalendarioLista(
                    assistente,
                    entidade.getGoogleCalendarId(),
                    entidade.getCorEventoGoogle()
            );
        }

        entidade.setUpdatedAt(LocalDateTime.now());

        return toDTO(profissionalRepository.save(entidade));
    }

    @Transactional
    public ProfissionalAgendaResponseDTO criarAgendaDedicadaNoGoogle(UUID assistenteId, UUID profissionalId) {
        UUID empresaId = obterEmpresaIdContexto();
        ProfissionalAgenda entidade = buscarProfissionalSeguro(assistenteId, profissionalId, empresaId);
        Assistente assistente = entidade.getAssistente();

        String novoCalendarId = criarSubAgendaGoogleParaProfissional(assistente, entidade);
        entidade.setGoogleCalendarId(novoCalendarId);
        entidade.setUpdatedAt(LocalDateTime.now());

        return toDTO(profissionalRepository.save(entidade));
    }

    private String criarSubAgendaGoogleParaProfissional(Assistente assistente, ProfissionalAgenda profissional) {
        if (!assistente.isGoogleConectado()) {
            throw new BusinessException(
                    "Conecte o Google Agenda primeiro para criar uma sub-agenda exclusiva para " + profissional.getNome() + "."
            );
        }
        GoogleCalendarItemDTO criado = googleCalendarService.criarCalendarioSecundario(
                assistente,
                profissional.getNome(),
                profissional.getEspecialidade(),
                profissional.getCorEventoGoogle()
        );
        return criado.getId();
    }

    @Transactional
    public void excluir(UUID assistenteId, UUID profissionalId) {
        UUID empresaId = obterEmpresaIdContexto();
        ProfissionalAgenda entidade = buscarProfissionalSeguro(assistenteId, profissionalId, empresaId);
        profissionalRepository.delete(entidade);
    }

    private void aplicarDados(ProfissionalAgenda entidade, ProfissionalAgendaRequestDTO request) {
        entidade.setNome(request.getNome().trim());
        entidade.setEspecialidade(request.getEspecialidade() != null ? request.getEspecialidade().trim() : null);
        entidade.setGoogleCalendarId(
                (request.getGoogleCalendarId() != null && !request.getGoogleCalendarId().isBlank())
                        ? request.getGoogleCalendarId().trim()
                        : "primary"
        );
        entidade.setCorEventoGoogle(
                (request.getCorEventoGoogle() != null && !request.getCorEventoGoogle().isBlank())
                        ? request.getCorEventoGoogle().trim()
                        : "1"
        );
        entidade.setDuracaoMinutos(request.getDuracaoMinutos() != null ? request.getDuracaoMinutos() : 30);
        entidade.setHorarioInicio(request.getHorarioInicio());
        entidade.setHorarioFim(request.getHorarioFim());
        entidade.setIntervaloInicio(request.getIntervaloInicio());
        entidade.setIntervaloFim(request.getIntervaloFim());
        entidade.setDiasAtendimento(normalizarDias(request.getDiasAtendimento()));
        entidade.setAtivo(request.getAtivo() == null || request.getAtivo());
    }

    private void validarRegrasProfissional(ProfissionalAgendaRequestDTO request) {
        LocalTime inicio = request.getHorarioInicio();
        LocalTime fim = request.getHorarioFim();
        if (inicio == null || fim == null || !fim.isAfter(inicio)) {
            throw new BusinessException("O horário de fim deve ser posterior ao horário de início.");
        }

        LocalTime intInicio = request.getIntervaloInicio();
        LocalTime intFim = request.getIntervaloFim();
        if ((intInicio != null && intFim == null) || (intInicio == null && intFim != null)) {
            throw new BusinessException("Para configurar intervalo/almoço, informe horário de início e fim do intervalo.");
        }
        if (intInicio != null && intFim != null) {
            if (!intFim.isAfter(intInicio)) {
                throw new BusinessException("O fim do intervalo deve ser posterior ao início do intervalo.");
            }
            if (intInicio.isBefore(inicio) || intFim.isAfter(fim)) {
                throw new BusinessException("O intervalo/almoço deve estar dentro do horário de expediente.");
            }
        }

        if (request.getCorEventoGoogle() != null && !request.getCorEventoGoogle().isBlank()) {
            try {
                int cor = Integer.parseInt(request.getCorEventoGoogle().trim());
                if (cor < 1 || cor > 11) {
                    throw new BusinessException("A cor do evento Google deve estar entre '1' e '11'.");
                }
            } catch (NumberFormatException e) {
                throw new BusinessException("A cor do evento Google deve estar entre '1' e '11'.");
            }
        }

        normalizarDias(request.getDiasAtendimento());
    }

    public String normalizarDias(String diasRaw) {
        if (diasRaw == null || diasRaw.isBlank()) {
            throw new BusinessException("Informe ao menos um dia de atendimento (MON, TUE, WED, THU, FRI, SAT, SUN).");
        }
        Set<String> informados = Arrays.stream(diasRaw.split(","))
                .map(String::trim)
                .map(String::toUpperCase)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());

        if (informados.isEmpty()) {
            throw new BusinessException("Informe ao menos um dia de atendimento válido.");
        }
        for (String dia : informados) {
            if (!DIAS_VALIDOS.contains(dia)) {
                throw new BusinessException("Dia da semana inválido: '" + dia + "'. Use MON,TUE,WED,THU,FRI,SAT,SUN.");
            }
        }

        return DIAS_ORDEM.stream()
                .filter(informados::contains)
                .collect(Collectors.joining(","));
    }

    private ProfissionalAgendaResponseDTO toDTO(ProfissionalAgenda entity) {
        ProfissionalAgendaResponseDTO dto = new ProfissionalAgendaResponseDTO();
        dto.setId(entity.getId());
        dto.setAssistenteId(entity.getAssistente().getId());
        dto.setNome(entity.getNome());
        dto.setEspecialidade(entity.getEspecialidade());
        dto.setGoogleCalendarId(entity.getGoogleCalendarId());
        dto.setCorEventoGoogle(entity.getCorEventoGoogle());
        dto.setDuracaoMinutos(entity.getDuracaoMinutos());
        dto.setHorarioInicio(entity.getHorarioInicio());
        dto.setHorarioFim(entity.getHorarioFim());
        dto.setIntervaloInicio(entity.getIntervaloInicio());
        dto.setIntervaloFim(entity.getIntervaloFim());
        dto.setDiasAtendimento(entity.getDiasAtendimento());
        dto.setAtivo(entity.isAtivo());
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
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
