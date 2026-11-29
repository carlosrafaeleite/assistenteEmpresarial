package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.AgentExecutionResult;
import com.assistente.empresarial.enuns.AcaoAuditoriaAgendamento;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import com.assistente.empresarial.enuns.StatusAgendamento;
import com.assistente.empresarial.exception.BusinessException;
import com.assistente.empresarial.model.*;
import com.assistente.empresarial.repository.*;
import com.assistente.empresarial.security.TenantContext;
import com.assistente.empresarial.security.TokenCryptoService;
import com.assistente.empresarial.service.tool.EnterpriseTool;
import com.assistente.empresarial.service.tool.EnterpriseToolRegistry;
import com.assistente.empresarial.service.tool.ToolExecutionEngine;
import com.assistente.empresarial.service.tool.agenda.AgendaToolsFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AgendaAiToolsEtapa2Test {

    private UUID empresaId;
    private UUID assistenteId;
    private UUID profissionalId;
    private UUID conversaId;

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
        conversaId = UUID.randomUUID();

        // Importante: simular chat público anônimo onde TenantContext é null!
        TenantContext.clear();

        assistenteRepository = mock(AssistenteRepository.class);
        profissionalRepository = mock(ProfissionalAgendaRepository.class);
        agendamentoRepository = mock(AgendamentoRepository.class);
        auditoriaRepository = mock(AgendamentoAuditoriaRepository.class);

        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        cryptoService = new TokenCryptoService("chave-teste-etapa2-aes-256-gcm-segura-2026!", "");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void deveAtivarToolsCondicionalmenteApenasQuandoAgendaAtivaEHaProfissionalAtivo() {
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);
        when(googleMock.resolverZoneId(any())).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
        AgendamentoService agdService = mock(AgendamentoService.class);
        AgendaToolsFactory factory = new AgendaToolsFactory(profissionalRepository, agdService, googleMock, objectMapper);

        // 1. agendaAtiva = false -> nenhuma tool
        Assistente semAgenda = criarAssistente(false, false);
        assertTrue(factory.criarFerramentasSeAtivo(semAgenda, empresaId, conversaId).isEmpty());

        // 2. agendaAtiva = true, mas sem profissionais ativos -> nenhuma tool
        Assistente comAgenda = criarAssistente(true, true);
        when(profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId))
                .thenReturn(List.of());
        assertTrue(factory.criarFerramentasSeAtivo(comAgenda, empresaId, conversaId).isEmpty());

        // 3. agendaAtiva = true e profissional ativo -> exatamente as 6 tools esperadas
        ProfissionalAgenda prof = criarProfissional(comAgenda);
        when(profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId))
                .thenReturn(List.of(prof));

        List<EnterpriseTool> tools = factory.criarFerramentasSeAtivo(comAgenda, empresaId, conversaId);
        assertEquals(6, tools.size());
        Set<String> nomes = new HashSet<>();
        tools.forEach(t -> nomes.add(t.getName()));
        assertEquals(Set.of(
                "listarProfissionais",
                "consultarHorariosDisponiveis",
                "agendarConsulta",
                "buscarAgendamentosCliente",
                "reagendarConsulta",
                "cancelarConsulta"
        ), nomes);
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveConsultarEventosViaEventsListSingleEventsEEnviarExtendedPropertiesPrivate() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> listResp = mock(HttpResponse.class);
        when(listResp.statusCode()).thenReturn(200);
        when(listResp.body()).thenReturn("""
                {
                  "items": [
                    {
                      "id": "evt-ocupado-1",
                      "status": "confirmed",
                      "start": { "dateTime": "2026-12-03T10:00:00-03:00" },
                      "end":   { "dateTime": "2026-12-03T10:30:00-03:00" }
                    },
                    {
                      "id": "evt-cancelado",
                      "status": "cancelled",
                      "start": { "dateTime": "2026-12-03T11:00:00-03:00" },
                      "end":   { "dateTime": "2026-12-03T11:30:00-03:00" }
                    },
                    {
                      "id": "evt-transparente",
                      "status": "confirmed",
                      "transparency": "transparent",
                      "start": { "dateTime": "2026-12-03T14:00:00-03:00" },
                      "end":   { "dateTime": "2026-12-03T14:30:00-03:00" }
                    },
                    {
                      "id": "evt-ignorado-proprio",
                      "status": "confirmed",
                      "start": { "dateTime": "2026-12-03T15:00:00-03:00" },
                      "end":   { "dateTime": "2026-12-03T15:30:00-03:00" }
                    }
                  ]
                }
                """);

        HttpResponse<String> createResp = mock(HttpResponse.class);
        when(createResp.statusCode()).thenReturn(200);
        when(createResp.body()).thenReturn("{\"id\":\"gcal-evt-novo\"}");

        doReturn(listResp, createResp).when(httpClient).send(any(HttpRequest.class), any());

        Assistente assistente = criarAssistente(true, true);
        ProfissionalAgenda prof = criarProfissional(assistente);

        GoogleCalendarService googleService = new GoogleCalendarService(
                assistenteRepository,
                cryptoService,
                objectMapper,
                httpClient,
                "client-id",
                "client-secret",
                "http://localhost:8080/api/integracoes/google/callback",
                "state-secret-super-seguro-hmac-2026-abcdef",
                "http://localhost:5173"
        );

        // 1. Verifica events.list com singleEvents=true
        List<GoogleCalendarService.IntervaloOcupado> ocupados = googleService.consultarIntervalosOcupados(
                assistente,
                prof.getGoogleCalendarId(),
                LocalDateTime.of(2026, 12, 3, 8, 0),
                LocalDateTime.of(2026, 12, 3, 18, 0),
                "evt-ignorado-proprio"
        );
        assertEquals(1, ocupados.size());
        assertEquals(LocalDateTime.of(2026, 12, 3, 10, 0), ocupados.get(0).inicio());
        assertEquals(LocalDateTime.of(2026, 12, 3, 10, 30), ocupados.get(0).fim());

        // 2. Verifica criarEvento enviando extendedProperties.private e colorId
        Agendamento agd = new Agendamento();
        agd.setProtocolo("AGD-20261203-7777");
        agd.setClienteNome("Ana Costa");
        agd.setClienteTelefone("(11) 98888-7777");
        agd.setDataHoraInicio(LocalDateTime.of(2026, 12, 3, 15, 0));
        agd.setDataHoraFim(LocalDateTime.of(2026, 12, 3, 15, 30));

        String eventId = googleService.criarEvento(assistente, prof, agd);
        assertEquals("gcal-evt-novo", eventId);

        ArgumentCaptor<HttpRequest> reqCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(2)).send(reqCaptor.capture(), any());

        HttpRequest listReq = reqCaptor.getAllValues().get(0);
        assertTrue(listReq.uri().toString().contains("/events?singleEvents=true"));

        HttpRequest postReq = reqCaptor.getAllValues().get(1);
        String bodyStr = lerBodyHttpRequest(postReq);
        JsonNode bodyJson = objectMapper.readTree(bodyStr);
        assertEquals("7", bodyJson.path("colorId").asText());
        assertEquals("AGD-20261203-7777", bodyJson.path("extendedProperties").path("private").path("aifast_protocolo").asText());
        assertEquals("(11) 98888-7777", bodyJson.path("extendedProperties").path("private").path("cliente_telefone").asText());
        assertEquals(profissionalId.toString(), bodyJson.path("extendedProperties").path("private").path("profissional_id").asText());
    }

    @Test
    void deveExecutarFluxoCompletoDas6ToolsViaIaChatComAuditoriaESessaoChatId() throws Exception {
        Assistente assistente = criarAssistente(true, true);
        ProfissionalAgenda prof = criarProfissional(assistente);
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);
        when(googleMock.resolverZoneId(any())).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
        when(googleMock.consultarIntervalosOcupados(any(), any(), any(), any(), any()))
                .thenReturn(List.of(new GoogleCalendarService.IntervaloOcupado(
                        LocalDateTime.of(2026, 12, 3, 10, 0),
                        LocalDateTime.of(2026, 12, 3, 10, 30)
                )));
        when(googleMock.criarEvento(any(), any(), any())).thenReturn("gcal-ia-123");

        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId))
                .thenReturn(List.of(prof));
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(prof));
        when(agendamentoRepository.findConflitosHorario(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(agendamentoRepository.existsByProtocolo(any())).thenReturn(false);

        List<Agendamento> bancoAgendamentos = new ArrayList<>();
        when(agendamentoRepository.save(any(Agendamento.class))).thenAnswer(inv -> {
            Agendamento a = inv.getArgument(0);
            if (a.getId() == null) a.setId(UUID.randomUUID());
            bancoAgendamentos.removeIf(x -> x.getId().equals(a.getId()));
            bancoAgendamentos.add(a);
            return a;
        });
        when(agendamentoRepository.findByEmpresaIdAndAssistenteIdAndStatusNotOrderByDataHoraInicioAsc(
                empresaId, assistenteId, StatusAgendamento.CANCELADO))
                .thenAnswer(inv -> bancoAgendamentos.stream().filter(a -> a.getStatus() != StatusAgendamento.CANCELADO).toList());
        when(agendamentoRepository.findByProtocoloIgnoreCaseAndEmpresaIdAndAssistenteId(anyString(), eq(empresaId), eq(assistenteId)))
                .thenAnswer(inv -> {
                    String proto = inv.getArgument(0);
                    return bancoAgendamentos.stream().filter(a -> a.getProtocolo().equalsIgnoreCase(proto)).findFirst();
                });
        when(agendamentoRepository.findByIdAndEmpresaIdAndAssistenteId(any(UUID.class), eq(empresaId), eq(assistenteId)))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    return bancoAgendamentos.stream().filter(a -> a.getId().equals(id)).findFirst();
                });
        when(auditoriaRepository.save(any(AgendamentoAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));

        AgendamentoAuditoriaService auditService = new AgendamentoAuditoriaService(auditoriaRepository, objectMapper);
        AgendamentoService agdService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                auditService,
                assistenteRepository,
                profissionalRepository,
                googleMock
        );
        AgendaToolsFactory factory = new AgendaToolsFactory(profissionalRepository, agdService, googleMock, objectMapper);

        List<EnterpriseTool> tools = factory.criarFerramentasSeAtivo(assistente, empresaId, conversaId);
        Map<String, EnterpriseTool> byName = new HashMap<>();
        tools.forEach(t -> byName.put(t.getName(), t));

        // 1. listarProfissionais
        JsonNode profJson = objectMapper.readTree(byName.get("listarProfissionais").execute("{}"));
        assertEquals(1, profJson.path("total").asInt());
        assertEquals("Dr. João Silva", profJson.path("profissionais").get(0).path("nome").asText());

        // 2. consultarHorariosDisponiveis (10:00 ocupado no Google e 12:00 almoço não devem aparecer)
        JsonNode slotsJson = objectMapper.readTree(byName.get("consultarHorariosDisponiveis").execute(
                "{\"profissionalId\":\"" + profissionalId + "\",\"dataIso\":\"2026-12-03\"}"
        ));
        assertTrue(slotsJson.path("sucesso").asBoolean());
        String slotsStr = slotsJson.toString();
        assertFalse(slotsStr.contains("\"inicioIso\":\"2026-12-03T10:00\""), "Horário ocupado no Google Calendar deve ser descontado");
        assertFalse(slotsStr.contains("\"inicioIso\":\"2026-12-03T12:00\""), "Horário de almoço deve ser descontado");
        assertTrue(slotsStr.contains("\"inicioIso\":\"2026-12-03T11:00\""));

        // 3. agendarConsulta (testa também fallback por nome do profissional e sem conflito às 11:00)
        JsonNode agdJson = objectMapper.readTree(byName.get("agendarConsulta").execute("""
                {
                  "profissionalId": "Dr. João Silva",
                  "dataHoraInicioIso": "2026-12-03T11:00",
                  "clienteNome": "Pedro Alves",
                  "clienteTelefone": "(11) 97777-6666",
                  "observacoes": "Primeira consulta"
                }
                """));
        assertTrue(agdJson.path("sucesso").asBoolean());
        String protocolo = agdJson.path("protocolo").asText();
        assertTrue(protocolo.startsWith("AGD-20261203-"));

        // 4. buscarAgendamentosCliente (com telefone sem formatação + DDI 55)
        JsonNode buscaJson = objectMapper.readTree(byName.get("buscarAgendamentosCliente").execute(
                "{\"clienteTelefone\":\"5511977776666\"}"
        ));
        assertTrue(buscaJson.path("sucesso").asBoolean());
        assertEquals(1, buscaJson.path("total").asInt());
        assertEquals(protocolo, buscaJson.path("agendamentos").get(0).path("protocolo").asText());

        // 5. reagendarConsulta por protocolo para 14:00
        JsonNode reagJson = objectMapper.readTree(byName.get("reagendarConsulta").execute(
                "{\"protocoloOuId\":\"" + protocolo + "\",\"novaDataHoraInicioIso\":\"2026-12-03T14:00\",\"motivo\":\"Mudança de horário\"}"
        ));
        assertTrue(reagJson.path("sucesso").asBoolean());
        assertEquals("REAGENDADO", reagJson.path("status").asText());
        verify(googleMock, times(1)).atualizarEvento(any(), any(), any());

        // 6. cancelarConsulta por protocolo
        JsonNode cancJson = objectMapper.readTree(byName.get("cancelarConsulta").execute(
                "{\"protocoloOuId\":\"" + protocolo + "\",\"motivo\":\"Viagem de trabalho\"}"
        ));
        assertTrue(cancJson.path("sucesso").asBoolean());
        assertEquals("CANCELADO", cancJson.path("status").asText());
        verify(googleMock, times(1)).cancelarEvento(any(), any(), eq("gcal-ia-123"));

        // Verifica trilha completa de auditoria com origem = IA_CHAT e sessaoChatId = conversaId
        ArgumentCaptor<AgendamentoAuditoria> auditCaptor = ArgumentCaptor.forClass(AgendamentoAuditoria.class);
        verify(auditoriaRepository, times(3)).save(auditCaptor.capture());
        List<AgendamentoAuditoria> audits = auditCaptor.getAllValues();

        assertEquals(AcaoAuditoriaAgendamento.CRIADO, audits.get(0).getAcao());
        assertEquals(OrigemAgendamento.IA_CHAT, audits.get(0).getOrigem());
        assertEquals(conversaId.toString(), audits.get(0).getSessaoChatId());

        assertEquals(AcaoAuditoriaAgendamento.REAGENDADO, audits.get(1).getAcao());
        assertEquals(OrigemAgendamento.IA_CHAT, audits.get(1).getOrigem());
        assertEquals(LocalDateTime.of(2026, 12, 3, 11, 0), audits.get(1).getDataHoraAnteriorInicio());
        assertEquals(LocalDateTime.of(2026, 12, 3, 14, 0), audits.get(1).getDataHoraNovaInicio());

        assertEquals(AcaoAuditoriaAgendamento.CANCELADO, audits.get(2).getAcao());
        assertEquals(OrigemAgendamento.IA_CHAT, audits.get(2).getOrigem());
        assertTrue(audits.get(2).getDetalhesJson().contains("Viagem de trabalho"));
    }

    @Test
    void deveAuditarErroIntegracaoERetornarMensagemClaraParaIaQuandoGoogleFalhar() throws Exception {
        Assistente assistente = criarAssistente(true, true);
        ProfissionalAgenda prof = criarProfissional(assistente);
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);
        when(googleMock.resolverZoneId(any())).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
        when(googleMock.consultarIntervalosOcupados(any(), any(), any(), any(), any())).thenReturn(List.of());
        when(googleMock.criarEvento(any(), any(), any())).thenThrow(new BusinessException("Quota Google excedida"));

        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId))
                .thenReturn(List.of(prof));
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(prof));
        when(agendamentoRepository.findConflitosHorario(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(agendamentoRepository.existsByProtocolo(any())).thenReturn(false);
        when(auditoriaRepository.save(any(AgendamentoAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));

        AgendamentoService agdService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                new AgendamentoAuditoriaService(auditoriaRepository, objectMapper),
                assistenteRepository,
                profissionalRepository,
                googleMock
        );
        AgendaToolsFactory factory = new AgendaToolsFactory(profissionalRepository, agdService, googleMock, objectMapper);
        EnterpriseTool agendarTool = factory.criarFerramentasSeAtivo(assistente, empresaId, conversaId)
                .stream().filter(t -> t.getName().equals("agendarConsulta")).findFirst().orElseThrow();

        JsonNode resp = objectMapper.readTree(agendarTool.execute("""
                {
                  "profissionalId": "%s",
                  "dataHoraInicioIso": "2026-12-03T11:00",
                  "clienteNome": "Lucas Mendes",
                  "clienteTelefone": "11999991111"
                }
                """.formatted(profissionalId)));

        assertFalse(resp.path("sucesso").asBoolean());
        assertTrue(resp.path("erro").asText().contains("Quota Google excedida"));

        ArgumentCaptor<AgendamentoAuditoria> captor = ArgumentCaptor.forClass(AgendamentoAuditoria.class);
        verify(auditoriaRepository, times(1)).save(captor.capture());
        assertEquals(AcaoAuditoriaAgendamento.ERRO_INTEGRACAO, captor.getValue().getAcao());
        assertEquals(OrigemAgendamento.IA_CHAT, captor.getValue().getOrigem());
        assertEquals(conversaId.toString(), captor.getValue().getSessaoChatId());
    }

    @Test
    void deveExecutarLoopDeFunctionCallingComScopedToolsNoToolAgentService() {
        ChatLanguageModel llmMock = mock(ChatLanguageModel.class);
        EnterpriseToolRegistry globalRegistry = new EnterpriseToolRegistry(List.of());
        ToolExecutionEngine engine = new ToolExecutionEngine(globalRegistry);
        ToolAgentService agentService = new ToolAgentService(llmMock, globalRegistry, engine);

        EnterpriseTool fakeListar = new EnterpriseTool() {
            @Override public String getName() { return "listarProfissionais"; }
            @Override public String getDescription() { return "Lista profissionais"; }
            @Override public dev.langchain4j.agent.tool.ToolSpecification getSpecification() {
                return dev.langchain4j.agent.tool.ToolSpecification.builder().name(getName()).description(getDescription()).build();
            }
            @Override public String execute(String jsonArguments) {
                return "{\"profissionais\":[{\"nome\":\"Dr. João Silva\"}]}";
            }
        };

        ToolExecutionRequest toolCall = ToolExecutionRequest.builder()
                .id("call-1")
                .name("listarProfissionais")
                .arguments("{}")
                .build();

        when(llmMock.generate(ArgumentMatchers.<ChatMessage>anyList(), ArgumentMatchers.<ToolSpecification>anyList()))
                .thenReturn(Response.from(AiMessage.from(toolCall)))
                .thenReturn(Response.from(AiMessage.from("Temos o Dr. João Silva disponível!")));

        AgentExecutionResult result = agentService.runAgentLoop(
                List.of(UserMessage.from("Quais médicos atendem?")),
                List.of(fakeListar)
        );

        assertEquals("Temos o Dr. João Silva disponível!", result.getFinalResponse());
        assertEquals(List.of("listarProfissionais"), result.getExecutedTools());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveInjetarRegrasDeAgendaCondicionalmenteNoPromptENaoDispararTransbordoAoInformarWhatsapp() {
        EmbeddingStore<TextSegment> embeddingStoreMock = mock(EmbeddingStore.class);
        ChatService chatService = new ChatService(
                mock(EmpresaRepository.class),
                assistenteRepository,
                mock(ConversaRepository.class),
                mock(MensagemRepository.class),
                mock(ChatLanguageModel.class),
                mock(EmbeddingModel.class),
                embeddingStoreMock,
                mock(PasswordEncoder.class)
        );

        Empresa empresa = new Empresa();
        empresa.setId(empresaId);
        empresa.setNome("Clínica Saúde");

        Assistente assistente = criarAssistente(true, true);

        String promptComAgenda = chatService.montarPromptSistema(empresa, assistente, "", true);
        assertTrue(promptComAgenda.contains("MÓDULO DE AGENDAMENTO ATIVO"));
        assertTrue(promptComAgenda.contains("consultarHorariosDisponiveis"));
        assertTrue(promptComAgenda.contains("código de protocolo"));

        String promptSemAgenda = chatService.montarPromptSistema(empresa, assistente, "", false);
        assertFalse(promptSemAgenda.contains("MÓDULO DE AGENDAMENTO ATIVO"));

        // Informar o próprio número de WhatsApp durante agendamento NÃO deve acionar transbordo humano
        assertFalse(chatService.checarSolicitacaoHumano("Meu nome é João e meu WhatsApp é (11) 99999-8888"));
        assertFalse(chatService.checarSolicitacaoHumano("Whatsapp: 11988887777"));

        // Pedir atendimento humano / falar no WhatsApp CONTINUA acionando transbordo normalmente
        assertTrue(chatService.checarSolicitacaoHumano("Quero falar no WhatsApp com um atendente"));
        assertTrue(chatService.checarSolicitacaoHumano("Quero ir para o whatsapp"));
        assertTrue(chatService.checarSolicitacaoHumano("Quero falar com humano"));
    }

    @Test
    void deveIncluirProfissionaisNoPromptETratarChamadaPrematuraDeAgendarConsulta() throws Exception {
        Assistente assistente = criarAssistente(true, true);
        ProfissionalAgenda prof = criarProfissional(assistente);
        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);
        when(googleMock.resolverZoneId(any())).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
        when(googleMock.consultarIntervalosOcupados(any(), any(), any(), any(), any())).thenReturn(List.of());

        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId))
                .thenReturn(List.of(prof));
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(prof));
        when(agendamentoRepository.findConflitosHorario(any(), any(), any(), any(), any(), any())).thenReturn(List.of());

        AgendamentoService agdService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                new AgendamentoAuditoriaService(auditoriaRepository, objectMapper),
                assistenteRepository,
                profissionalRepository,
                googleMock
        );
        AgendaToolsFactory factory = new AgendaToolsFactory(profissionalRepository, agdService, googleMock, objectMapper);

        // 1. Resumo para o prompt contém nome, especialidade e ID
        String resumo = factory.descreverProfissionaisParaPrompt(empresaId, assistenteId);
        assertTrue(resumo.contains("Dr. João Silva"));
        assertTrue(resumo.contains("Clínica Geral"));
        assertTrue(resumo.contains(profissionalId.toString()));

        List<EnterpriseTool> tools = factory.criarFerramentasSeAtivo(assistente, empresaId, conversaId);
        Map<String, EnterpriseTool> byName = new HashMap<>();
        tools.forEach(t -> byName.put(t.getName(), t));

        // 2. Chamada prematura de agendarConsulta sem argumentos devolve profissionaisDisponiveis e orientação clara
        JsonNode prematuro = objectMapper.readTree(byName.get("agendarConsulta").execute("{}"));
        assertFalse(prematuro.path("sucesso").asBoolean());
        assertEquals(1, prematuro.path("profissionaisDisponiveis").size());
        assertEquals("Dr. João Silva", prematuro.path("profissionaisDisponiveis").get(0).path("nome").asText());
        assertTrue(prematuro.path("orientacao").asText().contains("profissionaisDisponiveis"));

        // 3. consultarHorariosDisponiveis resolve automaticamente quando há apenas 1 profissional ativo
        JsonNode slots = objectMapper.readTree(byName.get("consultarHorariosDisponiveis").execute("{\"dataIso\":\"2026-12-03\"}"));
        assertTrue(slots.path("sucesso").asBoolean());
        assertEquals(profissionalId.toString(), slots.path("profissionalId").asText());
        assertTrue(slots.path("totalDisponiveis").asInt() > 0);
    }

    @Test
    void deveAceitarNomeComPontuacaoEDatasFlexiveisDaLlmAoAgendar() throws Exception {
        Assistente assistente = criarAssistente(true, true);
        ProfissionalAgenda prof = criarProfissional(assistente);
        prof.setNome("Dr Ruan"); // sem ponto, como cadastrado no painel
        prof.setEspecialidade("Pediatria");

        GoogleCalendarService googleMock = mock(GoogleCalendarService.class);
        when(googleMock.resolverZoneId(any())).thenReturn(java.time.ZoneId.of("America/Sao_Paulo"));
        when(googleMock.consultarIntervalosOcupados(any(), any(), any(), any(), any())).thenReturn(List.of());
        when(googleMock.criarEvento(any(), any(), any())).thenReturn("gcal-evt-flex");

        when(assistenteRepository.findByIdAndEmpresaId(assistenteId, empresaId)).thenReturn(Optional.of(assistente));
        when(profissionalRepository.findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId))
                .thenReturn(List.of(prof));
        when(profissionalRepository.findByIdAndEmpresaIdAndAssistenteId(profissionalId, empresaId, assistenteId))
                .thenReturn(Optional.of(prof));
        when(agendamentoRepository.findConflitosHorario(any(), any(), any(), any(), any(), any())).thenReturn(List.of());
        when(agendamentoRepository.existsByProtocolo(any())).thenReturn(false);
        when(agendamentoRepository.save(any(Agendamento.class))).thenAnswer(inv -> {
            Agendamento a = inv.getArgument(0);
            if (a.getId() == null) a.setId(UUID.randomUUID());
            return a;
        });
        when(auditoriaRepository.save(any(AgendamentoAuditoria.class))).thenAnswer(inv -> inv.getArgument(0));

        AgendamentoService agdService = new AgendamentoService(
                agendamentoRepository,
                auditoriaRepository,
                new AgendamentoAuditoriaService(auditoriaRepository, objectMapper),
                assistenteRepository,
                profissionalRepository,
                googleMock
        );
        AgendaToolsFactory factory = new AgendaToolsFactory(profissionalRepository, agdService, googleMock, objectMapper);
        EnterpriseTool agendarTool = factory.criarFerramentasSeAtivo(assistente, empresaId, conversaId)
                .stream().filter(t -> t.getName().equals("agendarConsulta")).findFirst().orElseThrow();

        // Testa "Dr. Ruan" (com ponto) + hora com 1 dígito ("2026-12-03T9:00")
        JsonNode resp1 = objectMapper.readTree(agendarTool.execute("""
                {
                  "profissionalId": "Dr. Ruan",
                  "dataHoraInicioIso": "2026-12-03T9:00",
                  "clienteNome": "Carlos",
                  "clienteTelefone": "12997353844"
                }
                """));
        assertTrue(resp1.path("sucesso").asBoolean(), "Deveria agendar com 'Dr. Ruan' e '2026-12-03T9:00': " + resp1);
        assertEquals("03/12/2026 09:00", resp1.path("dataHoraInicio").asText());

        // Testa formato brasileiro "03/12/2026 10:00"
        JsonNode resp2 = objectMapper.readTree(agendarTool.execute("""
                {
                  "profissionalId": "Dr. Ruan",
                  "dataHoraInicioIso": "03/12/2026 10:00",
                  "clienteNome": "Carlos",
                  "clienteTelefone": "12997353844"
                }
                """));
        assertTrue(resp2.path("sucesso").asBoolean(), "Deveria agendar com formato BR '03/12/2026 10:00': " + resp2);
        assertEquals("03/12/2026 10:00", resp2.path("dataHoraInicio").asText());

        // Testa sufixo 'Z' vindo de LLM (ex: "2026-11-30T08:00:00Z"): deve manter 08:00 local e NÃO deslocar para 05:00
        JsonNode resp3 = objectMapper.readTree(agendarTool.execute("""
                {
                  "profissionalId": "Dr. Ruan",
                  "dataHoraInicioIso": "2026-11-30T08:00:00Z",
                  "clienteNome": "Carlos",
                  "clienteTelefone": "12997353844"
                }
                """));
        assertTrue(resp3.path("sucesso").asBoolean(), "Deveria interpretar sufixo Z como horário local 08:00: " + resp3);
        assertEquals("30/11/2026 08:00", resp3.path("dataHoraInicio").asText());

        // Testa memória da última data disponível na sessão quando cliente informa apenas "08:00" após consultar sábado fechado
        EnterpriseTool consultarTool = factory.criarFerramentasSeAtivo(assistente, empresaId, conversaId)
                .stream().filter(t -> t.getName().equals("consultarHorariosDisponiveis")).findFirst().orElseThrow();
        JsonNode sabado = objectMapper.readTree(consultarTool.execute("{\"profissionalId\":\"Dr Ruan\",\"dataIso\":\"2026-11-28\"}"));
        assertEquals("2026-11-30", sabado.path("proximaDataDisponivel").asText());
        assertTrue(sabado.path("proximaDataFormatada").asText().toLowerCase().contains("segunda"));

        JsonNode respSomenteHora = objectMapper.readTree(agendarTool.execute("""
                {
                  "profissionalId": "Dr. Ruan",
                  "dataHoraInicioIso": "08:00",
                  "clienteNome": "Carlos",
                  "clienteTelefone": "12997353844"
                }
                """));
        assertTrue(respSomenteHora.path("sucesso").asBoolean(), "Deveria usar a última data disponível da sessão (30/11) para '08:00': " + respSomenteHora);
        assertEquals("30/11/2026 08:00", respSomenteHora.path("dataHoraInicio").asText());
    }

    private Assistente criarAssistente(boolean agendaAtiva, boolean googleConectado) {
        Assistente a = new Assistente();
        a.setId(assistenteId);
        a.setEmpresaId(empresaId);
        a.setNome("Assistente Clínica");
        a.setSlug("clinica");
        a.setAgendaAtiva(agendaAtiva);
        a.setFusoHorario("America/Sao_Paulo");
        if (googleConectado) {
            a.setGoogleRefreshToken(cryptoService.encrypt("refresh-token"));
            a.setGoogleAccessToken(cryptoService.encrypt("access-token"));
            a.setGoogleTokenExpiraEm(LocalDateTime.now().plusHours(1));
            a.setGoogleEmailConectado("clinica@gmail.com");
        }
        return a;
    }

    private ProfissionalAgenda criarProfissional(Assistente assistente) {
        ProfissionalAgenda p = new ProfissionalAgenda();
        p.setId(profissionalId);
        p.setEmpresaId(empresaId);
        p.setAssistente(assistente);
        p.setNome("Dr. João Silva");
        p.setEspecialidade("Clínica Geral");
        p.setGoogleCalendarId("primary");
        p.setCorEventoGoogle("7");
        p.setDuracaoMinutos(30);
        p.setHorarioInicio(LocalTime.of(8, 0));
        p.setHorarioFim(LocalTime.of(18, 0));
        p.setIntervaloInicio(LocalTime.of(12, 0));
        p.setIntervaloFim(LocalTime.of(13, 0));
        p.setDiasAtendimento("MON,TUE,WED,THU,FRI");
        p.setAtivo(true);
        return p;
    }

    private String lerBodyHttpRequest(HttpRequest request) {
        StringBuilder sb = new StringBuilder();
        request.bodyPublisher().ifPresent(pub -> pub.subscribe(new Flow.Subscriber<>() {
            @Override public void onSubscribe(Flow.Subscription subscription) { subscription.request(Long.MAX_VALUE); }
            @Override public void onNext(ByteBuffer item) { sb.append(StandardCharsets.UTF_8.decode(item)); }
            @Override public void onError(Throwable throwable) {}
            @Override public void onComplete() {}
        }));
        return sb.toString();
    }
}
