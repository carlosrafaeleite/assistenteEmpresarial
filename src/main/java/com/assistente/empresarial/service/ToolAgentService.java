package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.AgentExecutionResult;
import com.assistente.empresarial.service.tool.EnterpriseTool;
import com.assistente.empresarial.service.tool.EnterpriseToolRegistry;
import com.assistente.empresarial.service.tool.ToolExecutionEngine;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agente Autônomo de Ferramentas (ReAct Agent).
 * - Ciclo iterativo de raciocínio, decisão de ferramentas, invocação e observação.
 * - Suporta múltiplas rodadas de execução de ferramentas com teto máximo para evitar loops infinitos.
 * - Integra com o catálogo corporativo global e ferramentas escopadas por assistente/sessão (ex: Agenda).
 */
@Service
public class ToolAgentService {

    private static final Logger log = LoggerFactory.getLogger(ToolAgentService.class);

    private static final int MAX_ITERATIONS_DEFAULT = 4;
    private static final int MAX_ITERATIONS_WITH_SCOPED_TOOLS = 4;

    private final ChatLanguageModel chatLanguageModel;
    private final EnterpriseToolRegistry toolRegistry;
    private final ToolExecutionEngine toolExecutionEngine;

    public ToolAgentService(ChatLanguageModel chatLanguageModel,
                            EnterpriseToolRegistry toolRegistry,
                            ToolExecutionEngine toolExecutionEngine) {
        this.chatLanguageModel = chatLanguageModel;
        this.toolRegistry = toolRegistry;
        this.toolExecutionEngine = toolExecutionEngine;
    }

    /**
     * Executa o agente de ferramentas usando apenas o catálogo global.
     */
    public AgentExecutionResult runAgentLoop(List<ChatMessage> initialMessages) {
        return runAgentLoop(initialMessages, Collections.emptyList());
    }

    /**
     * Executa o agente de ferramentas combinando o catálogo global com ferramentas dinâmicas escopadas por sessão.
     */
    public AgentExecutionResult runAgentLoop(List<ChatMessage> initialMessages, List<EnterpriseTool> scopedTools) {
        long startTime = System.currentTimeMillis();
        List<ChatMessage> conversation = new ArrayList<>(initialMessages);

        List<ToolSpecification> tools = new ArrayList<>(toolRegistry.getAllSpecifications());
        Map<String, EnterpriseTool> scopedToolMap = new LinkedHashMap<>();
        if (scopedTools != null && !scopedTools.isEmpty()) {
            for (EnterpriseTool tool : scopedTools) {
                scopedToolMap.put(tool.getName(), tool);
                tools.add(tool.getSpecification());
            }
        }

        int maxIterations = scopedToolMap.isEmpty() ? MAX_ITERATIONS_DEFAULT : MAX_ITERATIONS_WITH_SCOPED_TOOLS;
        List<String> executedTools = new ArrayList<>();

        int iteration = 0;
        String finalAnswer = "";
        long totalToolTimeMs = 0L;
        int accumulatedInputTokens = 0;
        int accumulatedOutputTokens = 0;

        while (iteration < maxIterations) {
            iteration++;
            log.debug("Iniciando iteração {} do Agente de Ferramentas", iteration);

            Response<AiMessage> response;
            try {
                if (tools.isEmpty()) {
                    response = chatLanguageModel.generate(conversation);
                } else {
                    response = chatLanguageModel.generate(conversation, tools);
                }
            } catch (Exception e) {
                if (isTimeoutOrConnectivityError(e)) {
                    log.warn("Timeout/falha de conectividade na chamada da LLM (iteração {}): {}", iteration, e.getMessage());
                    throw e;
                }
                log.warn("Erro ao gerar resposta com ferramentas no modelo (fallback sem ferramentas): {}", e.getMessage());
                response = chatLanguageModel.generate(conversation);
            }

            if (response != null && response.tokenUsage() != null) {
                if (response.tokenUsage().inputTokenCount() != null) {
                    accumulatedInputTokens += response.tokenUsage().inputTokenCount();
                }
                if (response.tokenUsage().outputTokenCount() != null) {
                    accumulatedOutputTokens += response.tokenUsage().outputTokenCount();
                }
            }

            AiMessage aiMessage = response.content();
            conversation.add(aiMessage);

            if (!aiMessage.hasToolExecutionRequests()) {
                finalAnswer = aiMessage.text() != null ? aiMessage.text() : "";
                log.debug("Agente concluiu raciocínio na iteração {}. Resposta pronta.", iteration);
                break;
            }

            for (ToolExecutionRequest toolRequest : aiMessage.toolExecutionRequests()) {
                log.info("Agente solicitou ferramenta '{}' (id: {})", toolRequest.name(), toolRequest.id());
                executedTools.add(toolRequest.name());

                long tTool = System.currentTimeMillis();
                ToolExecutionResultMessage toolResult = toolExecutionEngine.execute(toolRequest, scopedToolMap);
                totalToolTimeMs += (System.currentTimeMillis() - tTool);
                conversation.add(toolResult);
            }
        }

        if (finalAnswer.trim().isEmpty() && !conversation.isEmpty()) {
            ChatMessage last = conversation.get(conversation.size() - 1);
            if (last instanceof AiMessage aiMsg && aiMsg.text() != null) {
                finalAnswer = aiMsg.text();
            } else {
                finalAnswer = "Operação concluída com sucesso utilizando as ferramentas corporativas solicitadas.";
            }
        }

        long totalTime = System.currentTimeMillis() - startTime;
        log.info("Loop do Agente finalizado em {}ms (iterações: {}, toolsMs: {}ms, tokens reais in/out: {}/{}, ferramentas: {})",
                totalTime, iteration, totalToolTimeMs, accumulatedInputTokens, accumulatedOutputTokens, executedTools);

        return new AgentExecutionResult(
                finalAnswer,
                executedTools,
                iteration,
                totalTime,
                totalToolTimeMs,
                accumulatedInputTokens,
                accumulatedOutputTokens
        );
    }

    private boolean isTimeoutOrConnectivityError(Throwable e) {
        Throwable cursor = e;
        while (cursor != null) {
            if (cursor instanceof java.net.SocketTimeoutException
                    || cursor instanceof java.net.ConnectException
                    || cursor instanceof java.util.concurrent.TimeoutException) {
                return true;
            }
            String msg = cursor.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("timeout") || lower.contains("timed out") || lower.contains("connection refused")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }
}
