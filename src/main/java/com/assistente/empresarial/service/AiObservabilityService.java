package com.assistente.empresarial.service;

import com.assistente.empresarial.dto.ObservabilityMetricsDTO;
import com.assistente.empresarial.dto.ObservabilityTimeseriesDTO;
import com.assistente.empresarial.enuns.LlmProvider;
import com.assistente.empresarial.model.ChatTrace;
import com.assistente.empresarial.repository.ChatTraceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Motor Central de Observabilidade de IA (AI Observability & APM).
 * - Rastreamento distribuído de requisições com Trace ID único.
 * - Decomposição detalhada de latência: Guardrails, Cache, RAG, LLM e Execução de Ferramentas.
 * - Contabilidade de tokens consumidos e estimativa financeira de custo por provedor (USD).
 * - Métricas agregadas (Percentil P95, Taxa de Cache Hit, Distribuição por Provedor) e séries temporais estilo Grafana.
 */
@Service
public class AiObservabilityService {

    private static final Logger log = LoggerFactory.getLogger(AiObservabilityService.class);

    // Tarifas de referência por 1 milhão de tokens (USD)
    private static final double OPENAI_INPUT_COST_PER_MILLION = 0.15;   // GPT-4o-mini input
    private static final double OPENAI_OUTPUT_COST_PER_MILLION = 0.60;  // GPT-4o-mini output
    private static final double GEMINI_INPUT_COST_PER_MILLION = 0.075;  // Gemini 1.5/2.0 Flash input
    private static final double GEMINI_OUTPUT_COST_PER_MILLION = 0.30;  // Gemini 1.5/2.0 Flash output

    private final ChatTraceRepository chatTraceRepository;
    private final AtomicLong totalRequests = new AtomicLong(0);
    private final AtomicLong totalTokens = new AtomicLong(0);
    private final AtomicLong totalFallbacks = new AtomicLong(0);
    private final AtomicLong totalCacheHits = new AtomicLong(0);

    @Autowired
    public AiObservabilityService(ChatTraceRepository chatTraceRepository) {
        this.chatTraceRepository = chatTraceRepository != null ? chatTraceRepository : new ChatTraceRepository();
    }

    public AiObservabilityService() {
        this.chatTraceRepository = new ChatTraceRepository();
    }

    public double calcularCustoEstimadoUsd(LlmProvider provider, int inputTokens, int outputTokens) {
        if (provider == LlmProvider.OLLAMA) {
            return 0.0;
        }
        if (provider == LlmProvider.GEMINI) {
            return (inputTokens * GEMINI_INPUT_COST_PER_MILLION / 1_000_000.0)
                    + (outputTokens * GEMINI_OUTPUT_COST_PER_MILLION / 1_000_000.0);
        }
        return (inputTokens * OPENAI_INPUT_COST_PER_MILLION / 1_000_000.0)
                + (outputTokens * OPENAI_OUTPUT_COST_PER_MILLION / 1_000_000.0);
    }

    public double calcularCustoProjetadoNuvemUsd(int inputTokens, int outputTokens) {
        return (inputTokens * OPENAI_INPUT_COST_PER_MILLION / 1_000_000.0)
                + (outputTokens * OPENAI_OUTPUT_COST_PER_MILLION / 1_000_000.0);
    }

    public void recordTrace(ChatTrace trace) {
        if (trace == null) return;

        double cost = trace.isCacheHit()
                ? 0.0
                : calcularCustoEstimadoUsd(trace.getProviderUsed(), trace.getInputTokens(), trace.getOutputTokens());
        trace.setEstimatedCostUsd(cost);

        totalRequests.incrementAndGet();
        totalTokens.addAndGet(trace.getTotalTokens());
        if (trace.isCacheHit()) totalCacheHits.incrementAndGet();
        if (trace.isFallbackTriggered()) totalFallbacks.incrementAndGet();

        chatTraceRepository.save(trace);

        log.info("TRACE [{}] Concluído em {}ms | Tokens: {} (in:{}/out:{}) | Custo: ${} | Provedor: {} | CacheHit: {} | Fallback: {}",
                trace.getTraceId().substring(0, 8),
                trace.getTotalLatencyMs(),
                trace.getTotalTokens(),
                trace.getInputTokens(),
                trace.getOutputTokens(),
                String.format(Locale.US, "%.6f", trace.getEstimatedCostUsd()),
                trace.getProviderUsed(),
                trace.isCacheHit(),
                trace.isFallbackTriggered());
    }

