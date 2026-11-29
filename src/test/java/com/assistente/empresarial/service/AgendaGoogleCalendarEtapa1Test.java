package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import com.assistente.empresarial.enuns.StatusAgendamento;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.Agendamento;
import com.assistente.empresarial.model.AgendamentoAuditoria;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.ProfissionalAgenda;
import com.assistente.empresarial.repository.AgendamentoAuditoriaRepository;
import com.assistente.empresarial.repository.AgendamentoRepository;
import com.assistente.empresarial.repository.AssistenteRepository;
import com.assistente.empresarial.repository.ProfissionalAgendaRepository;
import com.assistente.empresarial.security.TenantContext;
import com.assistente.empresarial.security.TokenCryptoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AgendaGoogleCalendarEtapa1Test {

    private UUID empresaId;
    private UUID assistenteId;
    private UUID profissionalId;

    private AssistenteRepository assistenteRepository;
    private ProfissionalAgendaRepository profissionalRepository;
    private AgendamentoRepository agendamentoRepository;
    private AgendamentoAuditoriaRepository auditoriaRepository;
    private ObjectMapper objectMapper;
    private TokenCryptoService cryptoService;

    @BeforeEach
    void setUp() {
        empresaId = UUID.randomUUID();
        assistenteId = UUID.randomUUID();
        profissionalId = UUID.randomUUID();
        TenantContext.setTenantId(empresaId);

        assistenteRepository = mock(AssistenteRepository.class);
        profissionalRepository = mock(ProfissionalAgendaRepository.class);
        agendamentoRepository = mock(AgendamentoRepository.class);
        auditoriaRepository = mock(AgendamentoAuditoriaRepository.class);

        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        cryptoService = new TokenCryptoService("chave-de-teste-super-segura-aes-256-gcm-2026!", "");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void deveCriptografarEDescriptografarComAesGcmERejeitarChaveIncorreta() {
        String tokenOriginal = "ya29.a0AfH6SMB_token_secreto_google_calendar";
        String cifrado1 = cryptoService.encrypt(tokenOriginal);
        String cifrado2 = cryptoService.encrypt(tokenOriginal);

        assertNotNull(cifrado1);
        assertTrue(cifrado1.startsWith("v1:"));
        assertNotEquals(tokenOriginal, cifrado1);
        assertNotEquals(cifrado1, cifrado2, "IV aleatório deve produzir ciphertexts distintos");
        assertEquals(tokenOriginal, cryptoService.decrypt(cifrado1));
        assertEquals(tokenOriginal, cryptoService.decrypt(cifrado2));

        TokenCryptoService outraChave = new TokenCryptoService("outra-chave-completamente-diferente-2026!", "");
        assertThrows(IllegalStateException.class, () -> outraChave.decrypt(cifrado1));
    }

    @Test
    void deveGerarAuthUrlComStateAssinadoEValidarContraAdulteracao() {
        Assistente assistente = criarAssistenteBase(true, false);
        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId))
                .thenReturn(Optional.of(assistente));

        GoogleCalendarService googleService = new GoogleCalendarService(
                assistenteRepository,
                cryptoService,
                objectMapper,
                mock(HttpClient.class),
                "client-id-123",
                "client-secret-456",
                "http://localhost:8080/api/integracoes/google/callback",
                "segredo-hmac-para-state-oauth-google-calendar-2026",
                "http://localhost:5173"
        );

        String url = googleService.gerarAuthUrl(assistenteId, empresaId);
        assertTrue(url.contains("https://accounts.google.com/o/oauth2/v2/auth"));
        assertTrue(url.contains("access_type=offline"));
        assertTrue(url.contains("prompt=consent"));
        assertTrue(url.contains("calendar"));
        assertTrue(url.contains("userinfo.email"));

        String state = googleService.gerarStateAssinado(assistenteId, empresaId);
        GoogleCalendarService.OAuthStatePayload payload = googleService.validarStateAssinado(state);
        assertEquals(assistenteId, payload.assistenteId());
        assertEquals(empresaId, payload.empresaId());

        assertThrows(BusinessException.class, () -> googleService.validarStateAssinado(state + "tampered"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveRenovarAccessTokenAutomaticamenteQuandoExpirado() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> httpResponse = mock(HttpResponse.class);
        when(httpResponse.statusCode()).thenReturn(200);
        when(httpResponse.body()).thenReturn("{\"access_token\":\"novo-token-valido-123\",\"expires_in\":3600}");
        doReturn(httpResponse).when(httpClient).send(any(HttpRequest.class), any());

        Assistente assistente = criarAssistenteBase(true, true);
        assistente.setGoogleAccessToken(cryptoService.encrypt("token-antigo-expirado"));
        assistente.setGoogleRefreshToken(cryptoService.encrypt("refresh-token-valido"));
        assistente.setGoogleTokenExpiraEm(LocalDateTime.now().minusMinutes(5));

        when(assistenteRepository.save(any(Assistente.class))).thenAnswer(inv -> inv.getArgument(0));

        GoogleCalendarService googleService = new GoogleCalendarService(
                assistenteRepository,
                cryptoService,
                objectMapper,
                httpClient,
                "client-id-123",
                "client-secret-456",
                "http://localhost:8080/api/integracoes/google/callback",
                "segredo-hmac-para-state-oauth-google-calendar-2026",
                "http://localhost:5173"
        );

        String token = googleService.obterAccessTokenValido(assistente);
        assertEquals("novo-token-valido-123", token);
        assertEquals("novo-token-valido-123", cryptoService.decrypt(assistente.getGoogleAccessToken()));
        assertTrue(assistente.getGoogleTokenExpiraEm().isAfter(LocalDateTime.now().plusMinutes(50)));
        verify(assistenteRepository, times(1)).save(assistente);
    }

    @Test
    void deveCriarReagendarECancelarAgendamentoComTrilhaCompletaDeAuditoria() {
        Assistente assistente = criarAssistenteBase(true, true);
        ProfissionalAgenda prof = criarProfissionalBase(assistente);
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);

        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(prof));
        when(agendamentoRepository.findConflitosHorario(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(agendamentoRepository.existsByProtocolo(any())).thenReturn(false);
        when(googleMock.criarEvento(any(), any(), any())).thenReturn("gcal-evt-001");
        when(agendamentoRepository.save(any(Agendamento.class))).thenAnswer(inv -> {
            Agendamento a = inv.getArgument(0);
            if (a.getId() == null) a.setId(UUID.randomUUID());
            return a;
        });
        when(auditoriaRepository.save(any(AgendamentoAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));

        AgendamentoAuditoriaService auditService = new AgendamentoAuditoriaService(auditoriaRepository, objectMapper);
        AgendamentoService agendamentoService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                auditService,
                assistenteRepository,
                profissionalRepository,
                googleMock
        );

        // 1. Criar (Quinta-feira 2026-12-03 10:00)
        AgendamentoRequestDTO criarReq = new AgendamentoRequestDTO();
        criarReq.setProfissionalId(profissionalId);
        criarReq.setClienteNome("Maria Oliveira");
        criarReq.setClienteTelefone("(11) 99999-1234");
        criarReq.setDataHoraInicio(LocalDateTime.of(2026, 12, 3, 10, 0));

        AgendamentoResponseDTO criado = agendamentoService.criarAgendamento(assistenteId, criarReq, OrigemAgendamento.PAINEL_ADMIN);
        assertNotNull(criado.getProtocolo());
        assertTrue(criado.getProtocolo().startsWith("AGD-20261203-"));
        assertEquals("gcal-evt-001", criado.getGoogleEventId());
        assertEquals(StatusAgendamento.CONFIRMADO, criado.getStatus());

        // Prepara retorno para reagendar e cancelar
        Agendamento entidadeSalva = new Agendamento();
        entidadeSalva.setId(criado.getId());
        entidadeSalva.setEmpresaId(empresaId);
        entidadeSalva.setAssistente(assistente);
        entidadeSalva.setProfissional(prof);
        entidadeSalva.setProtocolo(criado.getProtocolo());
        entidadeSalva.setGoogleEventId("gcal-evt-001");
        entidadeSalva.setClienteNome("Maria Oliveira");
        entidadeSalva.setClienteTelefone("(11) 99999-1234");
        entidadeSalva.setDataHoraInicio(LocalDateTime.of(2026, 12, 3, 10, 0));
        entidadeSalva.setDataHoraFim(LocalDateTime.of(2026, 12, 3, 10, 30));
        entidadeSalva.setStatus(StatusAgendamento.CONFIRMADO);

        when(agendamentoRepository.findByIdAndEmpresaIdAndAssistenteId(criado.getId(), empresaId, assistenteId))
                .thenReturn(Optional.of(entidadeSalva));

        // 2. Reagendar para 14:00
        AgendamentoReagendarRequestDTO reagReq = new AgendamentoReagendarRequestDTO();
        reagReq.setNovaDataHoraInicio(LocalDateTime.of(2026, 12, 3, 14, 0));
        reagReq.setMotivo("Cliente pediu à tarde");

        AgendamentoResponseDTO reagendado = agendamentoService.reagendar(assistenteId, criado.getId(), reagReq, OrigemAgendamento.PAINEL_ADMIN);
        assertEquals(StatusAgendamento.REAGENDADO, reagendado.getStatus());
        assertEquals(LocalDateTime.of(2026, 12, 3, 14, 0), reagendado.getDataHoraInicio());

        // 3. Cancelar
        AgendamentoCancelarRequestDTO cancReq = new AgendamentoCancelarRequestDTO();
        cancReq.setMotivo("Imprevisto");

        AgendamentoResponseDTO cancelado = agendamentoService.cancelar(assistenteId, criado.getId(), cancReq, OrigemAgendamento.PAINEL_ADMIN);
        assertEquals(StatusAgendamento.CANCELADO, cancelado.getStatus());

        ArgumentCaptor<AgendamentoAuditoria> captor = ArgumentCaptor.forClass(AgendamentoAuditoria.class);
        verify(auditoriaRepository, times(3)).save(captor.capture());
        List<AgendamentoAuditoria> logs = captor.getAllValues();

        assertEquals(AcaoAuditoriaAgendamento.CRIADO, logs.get(0).getAcao());
        assertEquals(AcaoAuditoriaAgendamento.REAGENDADO, logs.get(1).getAcao());
        assertEquals(LocalDateTime.of(2026, 12, 3, 10, 0), logs.get(1).getDataHoraAnteriorInicio());
        assertEquals(LocalDateTime.of(2026, 12, 3, 14, 0), logs.get(1).getDataHoraNovaInicio());
        assertEquals(AcaoAuditoriaAgendamento.CANCELADO, logs.get(2).getAcao());
    }

    @Test
    void deveAuditarErroIntegracaoQuandoGoogleCalendarFalhar() {
        Assistente assistente = criarAssistenteBase(true, true);
        ProfissionalAgenda prof = criarProfissionalBase(assistente);
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);

        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(prof));
        when(agendamentoRepository.findConflitosHorario(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(agendamentoRepository.existsByProtocolo(any())).thenReturn(false);
        when(googleMock.criarEvento(any(), any(), any())).thenThrow(new BusinessException("Google API 503 indisponível"));
        when(auditoriaRepository.save(any(AgendamentoAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));

        AgendamentoAuditoriaService auditService = new AgendamentoAuditoriaService(auditoriaRepository, objectMapper);
        AgendamentoService agendamentoService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                auditService,
                assistenteRepository,
                profissionalRepository,
                googleMock
        );

        AgendamentoRequestDTO criarReq = new AgendamentoRequestDTO();
        criarReq.setProfissionalId(profissionalId);
        criarReq.setClienteNome("Carlos Souza");
        criarReq.setClienteTelefone("(11) 98888-0000");
        criarReq.setDataHoraInicio(LocalDateTime.of(2026, 12, 3, 11, 0));

        assertThrows(BusinessException.class,
                () -> agendamentoService.criarAgendamento(assistenteId, criarReq, OrigemAgendamento.IA_CHAT));

        ArgumentCaptor<AgendamentoAuditoria> captor = ArgumentCaptor.forClass(AgendamentoAuditoria.class);
        verify(auditoriaRepository, times(1)).save(captor.capture());
        AgendamentoAuditoria erroAudit = captor.getValue();

        assertNull(erroAudit.getAgendamentoId());
        assertEquals(AcaoAuditoriaAgendamento.ERRO_INTEGRACAO, erroAudit.getAcao());
        assertEquals(OrigemAgendamento.IA_CHAT, erroAudit.getOrigem());
        assertTrue(erroAudit.getDetalhesJson().contains("Google API 503"));
    }

    @Test
    void deveBloquearAgendamentoQuandoAgendaDesativadaNoAssistente() {
        Assistente assistente = criarAssistenteBase(false, false);
        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));

        AgendamentoService agendamentoService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                new AgendamentoAuditoriaService(auditoriaRepository, objectMapper),
                assistenteRepository,
                profissionalRepository,
                mock(GoogleCalendarService.class)
        );

        AgendamentoRequestDTO req = new AgendamentoRequestDTO();
        req.setProfissionalId(profissionalId);
        req.setClienteNome("Teste");
        req.setClienteTelefone("11999999999");
        req.setDataHoraInicio(LocalDateTime.of(2026, 12, 3, 10, 0));

        assertThrows(BusinessException.class,
                () -> agendamentoService.criarAgendamento(assistenteId, req, OrigemAgendamento.PAINEL_ADMIN));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveCriarSubAgendaSecundariaNoGoogleEAplicarCorNaBarraLateral() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> createResp = mock(HttpResponse.class);
        when(createResp.statusCode()).thenReturn(200);
        when(createResp.body()).thenReturn("{\"id\":\"sub-ruan@group.calendar.google.com\",\"summary\":\"Dr. Ruan — Pediatria\",\"timeZone\":\"America/Sao_Paulo\"}");

        HttpResponse<String> patchResp = mock(HttpResponse.class);
        when(patchResp.statusCode()).thenReturn(200);
        when(patchResp.body()).thenReturn("{\"id\":\"sub-ruan@group.calendar.google.com\",\"backgroundColor\":\"#33B679\",\"selected\":true}");

        doReturn(createResp, patchResp).when(httpClient).send(any(HttpRequest.class), any());

        Assistente assistente = criarAssistenteBase(true, true);
        GoogleCalendarService googleService = new GoogleCalendarService(
                assistenteRepository,
                cryptoService,
                objectMapper,
                httpClient,
                "client-id-123",
                "client-secret-456",
                "http://localhost:8080/api/integracoes/google/callback",
                "segredo-hmac-para-state-oauth-google-calendar-2026",
                "http://localhost:5173"
        );

        GoogleCalendarItemDTO criado = googleService.criarCalendarioSecundario(assistente, "Dr. Ruan", "Pediatria", "2");

        assertEquals("sub-ruan@group.calendar.google.com", criado.getId());
        assertEquals("Dr. Ruan — Pediatria", criado.getSummary());
        assertEquals("#33B679", criado.getBackgroundColor());
        assertFalse(criado.isPrimary());

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(2)).send(reqCaptor.capture(), any());
        assertEquals("POST", reqCaptor.getAllValues().get(0).method());
        assertTrue(reqCaptor.getAllValues().get(0).uri().toString().endsWith("/calendar/v3/calendars"));
        assertEquals("PATCH", reqCaptor.getAllValues().get(1).method());
        assertTrue(reqCaptor.getAllValues().get(1).uri().toString().contains("/users/me/calendarList/"));
        assertTrue(reqCaptor.getAllValues().get(1).uri().toString().contains("colorRgbFormat=true"));
    }

    @Test
    void deveCriarProfissionalComSubAgendaAutomaticaEMigrarProfissionalExistente() {
        Assistente assistente = criarAssistenteBase(true, true);
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);
        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(googleMock.criarCalendarioSecundario(assistente, "Dra. Ana", "Cardiologia", "7"))
                .thenReturn(new GoogleCalendarItemDTO("ana-cal@group.calendar.google.com", "Dra. Ana — Cardiologia", false, "owner", "#039BE5", "America/Sao_Paulo"));
        when(profissionalRepository.save(any(ProfissionalAgenda.class))).thenAnswer(inv -> {
            ProfissionalAgenda p = inv.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            return p;
        });

        ProfissionalAgendaService profService = new ProfissionalAgendaService(
                profissionalRepository,
                assistenteRepository,
                googleMock
        );

        ProfissionalAgendaRequestDTO req = new ProfissionalAgendaRequestDTO();
        req.setNome("Dra. Ana");
        req.setEspecialidade("Cardiologia");
        req.setCriarAgendaGoogleAutomatica(true);
        req.setCorEventoGoogle("7");
        req.setDuracaoMinutos(30);
        req.setHorarioInicio(LocalTime.of(8, 0));
        req.setHorarioFim(LocalTime.of(17, 0));
        req.setDiasAtendimento("MON,TUE,WED,THU,FRI");

        ProfissionalAgendaResponseDTO criada = profService.criar(assistenteId, req);
        assertEquals("ana-cal@group.calendar.google.com", criada.getGoogleCalendarId());

        // Agora migra profissional existente em primary para agenda dedicada
        ProfissionalAgenda existente = criarProfissionalBase(assistente);
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(existente));
        when(googleMock.criarCalendarioSecundario(assistente, "Dr. João Silva", "Clínica Geral", "2"))
                .thenReturn(new GoogleCalendarItemDTO("joao-cal@group.calendar.google.com", "Dr. João Silva — Clínica Geral", false, "owner", "#33B679", "America/Sao_Paulo"));

        ProfissionalAgendaResponseDTO migrado = profService.criarAgendaDedicadaNoGoogle(assistenteId, profissionalId);
        assertEquals("joao-cal@group.calendar.google.com", migrado.getGoogleCalendarId());
    }

    private Assistente criarAssistenteBase(boolean agendaAtiva, boolean googleConectado) {
        Assistente a = new Assistente();
        a.setId(assistenteId);
        a.setEmpresaId(empresaId);
        a.setNome("Assistente Clínica");
        a.setSlug("clinica");
        a.setAgendaAtiva(agendaAtiva);
        a.setFusoHorario("America/Sao_Paulo");
        if (googleConectado) {
            a.setGoogleRefreshToken(cryptoService.encrypt("refresh-valido"));
            a.setGoogleAccessToken(cryptoService.encrypt("access-valido"));
            a.setGoogleTokenExpiraEm(LocalDateTime.now().plusHours(1));
            a.setGoogleEmailConectado("clinica@gmail.com");
        }
        return a;
    }

    private ProfissionalAgenda criarProfissionalBase(Assistente assistente) {
        ProfissionalAgenda p = new ProfissionalAgenda();
        p.setId(profissionalId);
        p.setEmpresaId(empresaId);
        p.setAssistente(assistente);
        p.setNome("Dr. João Silva");
        p.setEspecialidade("Clínica Geral");
        p.setGoogleCalendarId("primary");
        p.setCorEventoGoogle("2");
        p.setDuracaoMinutos(30);
        p.setHorarioInicio(LocalTime.of(8, 0));
        p.setHorarioFim(LocalTime.of(18, 0));
        p.setIntervaloInicio(LocalTime.of(12, 0));
        p.setIntervaloFim(LocalTime.of(13, 0));
        p.setDiasAtendimento("MON,TUE,WED,THU,FRI");
        p.setAtivo(true);
        return p;
    }
}
