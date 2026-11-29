package com.assistente.empresarial.service.tool.agenda;

import com.assistente.empresarial.dto.*;
import com.assistente.empresarial.enuns.OrigemAgendamento;
import com.assistente.empresarial.model.Assistente;
import com.assistente.empresarial.model.ProfissionalAgenda;
import com.assistente.empresarial.repository.ProfissionalAgendaRepository;
import com.assistente.empresarial.service.AgendamentoService;
import com.assistente.empresarial.service.GoogleCalendarService;
import com.assistente.empresarial.service.tool.EnterpriseTool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fábrica condicional das 6 Tools de Agendamento escopadas por (empresaId, assistenteId, sessaoChatId).
 * Só expõe ferramentas à LLM quando assistente.isAgendaAtiva() == true e há ao menos um ProfissionalAgenda ativo.
 */
@Component
public class AgendaToolsFactory {

    private static final Logger log = LoggerFactory.getLogger(AgendaToolsFactory.class);
    private static final DateTimeFormatter HORA_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter BR_DATA_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter BR_DATA_HORA_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Locale PT_BR = new Locale("pt", "BR");

    // Memória leve da última data com horários disponíveis consultada/sugerida por conversa,
    // evitando que o modelo caia no dia atual (ex: sábado fechado) quando o cliente responde apenas "às 8:00".
    private final Map<String, LocalDate> ultimaDataDisponivelPorSessao = new ConcurrentHashMap<>();

    private final ProfissionalAgendaRepository profissionalRepository;
    private final AgendamentoService agendamentoService;
    private final GoogleCalendarService googleCalendarService;
    private final ObjectMapper objectMapper;

    public AgendaToolsFactory(
            ProfissionalAgendaRepository profissionalRepository,
            AgendamentoService agendamentoService,
            GoogleCalendarService googleCalendarService,
            ObjectMapper objectMapper) {
        this.profissionalRepository = profissionalRepository;
        this.agendamentoService = agendamentoService;
        this.googleCalendarService = googleCalendarService;
        this.objectMapper = objectMapper;
    }

    /**
     * Retorna as 6 ferramentas de agendamento vinculadas à sessão atual, ou lista vazia se agenda estiver desativada
     * ou não houver nenhum profissional ativo cadastrado.
     */
    public List<EnterpriseTool> criarFerramentasSeAtivo(Assistente assistente, UUID empresaId, UUID conversaId) {
        List<ProfissionalAgenda> profissionaisAtivos = buscarProfissionaisAtivosSeAgendaHabilitada(assistente, empresaId);
        if (profissionaisAtivos.isEmpty()) {
            return Collections.emptyList();
        }
        return criarFerramentasParaProfissionais(assistente, empresaId, conversaId, profissionaisAtivos, true);
    }