    public List<ChatTrace> getRecentTraces(int limit) {
        return chatTraceRepository.findRecent(limit);
    }

    public List<ChatTrace> getRecentTracesByEmpresa(UUID empresaId, int limit) {
        return chatTraceRepository.findRecentByEmpresaId(empresaId, limit);
    }

    public ObservabilityMetricsDTO getAggregatedMetricsByEmpresa(UUID empresaId) {
        List<ChatTrace> traces = chatTraceRepository.findAllByEmpresaId(empresaId);
        return buildAggregatedMetrics(traces);
    }

    public ObservabilityMetricsDTO getAggregatedMetrics() {
        Collection<ChatTrace> allTraces = chatTraceRepository.findAll();
        return buildAggregatedMetrics(allTraces);
    }

    /**
     * Gera série temporal bucketizada estilo Grafana com detecção automática de picos de custo, tokens e latência.
     * Suporta janelas: 1h, 6h, 24h, 7d, 30d.
     */
    public ObservabilityTimeseriesDTO getTimeseries(UUID empresaId, String rangeRaw) {
        String range = normalizarRange(rangeRaw);
        int bucketMinutes;
        int totalBuckets;
        DateTimeFormatter labelFmt;

        switch (range) {
            case "1h" -> {
                bucketMinutes = 5;
                totalBuckets = 12;
                labelFmt = DateTimeFormatter.ofPattern("HH:mm");
            }
            case "6h" -> {
                bucketMinutes = 15;
                totalBuckets = 24;
                labelFmt = DateTimeFormatter.ofPattern("HH:mm");
            }
            case "7d" -> {
                bucketMinutes = 360; // 6 horas
                totalBuckets = 28;
                labelFmt = DateTimeFormatter.ofPattern("dd/MM HH'h'");
            }
            case "30d" -> {
                bucketMinutes = 1440; // 24 horas
                totalBuckets = 30;
                labelFmt = DateTimeFormatter.ofPattern("dd/MM");
            }
            default -> {
                range = "24h";
                bucketMinutes = 60;
                totalBuckets = 24;
                labelFmt = DateTimeFormatter.ofPattern("HH:mm");
            }
        }

        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        LocalDateTime to = alinharParaBucket(now, bucketMinutes).plusMinutes(bucketMinutes);
        LocalDateTime from = to.minusMinutes((long) bucketMinutes * totalBuckets);

        List<ChatTrace> traces = chatTraceRepository.findByPeriod(empresaId, from, now.plusMinutes(1));

        // Inicializa todos os buckets da janela temporal
        List<List<ChatTrace>> bucketTraces = new ArrayList<>(totalBuckets);
        List<LocalDateTime> bucketStarts = new ArrayList<>(totalBuckets);
        for (int i = 0; i < totalBuckets; i++) {
            bucketTraces.add(new ArrayList<>());
            bucketStarts.add(from.plusMinutes((long) i * bucketMinutes));
        }

        for (ChatTrace t : traces) {
            if (t.getTimestamp() == null) continue;
            long diffMin = Duration.between(from, t.getTimestamp()).toMinutes();
            int idx = (int) (diffMin / bucketMinutes);
            if (idx < 0) continue;
            if (idx >= totalBuckets) idx = totalBuckets - 1;
            bucketTraces.get(idx).add(t);
        }

        ObservabilityTimeseriesDTO dto = new ObservabilityTimeseriesDTO();
        dto.setRange(range);
        dto.setBucketMinutes(bucketMinutes);
        dto.setFrom(from);
        dto.setTo(to);

        List<ObservabilityTimeseriesDTO.BucketPoint> points = new ArrayList<>(totalBuckets);
        List<Double> activeLatencies = new ArrayList<>();
        List<Double> activeCosts = new ArrayList<>();
        List<Double> activeTokens = new ArrayList<>();

        for (int i = 0; i < totalBuckets; i++) {
            LocalDateTime start = bucketStarts.get(i);
            List<ChatTrace> list = bucketTraces.get(i);

            ObservabilityTimeseriesDTO.BucketPoint pt = new ObservabilityTimeseriesDTO.BucketPoint();
            pt.setTimestamp(start.toString());
            pt.setLabel(start.format(labelFmt));

            if (!list.isEmpty()) {
                long reqs = list.size();
                long inTok = 0, outTok = 0, totTok = 0, hits = 0, fbs = 0, tools = 0;
                long sumLat = 0, maxLat = 0, sumLlm = 0, sumRag = 0, sumTool = 0;
                double cost = 0.0, projCost = 0.0;
                List<Long> lats = new ArrayList<>(list.size());

                for (ChatTrace t : list) {
                    inTok += t.getInputTokens();
                    outTok += t.getOutputTokens();
                    totTok += t.getTotalTokens();
                    if (t.isCacheHit()) hits++;
                    if (t.isFallbackTriggered()) fbs++;
                    if (t.getToolsUsed() != null) tools += t.getToolsUsed().size();

                    long lat = t.getTotalLatencyMs();
                    sumLat += lat;
                    if (lat > maxLat) maxLat = lat;
                    lats.add(lat);

                    sumLlm += t.getLlmInferenceTimeMs();
                    sumRag += t.getRagRetrievalTimeMs();
                    sumTool += t.getToolExecutionTimeMs();

                    cost += t.getEstimatedCostUsd();
                    projCost += t.isCacheHit() ? 0.0 : calcularCustoProjetadoNuvemUsd(t.getInputTokens(), t.getOutputTokens());
                }

                Collections.sort(lats);
                int p95Idx = Math.max(0, (int) Math.ceil(lats.size() * 0.95) - 1);

                pt.setRequests(reqs);
                pt.setAvgLatencyMs((double) sumLat / reqs);
                pt.setP95LatencyMs(lats.get(p95Idx));
                pt.setMaxLatencyMs(maxLat);
                pt.setAvgLlmMs((double) sumLlm / reqs);
                pt.setAvgRagMs((double) sumRag / reqs);
                pt.setAvgToolMs((double) sumTool / reqs);
                pt.setInputTokens(inTok);
                pt.setOutputTokens(outTok);
                pt.setTotalTokens(totTok);
                pt.setEstimatedCostUsd(cost);
                pt.setProjectedCloudCostUsd(projCost);
                pt.setCacheHits(hits);
                pt.setFallbacks(fbs);
                pt.setToolCalls(tools);

                activeLatencies.add(pt.getP95LatencyMs());
                activeCosts.add(projCost);
                activeTokens.add((double) totTok);
            }
            points.add(pt);
        }

        // Thresholds dinâmicos para detecção de picos (média + 1.5 * desvio padrão, com piso mínimo sensato)
        double latencyThreshold = Math.max(3000.0, calcularThresholdPico(activeLatencies));
        double costThreshold = Math.max(0.0005, calcularThresholdPico(activeCosts));
        double tokenThreshold = Math.max(2500.0, calcularThresholdPico(activeTokens));

        int costSpikes = 0;
        int latencySpikes = 0;
        int tokenSpikes = 0;
        double peakCost = 0.0;
        long peakTokensBucket = 0L;

        for (ObservabilityTimeseriesDTO.BucketPoint pt : points) {
            if (pt.getRequests() == 0) continue;
            double refCost = pt.getEstimatedCostUsd() > 0 ? pt.getEstimatedCostUsd() : pt.getProjectedCloudCostUsd();
            if (refCost > peakCost) peakCost = refCost;
            if (pt.getTotalTokens() > peakTokensBucket) peakTokensBucket = pt.getTotalTokens();

            if (pt.getP95LatencyMs() >= latencyThreshold) {
                pt.setLatencySpike(true);
                latencySpikes++;
            }
            if (refCost >= costThreshold) {
                pt.setCostSpike(true);
                costSpikes++;
            }
            if (pt.getTotalTokens() >= tokenThreshold) {
                pt.setTokenSpike(true);
                tokenSpikes++;
            }
        }

        dto.setBuckets(points);

        // Resumo consolidado do período + quebra por provedor
        ObservabilityTimeseriesDTO.Summary summary = new ObservabilityTimeseriesDTO.Summary();
        summary.setCostSpikeThresholdUsd(costThreshold);
        summary.setLatencySpikeThresholdMs(latencyThreshold);
        summary.setTokenSpikeThreshold(tokenThreshold);
        summary.setCostSpikeCount(costSpikes);
        summary.setLatencySpikeCount(latencySpikes);
        summary.setTokenSpikeCount(tokenSpikes);
        summary.setPeakCostUsd(peakCost);
        summary.setPeakTokensInBucket(peakTokensBucket);

        Map<String, List<ChatTrace>> porProvedor = new LinkedHashMap<>();
        if (!traces.isEmpty()) {
            long reqCount = traces.size();
            long inSum = 0, outSum = 0, totSum = 0, hits = 0, fbs = 0, peakLat = 0;
            double costSum = 0.0, projCostSum = 0.0;
            List<Long> allLats = new ArrayList<>(traces.size());

            for (ChatTrace t : traces) {
                inSum += t.getInputTokens();
                outSum += t.getOutputTokens();
                totSum += t.getTotalTokens();
                if (t.isCacheHit()) hits++;
                if (t.isFallbackTriggered()) fbs++;
                long lat = t.getTotalLatencyMs();
                if (lat > peakLat) peakLat = lat;
                allLats.add(lat);
                costSum += t.getEstimatedCostUsd();
                projCostSum += t.isCacheHit() ? 0.0 : calcularCustoProjetadoNuvemUsd(t.getInputTokens(), t.getOutputTokens());

                String provName = t.getProviderUsed() != null ? t.getProviderUsed().name() : "DESCONHECIDO";
                porProvedor.computeIfAbsent(provName, k -> new ArrayList<>()).add(t);
            }

            Collections.sort(allLats);
            int p95Idx = Math.max(0, (int) Math.ceil(allLats.size() * 0.95) - 1);

            summary.setTotalRequests(reqCount);
            summary.setInputTokens(inSum);
            summary.setOutputTokens(outSum);
            summary.setTotalTokens(totSum);
            summary.setTotalCostUsd(costSum);
            summary.setProjectedCloudCostUsd(projCostSum);
            summary.setAvgLatencyMs(allLats.stream().mapToLong(Long::longValue).average().orElse(0.0));
            summary.setP95LatencyMs(allLats.get(p95Idx));
            summary.setPeakLatencyMs(peakLat);
            summary.setAvgTokensPerRequest((double) totSum / reqCount);
            summary.setCacheHitRatePercent(((double) hits / reqCount) * 100.0);
            summary.setFallbackRatePercent(((double) fbs / reqCount) * 100.0);
        }
        dto.setSummary(summary);

        List<ObservabilityTimeseriesDTO.ProviderBreakdown> breakdowns = new ArrayList<>();
        for (Map.Entry<String, List<ChatTrace>> entry : porProvedor.entrySet()) {
            List<ChatTrace> list = entry.getValue();
            long reqs = list.size();
            long totTok = 0, toolCalls = 0, cacheHits = 0;
            double cost = 0.0, projCost = 0.0;
            List<Long> lats = new ArrayList<>(list.size());
            for (ChatTrace t : list) {
                totTok += t.getTotalTokens();
                if (t.getToolsUsed() != null) toolCalls += t.getToolsUsed().size();
                if (t.isCacheHit()) cacheHits++;
                cost += t.getEstimatedCostUsd();
                projCost += t.isCacheHit() ? 0.0 : calcularCustoProjetadoNuvemUsd(t.getInputTokens(), t.getOutputTokens());
                lats.add(t.getTotalLatencyMs());
            }
            Collections.sort(lats);
            int p95Idx = Math.max(0, (int) Math.ceil(lats.size() * 0.95) - 1);

            ObservabilityTimeseriesDTO.ProviderBreakdown pb = new ObservabilityTimeseriesDTO.ProviderBreakdown();
            pb.setProvider(entry.getKey());
            pb.setRequests(reqs);
            pb.setTotalTokens(totTok);
            pb.setAvgTokensPerRequest(reqs > 0 ? (double) totTok / reqs : 0.0);
            pb.setAvgLatencyMs(lats.stream().mapToLong(Long::longValue).average().orElse(0.0));
            pb.setP95LatencyMs(lats.isEmpty() ? 0.0 : lats.get(p95Idx));
            pb.setTotalCostUsd(cost);
            pb.setProjectedCloudCostUsd(projCost);
            pb.setToolCalls(toolCalls);
            pb.setCacheHits(cacheHits);
            breakdowns.add(pb);
        }
        dto.setProviders(breakdowns);
        return dto;
    }

