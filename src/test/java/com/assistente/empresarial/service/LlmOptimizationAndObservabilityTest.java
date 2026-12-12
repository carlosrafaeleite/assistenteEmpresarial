package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.ObservabilityClientSummaryDTO;
import com.assistente.empresarial.dto.ObservabilityMetricsDTO;
import com.assistente.empresarial.dto.ObservabilityTimeseriesDTO;
import com.assistente.empresarial.enuns.LlmProvider;
import com.assistente.empresarial.enuns.PlanoEmpresa;
import com.assistente.empresarial.model.*;
import com.assistente.empresarial.repository.*;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LlmOptimizationAndObservabilityTest {

    @Test
    @SuppressWarnings("unchecked")
    void deveAtivarToolsDeAgendaSobDemandaEPularRagEmFluxoOperacionalDeAgenda() {
        MensagemRepository mensagemRepo = mock(MensagemRepository.class);
        UUID conversaId = UUID.randomUUID();
        when(mensagemRepo.findByConversaIdOrderByCreatedAtAsc(conversaId)).thenReturn(List.of());

        ChatService chatService = new ChatService(
                mock(EmpresaRepository.class),
                mock(AssistenteRepository.class),
                mock(ConversaRepository.class),
                mensagemRepo,
                mock(ChatLanguageModel.class),
                mock(EmbeddingModel.class),
                mock(EmbeddingStore.class),
                mock(PasswordEncoder.class)
        );

        ProfissionalAgenda prof = new ProfissionalAgenda();
        prof.setId(UUID.randomUUID());
        prof.setNome("Dr. Ruan");
        prof.setEspecialidade("Cardiologia");
        prof.setHorarioInicio(LocalTime.of(8, 0));
        prof.setHorarioFim(LocalTime.of(18, 0));
        prof.setDiasAtendimento("MON,TUE,WED,THU,FRI");
        prof.setAtivo(true);
        List<ProfissionalAgenda> ativos = List.of(prof);

        Conversa conversa = new Conversa();
        conversa.setId(conversaId);

        // 1. Mensagens comuns/FAQ NÃO devem ativar tools de agenda (economiza ~1.000+ tokens em todas as LLMs)
        assertFalse(chatService.deveAtivarToolsDeAgenda(conversa, "Olá, bom dia!", ativos));
        assertFalse(chatService.deveAtivarToolsDeAgenda(conversa, "Qual o endereço da clínica?", ativos));
        assertFalse(chatService.deveAtivarToolsDeAgenda(conversa, "Vocês aceitam Pix ou cartão?", ativos));

        // 2. Mensagens com intenção de agenda, horário, data, protocolo ou nome do profissional ATIVAM tools
        assertTrue(chatService.deveAtivarToolsDeAgenda(conversa, "Quero agendar uma consulta", ativos));
        assertTrue(chatService.deveAtivarToolsDeAgenda(conversa, "Quais horários amanhã às 10h?", ativos));
        assertTrue(chatService.deveAtivarToolsDeAgenda(conversa, "Preciso cancelar AGD-20261128-1234", ativos));
        assertTrue(chatService.deveAtivarToolsDeAgenda(conversa, "O Dr. Ruan atende sexta?", ativos));

        // 3. Continuação da conversa (ex: "Sim, confirmo") mantém tools ativas quando o histórico recente é de agenda
        when(mensagemRepo.findByConversaIdOrderByCreatedAtAsc(conversaId)).thenReturn(List.of(
                new Mensagem(conversaId, "USUARIO", "Quero marcar consulta"),
                new Mensagem(conversaId, "ASSISTENTE", "Por favor, informe seu nome completo e telefone com DDD para confirmar o agendamento.")
        ));
        assertTrue(chatService.deveAtivarToolsDeAgenda(conversa, "Carlos Silva, 11999998888", ativos));
        assertTrue(chatService.deveAtivarToolsDeAgenda(conversa, "Sim, pode confirmar", ativos));

        // 4. Pulo inteligente de RAG em turnos puramente operacionais de agenda
        assertTrue(chatService.deveExecutarRag(false, "Olá, bom dia!"));
        assertFalse(chatService.deveExecutarRag(true, "Quero agendar para amanhã às 10h"));
        assertFalse(chatService.deveExecutarRag(true, "Sim, confirmo"));
        assertTrue(chatService.deveExecutarRag(true, "Qual o valor da consulta e quais horários amanhã?"));
        assertTrue(chatService.deveExecutarRag(true, "Vocês aceitam convênio Unimed para agendar?"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deveManterPrefixoEstavelSemMinutosNoPromptDeSistemaParaKvCache() {
        ChatService chatService = new ChatService(
                mock(EmpresaRepository.class),
                mock(AssistenteRepository.class),
                mock(ConversaRepository.class),
                mock(MensagemRepository.class),
                mock(ChatLanguageModel.class),
                mock(EmbeddingModel.class),
                mock(EmbeddingStore.class),
                mock(PasswordEncoder.class)
        );

        Empresa empresa = new Empresa();
        empresa.setId(UUID.randomUUID());
        empresa.setNome("Clínica Exemplo");

        Assistente assistente = new Assistente();
        assistente.setId(UUID.randomUUID());
        assistente.setTomVoz("AMIGAVEL");
        assistente.setAgendaAtiva(true);
        assistente.setFusoHorario("America/Sao_Paulo");

        String prompt = chatService.montarPromptSistema(empresa, assistente, "", true);
        assertTrue(prompt.contains("MÓDULO DE AGENDAMENTO ATIVO"));
        assertTrue(prompt.contains("Calendário (7 dias):"));
        assertTrue(prompt.contains("consultarHorariosDisponiveis"));
        assertTrue(prompt.contains("código de protocolo"));
        // Não deve incluir HH:mm (que invalidaria o KV-Cache do Ollama/OpenAI/Gemini a cada minuto)
        assertFalse(prompt.matches("(?s).*\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}.*"),
                "SystemMessage não deve conter HH:mm para preservar KV-Cache e Prompt Caching");
    }

    @Test
    void guardrailsNaoDeveApagarCelularComDddComoCpfMasDeveProtegerCpfReal() {
        GuardrailsService guardrails = new GuardrailsService();

        // Celular brasileiro de 11 dígitos (com ou sem erro de digitação em "teleforne") NÃO pode virar [CPF PROTEGIDO]
        var tel1 = guardrails.validateInput("sim eu gostaria meu nome e carlos meu teleforne e 12997353844");
        assertTrue(tel1.isAllowed());
        assertFalse(tel1.isPiiRedacted());
        assertTrue(tel1.getSanitizedText().contains("12997353844"));

        var tel2 = guardrails.validateInput("11988887777");
        assertTrue(tel2.isAllowed());
        assertTrue(tel2.getSanitizedText().contains("11988887777"));

        // CPF formatado continua sendo protegido
        var cpfFormatado = guardrails.validateInput("Meu CPF é 123.456.789-00");
        assertTrue(cpfFormatado.isPiiRedacted());
        assertTrue(cpfFormatado.getSanitizedText().contains("[CPF PROTEGIDO]"));

        // CPF sem pontuação em contexto de CPF também é protegido
        var cpfTexto = guardrails.validateInput("Meu cpf é 52998224725");
        assertTrue(cpfTexto.isPiiRedacted());
        assertTrue(cpfTexto.getSanitizedText().contains("[CPF PROTEGIDO]"));
    }

    @Test
    void naoDeveDuplicarMensagemAtualDoUsuarioNaJanelaDeContexto() {
        MensagemRepository mensagemRepo = mock(MensagemRepository.class);
        UUID conversaId = UUID.randomUUID();
        when(mensagemRepo.findByConversaIdOrderByCreatedAtAsc(conversaId)).thenReturn(List.of(
                new Mensagem(conversaId, "USUARIO", "Oi"),
                new Mensagem(conversaId, "ASSISTENTE", "Olá! Como posso ajudar?"),
                new Mensagem(conversaId, "USUARIO", "Qual o horário de atendimento?")
        ));

        ContextWindowService windowService = new ContextWindowService(mensagemRepo);
        List<ChatMessage> msgs = windowService.buildWindowedMessages(conversaId, "Sistema", "Qual o horário de atendimento?");

        long userOccurrences = msgs.stream()
                .filter(m -> m instanceof UserMessage um && "Qual o horário de atendimento?".equals(um.singleText()))
                .count();
        assertEquals(1, userOccurrences, "A mensagem atual já persistida não deve ser enviada duplicada à LLM");
    }

    @Test
    void deveCalcularCustoPorProvedorEGerarSeriesTemporaisComDeteccaoDePicos() {
        AiObservabilityService obs = new AiObservabilityService();
        UUID empresaId = UUID.randomUUID();
        LocalDateTime agora = LocalDateTime.now();

        // 1. Chamada normal rápida no Ollama (custo real = $0, projeção nuvem > 0)
        ChatTrace tOllama = new ChatTrace();
        tOllama.setEmpresaId(empresaId);
        tOllama.setTimestamp(agora.minusMinutes(25));
        tOllama.setProviderUsed(LlmProvider.OLLAMA);
        tOllama.setInputTokens(300);
        tOllama.setOutputTokens(80);
        tOllama.setTotalTokens(380);
        tOllama.setLlmInferenceTimeMs(900);
        tOllama.setTotalLatencyMs(1100);
        obs.recordTrace(tOllama);
        assertEquals(0.0, tOllama.getEstimatedCostUsd(), 1e-9, "Ollama local deve registrar custo real $0");

        // 2. Chamada normal no Gemini Flash
        ChatTrace tGemini = new ChatTrace();
        tGemini.setEmpresaId(empresaId);
        tGemini.setTimestamp(agora.minusMinutes(15));
        tGemini.setProviderUsed(LlmProvider.GEMINI);
        tGemini.setInputTokens(500);
        tGemini.setOutputTokens(120);
        tGemini.setTotalTokens(620);
        tGemini.setLlmInferenceTimeMs(750);
        tGemini.setTotalLatencyMs(950);
        obs.recordTrace(tGemini);
        assertTrue(tGemini.getEstimatedCostUsd() > 0.0);

        // 3. Pico de custo e latência na OpenAI com uso de tools
        ChatTrace tSpike = new ChatTrace();
        tSpike.setEmpresaId(empresaId);
        tSpike.setTimestamp(agora.minusMinutes(2));
        tSpike.setProviderUsed(LlmProvider.OPENAI);
        tSpike.setInputTokens(8000);
        tSpike.setOutputTokens(1200);
        tSpike.setTotalTokens(9200);
        tSpike.setLlmInferenceTimeMs(9500);
        tSpike.setToolExecutionTimeMs(1200);
        tSpike.setTotalLatencyMs(11200);
        tSpike.setToolsUsed(List.of("consultarHorariosDisponiveis", "agendarConsulta"));
        obs.recordTrace(tSpike);
        assertTrue(tSpike.getEstimatedCostUsd() > tGemini.getEstimatedCostUsd());

        ObservabilityMetricsDTO agg = obs.getAggregatedMetrics();
        assertEquals(3, agg.getTotalRequests());
        assertEquals(10200, agg.getTotalTokensConsumed());

        ObservabilityTimeseriesDTO ts = obs.getTimeseries(empresaId, "1h");
        assertEquals("1h", ts.getRange());
        assertEquals(12, ts.getBuckets().size());
        assertEquals(3, ts.getSummary().getTotalRequests());
        assertEquals(11200, ts.getSummary().getPeakLatencyMs());
        assertTrue(ts.getSummary().getProjectedCloudCostUsd() > ts.getSummary().getTotalCostUsd());
        assertTrue(ts.getSummary().getLatencySpikeCount() >= 1, "Deve detectar pico de latência");
        assertTrue(ts.getSummary().getTokenSpikeCount() >= 1, "Deve detectar pico de tokens");
        assertEquals(3, ts.getProviders().size(), "Deve detalhar Ollama, Gemini e OpenAI");
    }

    @Test
    void deveGerarBreakdownDeGastosPorClienteOrdenadoDoMaiorParaOMenor() {
        EmpresaRepository empresaRepo = mock(EmpresaRepository.class);
        UUID idClinica = UUID.randomUUID();
        UUID idLoja = UUID.randomUUID();
        UUID idSemUso = UUID.randomUUID();

        Empresa clinica = new Empresa();
        clinica.setId(idClinica);
        clinica.setNome("Clínica Vida");
        clinica.setSlug("clinica-vida");
        clinica.setPlano(PlanoEmpresa.PROFISSIONAL);
        clinica.setStatus(true);

        Empresa loja = new Empresa();
        loja.setId(idLoja);
        loja.setNome("Loja Alpha");
        loja.setSlug("loja-alpha");
        loja.setPlano(PlanoEmpresa.START);
        loja.setStatus(true);

        Empresa semUso = new Empresa();
        semUso.setId(idSemUso);
        semUso.setNome("Escritório Novo");
        semUso.setSlug("escritorio-novo");
        semUso.setPlano(PlanoEmpresa.SIMPLES);
        semUso.setStatus(true);

        when(empresaRepo.findAll()).thenReturn(List.of(clinica, loja, semUso));

        AiObservabilityService obs = new AiObservabilityService(new ChatTraceRepository(), empresaRepo);
        LocalDateTime agora = LocalDateTime.now();

        ChatTrace t1 = new ChatTrace();
        t1.setEmpresaId(idLoja);
        t1.setTimestamp(agora.minusHours(2));
        t1.setProviderUsed(LlmProvider.OPENAI);
        t1.setInputTokens(4000);
        t1.setOutputTokens(1000);
        t1.setTotalTokens(5000);
        t1.setTotalLatencyMs(1200);
        obs.recordTrace(t1);

        ChatTrace t2 = new ChatTrace();
        t2.setEmpresaId(idClinica);
        t2.setTimestamp(agora.minusHours(1));
        t2.setProviderUsed(LlmProvider.OPENAI);
        t2.setInputTokens(1000);
        t2.setOutputTokens(200);
        t2.setTotalTokens(1200);
        t2.setTotalLatencyMs(800);
        obs.recordTrace(t2);

        List<ObservabilityClientSummaryDTO> breakdown = obs.getClientCostBreakdown("24h");
        assertEquals(3, breakdown.size());
        assertEquals("Loja Alpha", breakdown.get(0).getEmpresaNome());
        assertEquals(89.90, breakdown.get(0).getReceitaMensalBrl(), 0.01);
        assertEquals("Clínica Vida", breakdown.get(1).getEmpresaNome());
        assertEquals(179.90, breakdown.get(1).getReceitaMensalBrl(), 0.01);
        assertEquals("Escritório Novo", breakdown.get(2).getEmpresaNome());
        assertEquals(0L, breakdown.get(2).getTotalRequests());
        assertEquals(100.0,
                breakdown.get(0).getCostSharePercent() + breakdown.get(1).getCostSharePercent() + breakdown.get(2).getCostSharePercent(),
                0.01, "Soma dos percentuais de custo deve fechar em 100%");
    }
}