    /**
     * Busca profissionais ativos somente quando o módulo de agenda está ativo no assistente.
     * Permite reutilizar a lista tanto na criação das tools quanto na montagem do prompt (evitando query duplicada).
     */
    public List<ProfissionalAgenda> buscarProfissionaisAtivosSeAgendaHabilitada(Assistente assistente, UUID empresaId) {
        if (assistente == null || empresaId == null || !assistente.isAgendaAtiva()) {
            return Collections.emptyList();
        }
        List<ProfissionalAgenda> ativos = profissionalRepository
                .findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistente.getId());
        return ativos != null ? ativos : Collections.emptyList();
    }

    /**
     * Cria as ferramentas de agendamento a partir dos profissionais já carregados.
     * Quando incluirListarProfissionais=false (ex: lista já injetada no prompt de sistema),
     * economiza tokens de schema em todas as LLMs (Ollama, Gemini e OpenAI) e evita chamadas redundantes.
     */
    public List<EnterpriseTool> criarFerramentasParaProfissionais(
            Assistente assistente,
            UUID empresaId,
            UUID conversaId,
            List<ProfissionalAgenda> profissionaisAtivos,
            boolean incluirListarProfissionais) {
        if (assistente == null || empresaId == null || !assistente.isAgendaAtiva()
                || profissionaisAtivos == null || profissionaisAtivos.isEmpty()) {
            return Collections.emptyList();
        }

        String sessaoChatId = conversaId != null ? conversaId.toString() : null;
        ZoneId zoneId = googleCalendarService.resolverZoneId(assistente.getFusoHorario());

        List<EnterpriseTool> tools = new ArrayList<>(6);
        if (incluirListarProfissionais) {
            tools.add(criarToolListarProfissionais(empresaId, assistente.getId()));
        }
        tools.add(criarToolConsultarHorariosDisponiveis(empresaId, assistente.getId(), sessaoChatId, zoneId));
        tools.add(criarToolAgendarConsulta(empresaId, assistente.getId(), sessaoChatId, zoneId));
        tools.add(criarToolBuscarAgendamentosCliente(empresaId, assistente.getId()));
        tools.add(criarToolReagendarConsulta(empresaId, assistente.getId(), sessaoChatId, zoneId));
        tools.add(criarToolCancelarConsulta(empresaId, assistente.getId(), sessaoChatId));
        return Collections.unmodifiableList(tools);
    }

    public ZoneId resolverZoneId(Assistente assistente) {
        return googleCalendarService.resolverZoneId(assistente != null ? assistente.getFusoHorario() : null);
    }

    /**
     * Gera um resumo compacto dos profissionais ativos para injeção direta no prompt de sistema.
     * Evita que modelos menores (ex: Ollama/llama3.2) chamem agendarConsulta prematuramente ou digam
     * que não encontraram profissionais disponíveis.
     */
    public String descreverProfissionaisParaPrompt(UUID empresaId, UUID assistenteId) {
        if (empresaId == null || assistenteId == null) {
            return "";
        }
        List<ProfissionalAgenda> ativos = profissionalRepository
                .findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId);
        return descreverProfissionaisParaPrompt(ativos);
    }

    public String descreverProfissionaisParaPrompt(List<ProfissionalAgenda> ativos) {
        if (ativos == null || ativos.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (ProfissionalAgenda p : ativos) {
            sb.append("\n- ").append(p.getNome());
            if (p.getEspecialidade() != null && !p.getEspecialidade().isBlank()) {
                sb.append(" (").append(p.getEspecialidade()).append(")");
            }
            sb.append(" | ID:").append(p.getId());
            sb.append(" | ").append(formatarDiasPt(p.getDiasAtendimento()));
            sb.append(" ").append(p.getHorarioInicio().format(HORA_FMT))
                    .append("-").append(p.getHorarioFim().format(HORA_FMT));
            if (p.getIntervaloInicio() != null && p.getIntervaloFim() != null) {
                sb.append(" (pausa ").append(p.getIntervaloInicio().format(HORA_FMT))
                        .append("-").append(p.getIntervaloFim().format(HORA_FMT)).append(")");
            }
            sb.append(" | ").append(p.getDuracaoMinutos()).append("min");
        }
        return sb.toString();
    }

    private String formatarDiasPt(String diasCsv) {
        if (diasCsv == null || diasCsv.isBlank()) {
            return "";
        }
        Map<String, String> mapa = Map.of(
                "MON", "Seg",
                "TUE", "Ter",
                "WED", "Qua",
                "THU", "Qui",
                "FRI", "Sex",
                "SAT", "Sáb",
                "SUN", "Dom"
        );
        List<String> traduzidos = new ArrayList<>();
        for (String parte : diasCsv.split(",")) {
            String chave = parte.trim().toUpperCase(Locale.ROOT);
            traduzidos.add(mapa.getOrDefault(chave, chave));
        }
        return String.join(", ", traduzidos);
    }

    private UUID resolverProfissionalComFallbackUnico(UUID empresaId, UUID assistenteId, String profRaw) {
        if (profRaw == null || profRaw.isBlank()) {
            List<ProfissionalAgenda> ativos = profissionalRepository
                    .findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId);
            if (ativos != null && ativos.size() == 1) {
                return ativos.get(0).getId();
            }
        }
        return agendamentoService.resolverProfissionalId(empresaId, assistenteId, profRaw);
    }

    private List<Map<String, Object>> listarResumoProfissionaisAtivos(UUID empresaId, UUID assistenteId) {
        List<ProfissionalAgenda> ativos = profissionalRepository
                .findByEmpresaIdAndAssistenteIdAndAtivoTrueOrderByNomeAsc(empresaId, assistenteId);
        List<Map<String, Object>> lista = new ArrayList<>();
        if (ativos == null) {
            return lista;
        }
        for (ProfissionalAgenda p : ativos) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("profissionalId", p.getId().toString());
            item.put("nome", p.getNome());
            item.put("especialidade", p.getEspecialidade() != null ? p.getEspecialidade() : "Geral");
            item.put("diasAtendimento", formatarDiasPt(p.getDiasAtendimento()));
            item.put("horario", p.getHorarioInicio().format(HORA_FMT) + " às " + p.getHorarioFim().format(HORA_FMT));
            lista.add(item);
        }
        return lista;
    }

    // =========================================================================
    // Tool 1: listarProfissionais
    // =========================================================================

    private EnterpriseTool criarToolListarProfissionais(UUID empresaId, UUID assistenteId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "listarProfissionais";
            }

            @Override
            public String getDescription() {
                return "Lista profissionais ativos da agenda (ID, especialidade, dias, horário e duração).";
            }

            @Override
            public ToolSpecification getSpecification() {
                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(JsonObjectSchema.builder().build())
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    List<ProfissionalAgenda> profissionais = agendamentoService.listarProfissionaisAtivos(empresaId, assistenteId);
                    if (profissionais.isEmpty()) {
                        return toJson(Map.of("profissionais", List.of(), "mensagem", "Nenhum profissional ativo encontrado."));
                    }

                    List<Map<String, Object>> lista = new ArrayList<>();
                    for (ProfissionalAgenda p : profissionais) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("profissionalId", p.getId().toString());
                        item.put("nome", p.getNome());
                        item.put("especialidade", p.getEspecialidade() != null ? p.getEspecialidade() : "Geral");
                        item.put("diasAtendimento", p.getDiasAtendimento());
                        item.put("horarioInicio", p.getHorarioInicio().format(HORA_FMT));
                        item.put("horarioFim", p.getHorarioFim().format(HORA_FMT));
                        if (p.getIntervaloInicio() != null && p.getIntervaloFim() != null) {
                            item.put("intervaloAlmoco", p.getIntervaloInicio().format(HORA_FMT) + " às " + p.getIntervaloFim().format(HORA_FMT));
                        }
                        item.put("duracaoMinutos", p.getDuracaoMinutos());
                        lista.add(item);
                    }
                    return toJson(Map.of("total", lista.size(), "profissionais", lista));
                } catch (Exception e) {
                    log.warn("Erro em listarProfissionais: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Tool 2: consultarHorariosDisponiveis
    // =========================================================================

    private EnterpriseTool criarToolConsultarHorariosDisponiveis(UUID empresaId, UUID assistenteId, String sessaoChatId, ZoneId zoneId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "consultarHorariosDisponiveis";
            }

            @Override
            public String getDescription() {
                return "Consulta horários livres do profissional na data YYYY-MM-DD (já descontando Google Calendar).";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("profissionalId", "UUID ou nome do profissional.")
                        .addStringProperty("dataIso", "Data YYYY-MM-DD.")
                        .required("profissionalId", "dataIso")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String profRaw = getText(args, "profissionalId");
                    String dataRaw = getText(args, "dataIso");

                    UUID profissionalId = resolverProfissionalComFallbackUnico(empresaId, assistenteId, profRaw);
                    LocalDate data = parseDataIso(dataRaw, zoneId);

                    List<HorarioDisponivelDTO> slots = agendamentoService.consultarHorariosDisponiveis(
                            empresaId, assistenteId, profissionalId, data
                    );

                    List<Map<String, String>> horarios = new ArrayList<>();
                    for (HorarioDisponivelDTO s : slots) {
                        Map<String, String> item = new LinkedHashMap<>();
                        item.put("inicioIso", s.getInicio().toString());
                        item.put("fimIso", s.getFim().toString());
                        item.put("horario", s.getLabel());
                        horarios.add(item);
                    }

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("profissionalId", profissionalId.toString());
                    resposta.put("data", data.toString());
                    resposta.put("dataFormatada", formatarDataComDiaSemana(data));
                    resposta.put("totalDisponiveis", horarios.size());
                    resposta.put("horariosLivres", horarios);
                    if (!horarios.isEmpty()) {
                        registrarUltimaDataSessao(sessaoChatId, data);
                    } else {
                        StringBuilder msg = new StringBuilder("Não há horários disponíveis na data ")
                                .append(formatarDataComDiaSemana(data)).append(".");
                        // Sugere automaticamente o próximo dia com horários livres (ex: quando consultam sábado/domingo)
                        for (int offset = 1; offset <= 7; offset++) {
                            LocalDate candidata = data.plusDays(offset);
                            List<HorarioDisponivelDTO> proxSlots = agendamentoService.consultarHorariosDisponiveis(
                                    empresaId, assistenteId, profissionalId, candidata
                            );
                            if (!proxSlots.isEmpty()) {
                                registrarUltimaDataSessao(sessaoChatId, candidata);
                                List<String> amostra = proxSlots.stream()
                                        .limit(6)
                                        .map(HorarioDisponivelDTO::getLabel)
                                        .toList();
                                String proxFormatada = formatarDataComDiaSemana(candidata);
                                resposta.put("proximaDataDisponivel", candidata.toString());
                                resposta.put("proximaDataFormatada", proxFormatada);
                                resposta.put("amostraHorariosProximaData", amostra);
                                msg.append(" Próxima data com agenda livre: ").append(proxFormatada)
                                        .append(" (ISO: ").append(candidata)
                                        .append(" | horários: ").append(String.join(", ", amostra)).append(").");
                                break;
                            }
                        }
                        resposta.put("mensagem", msg.toString());
                    }
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em consultarHorariosDisponiveis: {}", e.getMessage());
                    Map<String, Object> erro = new LinkedHashMap<>();
                    erro.put("sucesso", false);
                    erro.put("erro", e.getMessage());
                    erro.put("profissionaisDisponiveis", listarResumoProfissionaisAtivos(empresaId, assistenteId));
                    return toJson(erro);
                }
            }
        };
    }

    // =========================================================================
    // Tool 3: agendarConsulta
    // =========================================================================

    private EnterpriseTool criarToolAgendarConsulta(UUID empresaId, UUID assistenteId, String sessaoChatId, ZoneId zoneId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "agendarConsulta";
            }

            @Override
            public String getDescription() {
                return "Efetiva agendamento SOMENTE após consultar horários, obter nome, telefone com DDD e confirmação do cliente.";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("profissionalId", "UUID ou nome do profissional.")
                        .addStringProperty("dataHoraInicioIso", "Data/hora YYYY-MM-DDTHH:MM.")
                        .addStringProperty("clienteNome", "Nome completo.")
                        .addStringProperty("clienteTelefone", "Telefone com DDD.")
                        .addStringProperty("observacoes", "Observações (opcional).")
                        .required("profissionalId", "dataHoraInicioIso", "clienteNome", "clienteTelefone")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String profRaw = getText(args, "profissionalId");
                    String dataHoraRaw = getText(args, "dataHoraInicioIso");
                    String clienteNome = getText(args, "clienteNome");
                    String clienteTelefone = getText(args, "clienteTelefone");
                    String observacoes = getText(args, "observacoes");

                    if (dataHoraRaw == null || dataHoraRaw.isBlank()
                            || clienteNome == null || clienteNome.isBlank()
                            || clienteTelefone == null || clienteTelefone.isBlank()) {
                        Map<String, Object> faltando = new LinkedHashMap<>();
                        faltando.put("sucesso", false);
                        faltando.put("erro", "Ainda faltam dados obrigatórios para efetivar o agendamento (data/horário, nome completo e telefone com DDD).");
                        faltando.put("profissionaisDisponiveis", listarResumoProfissionaisAtivos(empresaId, assistenteId));
                        faltando.put("orientacao", "NÃO peça desculpas por erro técnico e NÃO exiba IDs internos/UUIDs! Apresente os profissionaisDisponiveis acima de forma amigável e peça o dia/horário desejado, nome completo e telefone com DDD.");
                        return toJson(faltando);
                    }

                    UUID profissionalId = resolverProfissionalComFallbackUnico(empresaId, assistenteId, profRaw);
                    LocalDate dataFallback = sessaoChatId != null ? ultimaDataDisponivelPorSessao.get(sessaoChatId) : null;
                    LocalDateTime inicio = parseDataHoraIso(dataHoraRaw, zoneId, dataFallback);

                    AgendamentoRequestDTO req = new AgendamentoRequestDTO();
                    req.setProfissionalId(profissionalId);
                    req.setDataHoraInicio(inicio);
                    req.setClienteNome(clienteNome);
                    req.setClienteTelefone(clienteTelefone);
                    req.setObservacoes(observacoes);
                    req.setSessaoChatId(sessaoChatId);

                    AgendamentoResponseDTO criado = agendamentoService.criarAgendamento(
                            empresaId, assistenteId, req, OrigemAgendamento.IA_CHAT
                    );

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("protocolo", criado.getProtocolo());
                    resposta.put("agendamentoId", criado.getId().toString());
                    resposta.put("profissional", criado.getProfissionalNome());
                    resposta.put("clienteNome", criado.getClienteNome());
                    resposta.put("clienteTelefone", criado.getClienteTelefone());
                    resposta.put("dataHoraInicio", criado.getDataHoraInicio().format(BR_DATA_HORA_FMT));
                    resposta.put("dataFormatada", formatarDataComDiaSemana(criado.getDataHoraInicio().toLocalDate()));
                    resposta.put("dataHoraFim", criado.getDataHoraFim().format(BR_DATA_HORA_FMT));
                    resposta.put("status", criado.getStatus().name());
                    resposta.put("sincronizadoGoogle", criado.getGoogleEventId() != null);
                    resposta.put("mensagemConfirmacao", String.format(
                            "Agendamento confirmado! Protocolo: %s | Profissional: %s | Data: %s às %s | Paciente: %s | Telefone: %s.",
                            criado.getProtocolo(),
                            criado.getProfissionalNome(),
                            formatarDataComDiaSemana(criado.getDataHoraInicio().toLocalDate()),
                            criado.getDataHoraInicio().format(HORA_FMT),
                            criado.getClienteNome(),
                            criado.getClienteTelefone()
                    ));
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em agendarConsulta (args={}): {}", jsonArguments, e.getMessage());
                    Map<String, Object> erro = new LinkedHashMap<>();
                    erro.put("sucesso", false);
                    erro.put("erro", e.getMessage());
                    erro.put("profissionaisDisponiveis", listarResumoProfissionaisAtivos(empresaId, assistenteId));
                    erro.put("orientacao", "Informe ao cliente o motivo EXATO do campo 'erro' (sem inventar indisponibilidade se o erro for técnico ou de formato e sem mostrar UUIDs).");
                    return toJson(erro);
                }
            }
        };
    }

    // =========================================================================
    // Tool 4: buscarAgendamentosCliente
    // =========================================================================

    private EnterpriseTool criarToolBuscarAgendamentosCliente(UUID empresaId, UUID assistenteId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "buscarAgendamentosCliente";
            }

            @Override
            public String getDescription() {
                return "Busca agendamentos ativos do cliente pelo telefone.";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("clienteTelefone", "Telefone com DDD.")
                        .required("clienteTelefone")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String telefone = getText(args, "clienteTelefone");

                    List<AgendamentoResponseDTO> lista = agendamentoService.buscarAgendamentosAtivosPorTelefone(
                            empresaId, assistenteId, telefone
                    );

                    List<Map<String, Object>> itens = new ArrayList<>();
                    for (AgendamentoResponseDTO a : lista) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("protocolo", a.getProtocolo());
                        item.put("agendamentoId", a.getId().toString());
                        item.put("profissionalId", a.getProfissionalId().toString());
                        item.put("profissional", a.getProfissionalNome());
                        item.put("clienteNome", a.getClienteNome());
                        item.put("dataHoraInicio", a.getDataHoraInicio().format(BR_DATA_HORA_FMT));
                        item.put("dataHoraInicioIso", a.getDataHoraInicio().toString());
                        item.put("status", a.getStatus().name());
                        itens.add(item);
                    }

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("total", itens.size());
                    resposta.put("agendamentos", itens);
                    if (itens.isEmpty()) {
                        resposta.put("mensagem", "Nenhum agendamento ativo encontrado para o telefone informado.");
                    }
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em buscarAgendamentosCliente: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Tool 5: reagendarConsulta
    // =========================================================================

    private EnterpriseTool criarToolReagendarConsulta(UUID empresaId, UUID assistenteId, String sessaoChatId, ZoneId zoneId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "reagendarConsulta";
            }

            @Override
            public String getDescription() {
                return "Reagenda consulta por protocolo (AGD-...) para nova data/hora YYYY-MM-DDTHH:MM.";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("protocoloOuId", "Protocolo AGD-... ou UUID.")
                        .addStringProperty("novaDataHoraInicioIso", "Nova data/hora YYYY-MM-DDTHH:MM.")
                        .addStringProperty("motivo", "Motivo (opcional).")
                        .required("protocoloOuId", "novaDataHoraInicioIso")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String protocoloOuId = getText(args, "protocoloOuId");
                    LocalDateTime novaInicio = parseDataHoraIso(getText(args, "novaDataHoraInicioIso"), zoneId);
                    String motivo = getText(args, "motivo");

                    AgendamentoReagendarRequestDTO req = new AgendamentoReagendarRequestDTO();
                    req.setNovaDataHoraInicio(novaInicio);
                    req.setMotivo(motivo != null && !motivo.isBlank() ? motivo : "Reagendamento solicitado via Chat IA");
                    req.setSessaoChatId(sessaoChatId);

                    AgendamentoResponseDTO atualizado = agendamentoService.reagendarPorProtocoloOuId(
                            empresaId, assistenteId, protocoloOuId, req, OrigemAgendamento.IA_CHAT
                    );

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("protocolo", atualizado.getProtocolo());
                    resposta.put("profissional", atualizado.getProfissionalNome());
                    resposta.put("clienteNome", atualizado.getClienteNome());
                    resposta.put("novaDataHoraInicio", atualizado.getDataHoraInicio().format(BR_DATA_HORA_FMT));
                    resposta.put("novaDataHoraFim", atualizado.getDataHoraFim().format(BR_DATA_HORA_FMT));
                    resposta.put("status", atualizado.getStatus().name());
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em reagendarConsulta: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Tool 6: cancelarConsulta
    // =========================================================================

    private EnterpriseTool criarToolCancelarConsulta(UUID empresaId, UUID assistenteId, String sessaoChatId) {
        return new EnterpriseTool() {
            @Override
            public String getName() {
                return "cancelarConsulta";
            }

            @Override
            public String getDescription() {
                return "Cancela consulta por protocolo (AGD-...) ou UUID.";
            }

            @Override
            public ToolSpecification getSpecification() {
                JsonObjectSchema schema = JsonObjectSchema.builder()
                        .addStringProperty("protocoloOuId", "Protocolo AGD-... ou UUID.")
                        .addStringProperty("motivo", "Motivo (opcional).")
                        .required("protocoloOuId")
                        .build();

                return ToolSpecification.builder()
                        .name(getName())
                        .description(getDescription())
                        .parameters(schema)
                        .build();
            }

            @Override
            public String execute(String jsonArguments) {
                try {
                    JsonNode args = parseArgs(jsonArguments);
                    String protocoloOuId = getText(args, "protocoloOuId");
                    String motivo = getText(args, "motivo");

                    AgendamentoCancelarRequestDTO req = new AgendamentoCancelarRequestDTO();
                    req.setMotivo(motivo != null && !motivo.isBlank() ? motivo : "Cancelamento solicitado via Chat IA");
                    req.setSessaoChatId(sessaoChatId);

                    AgendamentoResponseDTO cancelado = agendamentoService.cancelarPorProtocoloOuId(
                            empresaId, assistenteId, protocoloOuId, req, OrigemAgendamento.IA_CHAT
                    );

                    Map<String, Object> resposta = new LinkedHashMap<>();
                    resposta.put("sucesso", true);
                    resposta.put("protocolo", cancelado.getProtocolo());
                    resposta.put("profissional", cancelado.getProfissionalNome());
                    resposta.put("clienteNome", cancelado.getClienteNome());
                    resposta.put("status", cancelado.getStatus().name());
                    resposta.put("mensagem", "Agendamento cancelado com sucesso.");
                    return toJson(resposta);
                } catch (Exception e) {
                    log.warn("Erro em cancelarConsulta: {}", e.getMessage());
                    return toJson(Map.of("sucesso", false, "erro", e.getMessage()));
                }
            }
        };
    }

    // =========================================================================
    // Helpers de parsing tolerante para argumentos vindos de LLMs
    // =========================================================================

    private JsonNode parseArgs(String jsonArguments) {
        try {
            if (jsonArguments == null || jsonArguments.isBlank()) {
                return objectMapper.createObjectNode();
            }
            return objectMapper.readTree(jsonArguments);
        } catch (Exception e) {
            throw new IllegalArgumentException("Argumentos JSON inválidos recebidos da IA.");
        }
    }

    private String getText(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText();
        return (text != null && !text.isBlank()) ? text.trim() : null;
    }

    private LocalDate parseDataIso(String raw, ZoneId zoneId) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Informe a data no formato YYYY-MM-DD.");
        }
        String limpo = raw.trim();
        String lower = normalizarSemAcento(limpo);
        if (lower.equals("hoje") || lower.equals("today")) {
            return LocalDate.now(zoneId);
        }
        if (lower.equals("amanha") || lower.equals("tomorrow")) {
            return LocalDate.now(zoneId).plusDays(1);
        }
        LocalDate porDiaSemana = resolverProximoDiaSemana(lower, zoneId);
        if (porDiaSemana != null) {
            return porDiaSemana;
        }
        if (limpo.contains("T")) {
            limpo = limpo.substring(0, limpo.indexOf('T')).trim();
        } else if (limpo.contains(" ")) {
            limpo = limpo.substring(0, limpo.indexOf(' ')).trim();
        }

        // ISO flexível: YYYY-M-D ou YYYY-MM-DD
        java.util.regex.Matcher isoMatcher = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").matcher(limpo);
        if (isoMatcher.matches()) {
            return LocalDate.of(
                    Integer.parseInt(isoMatcher.group(1)),
                    Integer.parseInt(isoMatcher.group(2)),
                    Integer.parseInt(isoMatcher.group(3))
            );
        }

        // Formato brasileiro: DD/MM/YYYY ou DD-MM-YYYY
        java.util.regex.Matcher brMatcher = java.util.regex.Pattern.compile("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})$").matcher(limpo);
        if (brMatcher.matches()) {
            return LocalDate.of(
                    Integer.parseInt(brMatcher.group(3)),
                    Integer.parseInt(brMatcher.group(2)),
                    Integer.parseInt(brMatcher.group(1))
            );
        }

        try {
            return LocalDate.parse(limpo);
        } catch (Exception e) {
            throw new IllegalArgumentException("Data inválida: '" + raw + "'. Use o formato YYYY-MM-DD (ex: " + LocalDate.now(zoneId) + ").");
        }
    }

    private LocalDate resolverProximoDiaSemana(String textoNorm, ZoneId zoneId) {
        DayOfWeek target = extrairDiaSemana(textoNorm);
        if (target == null) {
            return null;
        }
        LocalDate hoje = LocalDate.now(zoneId);
        int diff = (target.getValue() - hoje.getDayOfWeek().getValue() + 7) % 7;
        if (diff == 0) {
            diff = 7; // se pedir "sábado" num sábado sem especificar "hoje", assume próximo ou hoje se explicitado
        }
        return hoje.plusDays(diff);
    }

    private DayOfWeek extrairDiaSemana(String textoNorm) {
        if (textoNorm == null) return null;
        if (textoNorm.matches(".*\\bsegunda(?:-?feira)?\\b.*")) return DayOfWeek.MONDAY;
        if (textoNorm.matches(".*\\bterca(?:-?feira)?\\b.*")) return DayOfWeek.TUESDAY;
        if (textoNorm.matches(".*\\bquarta(?:-?feira)?\\b.*")) return DayOfWeek.WEDNESDAY;
        if (textoNorm.matches(".*\\bquinta(?:-?feira)?\\b.*")) return DayOfWeek.THURSDAY;
        if (textoNorm.matches(".*\\bsexta(?:-?feira)?\\b.*")) return DayOfWeek.FRIDAY;
        if (textoNorm.matches(".*\\bsabado\\b.*")) return DayOfWeek.SATURDAY;
        if (textoNorm.matches(".*\\bdomingo\\b.*")) return DayOfWeek.SUNDAY;
        return null;
    }

    private String normalizarSemAcento(String s) {
        return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    private void registrarUltimaDataSessao(String sessaoChatId, LocalDate data) {
        if (sessaoChatId == null || sessaoChatId.isBlank() || data == null) {
            return;
        }
        if (ultimaDataDisponivelPorSessao.size() > 1000) {
            ultimaDataDisponivelPorSessao.clear();
        }
        ultimaDataDisponivelPorSessao.put(sessaoChatId, data);
    }

    private String formatarDataComDiaSemana(LocalDate data) {
        String diaSemana = data.getDayOfWeek().getDisplayName(TextStyle.FULL, PT_BR);
        return diaSemana + ", " + data.format(BR_DATA_FMT);
    }

    private LocalDateTime parseDataHoraIso(String raw, ZoneId zoneId) {
        return parseDataHoraIso(raw, zoneId, null);
    }

    private LocalDateTime parseDataHoraIso(String raw, ZoneId zoneId, LocalDate dataFallbackSessao) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Informe data e hora no formato YYYY-MM-DDTHH:MM.");
        }
        String limpo = raw.trim();

        // 1. ISO padrão: trata sufixo 'Z' de LLMs como horário local (evita deslocamento acidental de -3h para 05:00!)
        String comT = limpo.replace(" ", "T");
        try {
            if (comT.endsWith("Z") || comT.endsWith("z")) {
                return LocalDateTime.parse(comT.substring(0, comT.length() - 1));
            }
            if (comT.matches(".*[+-]\\d{2}:\\d{2}$")) {
                return OffsetDateTime.parse(comT).atZoneSameInstant(zoneId).toLocalDateTime();
            }
            return LocalDateTime.parse(comT);
        } catch (Exception ignored) {
            // Segue para parsers tolerantes
        }

        // 2. ISO flexível com hora/mês/dia de 1 dígito (ex: 2026-11-27T9:00 ou 2026-11-27 9:00:00 ou 2026-11-27 9h)
        java.util.regex.Matcher isoFlex = java.util.regex.Pattern
                .compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})[T\\s]+(\\d{1,2})(?::(\\d{1,2})|h(\\d{1,2})?)?(?::(\\d{1,2}))?$")
                .matcher(limpo);
        if (isoFlex.matches()) {
            int ano = Integer.parseInt(isoFlex.group(1));
            int mes = Integer.parseInt(isoFlex.group(2));
            int dia = Integer.parseInt(isoFlex.group(3));
            int hora = Integer.parseInt(isoFlex.group(4));
            int min = isoFlex.group(5) != null ? Integer.parseInt(isoFlex.group(5))
                    : (isoFlex.group(6) != null ? Integer.parseInt(isoFlex.group(6)) : 0);
            return LocalDateTime.of(ano, mes, dia, hora, min);
        }

        // 3. Formato brasileiro DD/MM/YYYY HH:MM ou DD/MM/YYYY H:MM
        java.util.regex.Matcher brFlex = java.util.regex.Pattern
                .compile("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})[T\\s]+(\\d{1,2})(?::(\\d{1,2})|h(\\d{1,2})?)?(?::(\\d{1,2}))?$")
                .matcher(limpo);
        if (brFlex.matches()) {
            int dia = Integer.parseInt(brFlex.group(1));
            int mes = Integer.parseInt(brFlex.group(2));
            int ano = Integer.parseInt(brFlex.group(3));
            int hora = Integer.parseInt(brFlex.group(4));
            int min = brFlex.group(5) != null ? Integer.parseInt(brFlex.group(5))
                    : (brFlex.group(6) != null ? Integer.parseInt(brFlex.group(6)) : 0);
            return LocalDateTime.of(ano, mes, dia, hora, min);
        }

        // 4. Dia da semana + hora (ex: "quinta-feira 09:00", "quinta as 9 da manha")
        String norm = normalizarSemAcento(limpo);
        LocalDate diaSemanaResolvido = resolverProximoDiaSemana(norm, zoneId);
        if (diaSemanaResolvido != null) {
            java.util.regex.Matcher horaMatcher = java.util.regex.Pattern
                    .compile("\\b(\\d{1,2})(?::(\\d{1,2})|h(\\d{1,2})?)?\\b")
                    .matcher(norm);
            if (horaMatcher.find()) {
                int hora = Integer.parseInt(horaMatcher.group(1));
                int min = horaMatcher.group(2) != null ? Integer.parseInt(horaMatcher.group(2))
                        : (horaMatcher.group(3) != null ? Integer.parseInt(horaMatcher.group(3)) : 0);
                if (hora >= 0 && hora <= 23 && min >= 0 && min <= 59) {
                    if ((norm.contains("tarde") || norm.contains("pm")) && hora >= 1 && hora <= 11) {
                        hora += 12;
                    }
                    return LocalDateTime.of(diaSemanaResolvido, LocalTime.of(hora, min));
                }
            }
        }

        // 5. Relativo ou somente hora (ex: "hoje 9:00", "amanha 14:30", "09:00", "9h")
        String lower = limpo.toLowerCase(Locale.ROOT);
        java.util.regex.Matcher relMatcher = java.util.regex.Pattern
                .compile("^(?:(hoje|today|amanha|amanhã|tomorrow)\\s*(?:as|às)?\\s*)?(\\d{1,2})(?::(\\d{1,2})|h(\\d{1,2})?)?(?:\\s*(?:da\\s*manha|da\\s*manhã|am|da\\s*tarde|pm))?$")
                .matcher(lower);
        if (relMatcher.matches()) {
            String ref = relMatcher.group(1);
            LocalDate dataRef;
            if (ref != null && (ref.startsWith("amanh") || ref.equals("tomorrow"))) {
                dataRef = LocalDate.now(zoneId).plusDays(1);
            } else if (ref != null && (ref.equals("hoje") || ref.equals("today"))) {
                dataRef = LocalDate.now(zoneId);
            } else {
                dataRef = dataFallbackSessao != null ? dataFallbackSessao : LocalDate.now(zoneId);
            }
            int hora = Integer.parseInt(relMatcher.group(2));
            int min = relMatcher.group(3) != null ? Integer.parseInt(relMatcher.group(3))
                    : (relMatcher.group(4) != null ? Integer.parseInt(relMatcher.group(4)) : 0);
            if ((lower.contains("tarde") || lower.contains("pm")) && hora >= 1 && hora <= 11) {
                hora += 12;
            }
            return LocalDateTime.of(dataRef, LocalTime.of(hora, min));
        }

        throw new IllegalArgumentException("Data/hora inválida: '" + raw + "'. Use o formato YYYY-MM-DDTHH:MM (ex: " + LocalDate.now(zoneId) + "T09:00).");
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{\"sucesso\":false,\"erro\":\"Falha ao serializar resposta da ferramenta.\"}";
        }
    }
}
