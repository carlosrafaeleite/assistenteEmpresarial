package com.assistente.empresarial.dto;

import java.util.ArrayList;
import java.util.List;

public class AgentExecutionResult {

    private final String finalResponse;
    private final List<String> executedTools;
    private final int iterations;
    private final long executionTimeMs;
    private final long toolExecutionTimeMs;
    private final int inputTokens;
    private final int outputTokens;

    public AgentExecutionResult(String finalResponse, List<String> executedTools, int iterations, long executionTimeMs) {
        this(finalResponse, executedTools, iterations, executionTimeMs, 0L, 0, 0);
    }

    public AgentExecutionResult(String finalResponse,
                                List<String> executedTools,
                                int iterations,
                                long executionTimeMs,
                                long toolExecutionTimeMs,
                                int inputTokens,
                                int outputTokens) {
        this.finalResponse = finalResponse;
        this.executedTools = executedTools != null ? executedTools : new ArrayList<>();
        this.iterations = iterations;
        this.executionTimeMs = executionTimeMs;
        this.toolExecutionTimeMs = Math.max(0L, toolExecutionTimeMs);
        this.inputTokens = Math.max(0, inputTokens);
        this.outputTokens = Math.max(0, outputTokens);
    }

    public String getFinalResponse() {
        return finalResponse;
    }

    public List<String> getExecutedTools() {
        return executedTools;
    }

    public int getIterations() {
        return iterations;
    }

    public long getExecutionTimeMs() {
        return executionTimeMs;
    }

    public long getToolExecutionTimeMs() {
        return toolExecutionTimeMs;
    }

    public int getInputTokens() {
        return inputTokens;
    }

    public int getOutputTokens() {
        return outputTokens;
    }

    public boolean hasUsedTools() {
        return !executedTools.isEmpty();
    }
}