    private String normalizarRange(String rangeRaw) {
        if (rangeRaw == null || rangeRaw.isBlank()) return "24h";
        return switch (rangeRaw.trim().toLowerCase(Locale.ROOT)) {
            case "1h", "6h", "24h", "7d", "30d" -> rangeRaw.trim().toLowerCase(Locale.ROOT);
            default -> "24h";
        };
    }

    private LocalDateTime alinharParaBucket(LocalDateTime dt, int bucketMinutes) {
        if (bucketMinutes >= 1440) {
            return dt.toLocalDate().atStartOfDay();
        }
        if (bucketMinutes >= 60) {
            int stepHours = bucketMinutes / 60;
            int alignedHour = (dt.getHour() / stepHours) * stepHours;
            return dt.toLocalDate().atTime(alignedHour, 0);
        }
        int alignedMin = (dt.getMinute() / bucketMinutes) * bucketMinutes;
        return dt.withMinute(alignedMin).withSecond(0).withNano(0);
    }

    /**
     * Calcula threshold robusto contra outliers usando Mediana + MAD (Median Absolute Deviation),
     * evitando que um único pico extremo mascare a si mesmo como ocorre com média + desvio padrão.
     */
    private double calcularThresholdPico(List<Double> values) {
        if (values == null || values.isEmpty()) return 0.0;
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        double median = calcularMediana(sorted);
        if (sorted.size() < 2) {
            return median * 1.8;
        }
        List<Double> absDevs = new ArrayList<>(sorted.size());
        for (double v : sorted) {
            absDevs.add(Math.abs(v - median));
        }
        Collections.sort(absDevs);
        double mad = calcularMediana(absDevs);
        double robustThreshold = mad > 0 ? (median + 3.0 * mad) : (median * 2.0);
        return Math.max(median * 1.8, robustThreshold);
    }

