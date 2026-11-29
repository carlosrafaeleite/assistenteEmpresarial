package com.assistente.empresarial.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Série temporal estilo Grafana/APM para monitoramento de picos de custos,
 * consumo de tokens e desempenho (latência média, P95, máxima e por fase) das LLMs.
 */
public class ObservabilityTimeseriesDTO {

    private String range;
    private int bucketMinutes;
    private LocalDateTime from;
    private LocalDateTime to;
    private Summary summary = new Summary();
    private List<BucketPoint> buckets = new ArrayList<>();
    private List<ProviderBreakdown> providers = new ArrayList<>();

    public String getRange() {
        return range;
    }

    public void setRange(String range) {
        this.range = range;
    }

    public int getBucketMinutes() {
        return bucketMinutes;
    }

    public void setBucketMinutes(int bucketMinutes) {
        this.bucketMinutes = bucketMinutes;
    }

    public LocalDateTime getFrom() {
        return from;
    }

    public void setFrom(LocalDateTime from) {
        this.from = from;
    }

    public LocalDateTime getTo() {
        return to;
    }

    public void setTo(LocalDateTime to) {
        this.to = to;
    }

    public Summary getSummary() {
        return summary;
    }

    public void setSummary(Summary summary) {
        this.summary = summary;
    }

    public List<BucketPoint> getBuckets() {
        return buckets;
    }

    public void setBuckets(List<BucketPoint> buckets) {
        this.buckets = buckets;
    }

    public List<ProviderBreakdown> getProviders() {
        return providers;
    }

    public void setProviders(List<ProviderBreakdown> providers) {
        this.providers = providers;
    }

    public static class BucketPoint {
        private String timestamp;
        private String label;
        private long requests;
        private double avgLatencyMs;
        private double p95LatencyMs;
        private long maxLatencyMs;
        private double avgLlmMs;
        private double avgRagMs;
        private double avgToolMs;
        private long inputTokens;
        private long outputTokens;
        private long totalTokens;
        private double estimatedCostUsd;
        private double projectedCloudCostUsd;
        private long cacheHits;
        private long fallbacks;
        private long toolCalls;
        private boolean costSpike;
        private boolean latencySpike;
        private boolean tokenSpike;

        public String getTimestamp() {
            return timestamp;
        }

