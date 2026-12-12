package com.assistente.empresarial.dto;

import java.util.Map;

public class ObservabilityMetricsDTO {

    private long totalRequests;
    private double avgLatencyMs;
    private double p95LatencyMs;
    private double cacheHitRatePercent;
    private double fallbackRatePercent;
    private long totalTokensConsumed;
    private long inputTokens;
    private long outputTokens;
    private double totalEstimatedCostUsd;
    private double totalProjectedCloudCostUsd;
    private Map<String, Long> providerDistribution;

    public ObservabilityMetricsDTO() {
    }

    public long getTotalRequests() {
        return totalRequests;
    }

    public void setTotalRequests(long totalRequests) {
        this.totalRequests = totalRequests;
    }

    public double getAvgLatencyMs() {
        return avgLatencyMs;
    }

    public void setAvgLatencyMs(double avgLatencyMs) {
        this.avgLatencyMs = avgLatencyMs;
    }

    public double getP95LatencyMs() {
        return p95LatencyMs;
    }

    public void setP95LatencyMs(double p95LatencyMs) {
        this.p95LatencyMs = p95LatencyMs;
    }

    public double getCacheHitRatePercent() {
        return cacheHitRatePercent;
    }

    public void setCacheHitRatePercent(double cacheHitRatePercent) {
        this.cacheHitRatePercent = cacheHitRatePercent;
    }

    public double getFallbackRatePercent() {
        return fallbackRatePercent;
    }

    public void setFallbackRatePercent(double fallbackRatePercent) {
        this.fallbackRatePercent = fallbackRatePercent;
    }

    public long getTotalTokensConsumed() {
        return totalTokensConsumed;
    }

    public void setTotalTokensConsumed(long totalTokensConsumed) {
        this.totalTokensConsumed = totalTokensConsumed;
    }

    public long getInputTokens() {
        return inputTokens;
    }

    public void setInputTokens(long inputTokens) {
        this.inputTokens = inputTokens;
    }

    public long getOutputTokens() {
        return outputTokens;
    }

    public void setOutputTokens(long outputTokens) {
        this.outputTokens = outputTokens;
    }

    public double getTotalEstimatedCostUsd() {
        return totalEstimatedCostUsd;
    }

    public void setTotalEstimatedCostUsd(double totalEstimatedCostUsd) {
        this.totalEstimatedCostUsd = totalEstimatedCostUsd;
    }

    public double getTotalProjectedCloudCostUsd() {
        return totalProjectedCloudCostUsd;
    }

    public void setTotalProjectedCloudCostUsd(double totalProjectedCloudCostUsd) {
        this.totalProjectedCloudCostUsd = totalProjectedCloudCostUsd;
    }

    public Map<String, Long> getProviderDistribution() {
        return providerDistribution;
    }

    public void setProviderDistribution(Map<String, Long> providerDistribution) {
        this.providerDistribution = providerDistribution;
    }
}