    private double calcularMediana(List<Double> sorted) {
        int n = sorted.size();
        if (n == 0) return 0.0;
        if (n % 2 == 1) return sorted.get(n / 2);
        return (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }

    private ObservabilityMetricsDTO buildAggregatedMetrics(Collection<ChatTrace> traces) {
        ObservabilityMetricsDTO dto = new ObservabilityMetricsDTO();
        if (traces == null || traces.isEmpty()) {
            dto.setTotalRequests(0);
            dto.setTotalTokensConsumed(0);
            dto.setAvgLatencyMs(0.0);
            dto.setP95LatencyMs(0.0);
            dto.setCacheHitRatePercent(0.0);
            dto.setFallbackRatePercent(0.0);
            dto.setTotalEstimatedCostUsd(0.0);
            dto.setProviderDistribution(Collections.emptyMap());
            return dto;
        }

        long reqCount = traces.size();
        long tokensSum = 0L;
        long hits = 0L;
        long fallbacks = 0L;
        double totalCost = 0.0;
        List<Long> latencies = new ArrayList<>();
        Map<String, Long> providers = new HashMap<>();

        for (ChatTrace t : traces) {
            tokensSum += t.getTotalTokens();
            if (t.isCacheHit()) hits++;
            if (t.isFallbackTriggered()) fallbacks++;
            latencies.add(t.getTotalLatencyMs());
            totalCost += t.getEstimatedCostUsd();

            String prov = t.getProviderUsed() != null ? t.getProviderUsed().name() : "DESCONHECIDO";
            providers.put(prov, providers.getOrDefault(prov, 0L) + 1);
        }

        dto.setTotalRequests(reqCount);
        dto.setTotalTokensConsumed(tokensSum);
        dto.setCacheHitRatePercent(((double) hits / reqCount) * 100.0);
        dto.setFallbackRatePercent(((double) fallbacks / reqCount) * 100.0);
        dto.setTotalEstimatedCostUsd(totalCost);
        dto.setProviderDistribution(providers);

        Collections.sort(latencies);
        double avg = latencies.stream().mapToLong(Long::longValue).average().orElse(0.0);
        dto.setAvgLatencyMs(avg);
        int p95Index = (int) Math.ceil(latencies.size() * 0.95) - 1;
        dto.setP95LatencyMs(latencies.get(Math.max(0, p95Index)));
        return dto;
    }
}