        public void setTimestamp(String timestamp) {
            this.timestamp = timestamp;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public long getRequests() {
            return requests;
        }

        public void setRequests(long requests) {
            this.requests = requests;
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

        public long getMaxLatencyMs() {
            return maxLatencyMs;
        }

        public void setMaxLatencyMs(long maxLatencyMs) {
            this.maxLatencyMs = maxLatencyMs;
        }

        public double getAvgLlmMs() {
            return avgLlmMs;
        }

        public void setAvgLlmMs(double avgLlmMs) {
            this.avgLlmMs = avgLlmMs;
        }

        public double getAvgRagMs() {
            return avgRagMs;
        }

        public void setAvgRagMs(double avgRagMs) {
            this.avgRagMs = avgRagMs;
        }

        public double getAvgToolMs() {
            return avgToolMs;
        }

        public void setAvgToolMs(double avgToolMs) {
            this.avgToolMs = avgToolMs;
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

        public long getTotalTokens() {
            return totalTokens;
        }

        public void setTotalTokens(long totalTokens) {
            this.totalTokens = totalTokens;
        }

        public double getEstimatedCostUsd() {
            return estimatedCostUsd;
        }

        public void setEstimatedCostUsd(double estimatedCostUsd) {
            this.estimatedCostUsd = estimatedCostUsd;
        }

        public double getProjectedCloudCostUsd() {
            return projectedCloudCostUsd;
        }

        public void setProjectedCloudCostUsd(double projectedCloudCostUsd) {
            this.projectedCloudCostUsd = projectedCloudCostUsd;
        }

        public long getCacheHits() {
            return cacheHits;
        }

        public void setCacheHits(long cacheHits) {
            this.cacheHits = cacheHits;
        }

        public long getFallbacks() {
            return fallbacks;
        }

        public void setFallbacks(long fallbacks) {
            this.fallbacks = fallbacks;
        }

        public long getToolCalls() {
            return toolCalls;
        }

        public void setToolCalls(long toolCalls) {
            this.toolCalls = toolCalls;
        }

        public boolean isCostSpike() {
            return costSpike;
        }

        public void setCostSpike(boolean costSpike) {
            this.costSpike = costSpike;
        }

        public boolean isLatencySpike() {
            return latencySpike;
        }

        public void setLatencySpike(boolean latencySpike) {
            this.latencySpike = latencySpike;
        }

        public boolean isTokenSpike() {
            return tokenSpike;
        }

        public void setTokenSpike(boolean tokenSpike) {
            this.tokenSpike = tokenSpike;
        }
    }

    public static class Summary {
        private long totalRequests;
        private long totalTokens;
        private long inputTokens;
        private long outputTokens;
        private double totalCostUsd;
        private double projectedCloudCostUsd;
        private double avgLatencyMs;
        private double p95LatencyMs;
        private long peakLatencyMs;
        private double peakCostUsd;
        private long peakTokensInBucket;
        private double avgTokensPerRequest;
        private double cacheHitRatePercent;
        private double fallbackRatePercent;
        private double costSpikeThresholdUsd;
        private double latencySpikeThresholdMs;
        private double tokenSpikeThreshold;
        private int costSpikeCount;
        private int latencySpikeCount;
        private int tokenSpikeCount;

        public long getTotalRequests() {
            return totalRequests;
        }

        public void setTotalRequests(long totalRequests) {
            this.totalRequests = totalRequests;
        }

        public long getTotalTokens() {
            return totalTokens;
        }

        public void setTotalTokens(long totalTokens) {
            this.totalTokens = totalTokens;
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

        public double getTotalCostUsd() {
            return totalCostUsd;
        }

        public void setTotalCostUsd(double totalCostUsd) {
            this.totalCostUsd = totalCostUsd;
        }

        public double getProjectedCloudCostUsd() {
            return projectedCloudCostUsd;
        }

        public void setProjectedCloudCostUsd(double projectedCloudCostUsd) {
            this.projectedCloudCostUsd = projectedCloudCostUsd;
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

        public long getPeakLatencyMs() {
            return peakLatencyMs;
        }

        public void setPeakLatencyMs(long peakLatencyMs) {
            this.peakLatencyMs = peakLatencyMs;
        }

        public double getPeakCostUsd() {
            return peakCostUsd;
        }

        public void setPeakCostUsd(double peakCostUsd) {
            this.peakCostUsd = peakCostUsd;
        }

        public long getPeakTokensInBucket() {
            return peakTokensInBucket;
        }

        public void setPeakTokensInBucket(long peakTokensInBucket) {
            this.peakTokensInBucket = peakTokensInBucket;
        }

        public double getAvgTokensPerRequest() {
            return avgTokensPerRequest;
        }

        public void setAvgTokensPerRequest(double avgTokensPerRequest) {
            this.avgTokensPerRequest = avgTokensPerRequest;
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

        public double getCostSpikeThresholdUsd() {
            return costSpikeThresholdUsd;
        }

        public void setCostSpikeThresholdUsd(double costSpikeThresholdUsd) {
            this.costSpikeThresholdUsd = costSpikeThresholdUsd;
        }

        public double getLatencySpikeThresholdMs() {
            return latencySpikeThresholdMs;
        }

        public void setLatencySpikeThresholdMs(double latencySpikeThresholdMs) {
            this.latencySpikeThresholdMs = latencySpikeThresholdMs;
        }

        public double getTokenSpikeThreshold() {
            return tokenSpikeThreshold;
        }

        public void setTokenSpikeThreshold(double tokenSpikeThreshold) {
            this.tokenSpikeThreshold = tokenSpikeThreshold;
        }

        public int getCostSpikeCount() {
            return costSpikeCount;
        }

        public void setCostSpikeCount(int costSpikeCount) {
            this.costSpikeCount = costSpikeCount;
        }

        public int getLatencySpikeCount() {
            return latencySpikeCount;
        }

        public void setLatencySpikeCount(int latencySpikeCount) {
            this.latencySpikeCount = latencySpikeCount;
        }

        public int getTokenSpikeCount() {
            return tokenSpikeCount;
        }

        public void setTokenSpikeCount(int tokenSpikeCount) {
            this.tokenSpikeCount = tokenSpikeCount;
        }
    }

    public static class ProviderBreakdown {
        private String provider;
        private long requests;
        private long totalTokens;
        private double avgTokensPerRequest;
        private double avgLatencyMs;
        private double p95LatencyMs;
        private double totalCostUsd;
        private double projectedCloudCostUsd;
        private long toolCalls;
        private long cacheHits;

        public String getProvider() {
            return provider;
        }

        public void setProvider(String provider) {
            this.provider = provider;
        }

        public long getRequests() {
            return requests;
        }

        public void setRequests(long requests) {
            this.requests = requests;
        }

        public long getTotalTokens() {
            return totalTokens;
        }

        public void setTotalTokens(long totalTokens) {
            this.totalTokens = totalTokens;
        }

        public double getAvgTokensPerRequest() {
            return avgTokensPerRequest;
        }

        public void setAvgTokensPerRequest(double avgTokensPerRequest) {
            this.avgTokensPerRequest = avgTokensPerRequest;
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

        public double getTotalCostUsd() {
            return totalCostUsd;
        }

        public void setTotalCostUsd(double totalCostUsd) {
            this.totalCostUsd = totalCostUsd;
        }

        public double getProjectedCloudCostUsd() {
            return projectedCloudCostUsd;
        }

        public void setProjectedCloudCostUsd(double projectedCloudCostUsd) {
            this.projectedCloudCostUsd = projectedCloudCostUsd;
        }

        public long getToolCalls() {
            return toolCalls;
        }

        public void setToolCalls(long toolCalls) {
            this.toolCalls = toolCalls;
        }

        public long getCacheHits() {
            return cacheHits;
        }

        public void setCacheHits(long cacheHits) {
            this.cacheHits = cacheHits;
        }
    }
}
