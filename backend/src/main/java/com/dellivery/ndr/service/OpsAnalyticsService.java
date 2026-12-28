package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.domain.LanguageSupport;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OpsAnalyticsService {

    private final ShipmentRepository shipmentRepo;
    private final MessageRepository messageRepo;
    private final RescueOutcomeRepository outcomeRepo;
    private final AiUsageLogRepository aiUsageRepo;
    private final BrandConfigRepository brandRepo;
    private final AiCostLedgerService costLedger;

    public OpsAnalyticsService(
            ShipmentRepository shipmentRepo,
            MessageRepository messageRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger
    ) {
        this.shipmentRepo = shipmentRepo;
        this.messageRepo = messageRepo;
        this.outcomeRepo = outcomeRepo;
        this.aiUsageRepo = aiUsageRepo;
        this.brandRepo = brandRepo;
        this.costLedger = costLedger;
    }

    public Map<String, Object> computeSummary() {
        List<Shipment> shipments = shipmentRepo.findAll();
        List<RescueOutcome> outcomes = outcomeRepo.findAll();
        List<AiUsageLog> logs = aiUsageRepo.findAll();

        long totalNdrs = shipments.size();
        long reachedCount = messageRepo.findAll().stream()
                .filter(m -> "OUTBOUND".equalsIgnoreCase(m.getDirection()))
                .map(Message::getAwb)
                .distinct()
                .count();
        long rescuedCount = outcomes.stream().filter(o -> o.getOutcome().startsWith("RESCUED_")).count();
        long rtoCount = outcomes.stream().filter(o -> o.getOutcome().startsWith("RTO_")).count();
        long optOutCount = shipments.stream().filter(Shipment::isOptedOut).count();

        BigDecimal totalCostUsd = logs.stream().map(AiUsageLog::getCostUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal costPerRescueUsd = rescuedCount == 0 ? BigDecimal.ZERO
                : totalCostUsd.divide(BigDecimal.valueOf(rescuedCount), 8, RoundingMode.HALF_UP);

        List<Long> resSecs = new ArrayList<>();
        long resSum = 0L;
        for (RescueOutcome o : outcomes) {
            if (o.getResolutionSeconds() != null) {
                resSecs.add(o.getResolutionSeconds());
                resSum += o.getResolutionSeconds();
            }
        }
        resSecs.sort(Long::compareTo);
        long medianResolutionSeconds = resSecs.isEmpty() ? 0 : resSecs.get(resSecs.size() / 2);
        double averageResolutionSeconds = resSecs.isEmpty() ? 0.0 : (resSum * 1.0) / resSecs.size();

        Map<String, Long> byBrand = new HashMap<>();
        Map<String, Long> byReason = new HashMap<>();
        Map<String, Long> byLanguage = new HashMap<>();
        Map<String, String> awbToBrand = new HashMap<>();
        for (Shipment s : shipments) {
            String brandLabel = !blank(s.getBrandName()) ? s.getBrandName().trim()
                    : (!blank(s.getBrandCode()) ? s.getBrandCode().trim() : "Unknown");
            byBrand.merge(brandLabel, 1L, Long::sum);
            byReason.merge(NdrReasonCode.normalize(s.getReasonCode()), 1L, Long::sum);
            byLanguage.merge(LanguageSupport.normalize(s.getPreferredLanguage()), 1L, Long::sum);
            awbToBrand.put(s.getAwb(), brandLabel);
        }

        Map<String, Long> rtoCountByBrand = new HashMap<>();
        Map<String, Long> rescuedCountByBrand = new HashMap<>();
        for (RescueOutcome o : outcomes) {
            String brandLabel = awbToBrand.getOrDefault(o.getAwb(),
                    !blank(o.getBrandCode()) ? o.getBrandCode().trim() : "Unknown");
            if (o.getOutcome() != null && o.getOutcome().startsWith("RTO_")) {
                rtoCountByBrand.merge(brandLabel, 1L, Long::sum);
            } else if (o.getOutcome() != null && o.getOutcome().startsWith("RESCUED_")) {
                rescuedCountByBrand.merge(brandLabel, 1L, Long::sum);
            }
        }

        Map<String, Map<String, Object>> rtoByBrand = new LinkedHashMap<>();
        List<Map<String, Object>> brandPerformance = new ArrayList<>();
        List<Map<String, Object>> rtoBrandBreakdown = new ArrayList<>();
        byBrand.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .forEach(e -> {
                    long brandTotal = e.getValue();
                    long brandRto = rtoCountByBrand.getOrDefault(e.getKey(), 0L);
                    long brandRescued = rescuedCountByBrand.getOrDefault(e.getKey(), 0L);
                    int brandRescueRate = brandTotal == 0 ? 0 : (int) Math.round((brandRescued * 100.0) / brandTotal);
                    double rtoRate = brandTotal == 0 ? 0.0 : Math.round(((brandRto * 100.0) / brandTotal) * 10.0) / 10.0;
                    rtoByBrand.put(e.getKey(), Map.of(
                            "total", brandTotal,
                            "rtoCount", brandRto,
                            "rtoRatePercent", rtoRate
                    ));
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("brand", e.getKey());
                    row.put("totalNdr", brandTotal);
                    row.put("rescued", brandRescued);
                    row.put("rtoConfirmed", brandRto);
                    row.put("rescueRate", brandRescueRate);
                    brandPerformance.add(row);
                });

        rtoByBrand.entrySet().stream()
                .sorted((a, b) -> Long.compare(
                        ((Number) b.getValue().get("rtoCount")).longValue(),
                        ((Number) a.getValue().get("rtoCount")).longValue()))
                .forEach(e -> {
                    long cnt = ((Number) e.getValue().get("rtoCount")).longValue();
                    double rate = ((Number) e.getValue().get("rtoRatePercent")).doubleValue();
                    int pct = totalNdrs == 0 ? 0 : (int) Math.round((cnt * 100.0) / totalNdrs);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", e.getKey());
                    item.put("count", cnt);
                    item.put("pct", pct);
                    item.put("displayLabel", cnt + " (" + rate + "%)");
                    rtoBrandBreakdown.add(item);
                });

        Map<String, Long> sortedByReason = new LinkedHashMap<>();
        List<Map<String, Object>> reasonBreakdown = new ArrayList<>();
        byReason.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .forEach(e -> {
                    sortedByReason.put(e.getKey(), e.getValue());
                    int pct = totalNdrs == 0 ? 0 : (int) Math.round((e.getValue() * 100.0) / totalNdrs);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", e.getKey());
                    item.put("count", e.getValue());
                    item.put("pct", pct);
                    item.put("displayLabel", e.getValue() + " (" + pct + "%)");
                    reasonBreakdown.add(item);
                });

        Map<String, Long> sortedByLanguage = new LinkedHashMap<>();
        List<Map<String, Object>> languageBreakdown = new ArrayList<>();
        byLanguage.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> {
                    sortedByLanguage.put(e.getKey(), e.getValue());
                    int pct = totalNdrs == 0 ? 0 : (int) Math.round((e.getValue() * 100.0) / totalNdrs);
                    String label = LanguageSupport.label(e.getKey());
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("lang", e.getKey());
                    item.put("name", label);
                    item.put("label", label);
                    item.put("count", e.getValue());
                    item.put("pct", pct);
                    item.put("displayLabel", e.getValue() + " (" + pct + "%)");
                    languageBreakdown.add(item);
                });

        Map<String, Long> sortedByBrand = new LinkedHashMap<>();
        byBrand.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .forEach(e -> sortedByBrand.put(e.getKey(), e.getValue()));

        Map<String, long[]> modelTokens = new HashMap<>();
        Map<String, BigDecimal> modelCostUsd = new HashMap<>();
        for (AiUsageLog log : logs) {
            String model = log.getModelName() == null ? "unknown" : log.getModelName();
            long[] acc = modelTokens.computeIfAbsent(model, k -> new long[5]);
            acc[0] += 1L;
            acc[1] += log.getPromptTokens() + log.getQuestionTokens();
            acc[2] += log.getCachedInputTokens();
            acc[3] += log.getOutputTokens();
            acc[4] += log.getThoughtTokens();
            BigDecimal logCost = log.getCostUsd() == null ? BigDecimal.ZERO : log.getCostUsd();
            modelCostUsd.merge(model, logCost, BigDecimal::add);
        }
        Map<String, Map<String, Object>> byModel = new HashMap<>();
        for (Map.Entry<String, long[]> e : modelTokens.entrySet()) {
            long[] acc = e.getValue();
            BigDecimal usd = modelCostUsd.getOrDefault(e.getKey(), BigDecimal.ZERO);
            byModel.put(e.getKey(), Map.of(
                    "calls", acc[0],
                    "inputTokens", acc[1],
                    "cachedTokens", acc[2],
                    "outputTokens", acc[3],
                    "thinkingTokens", acc[4],
                    "costUsd", usd,
                    "costInr", costLedger.toInr(usd)
            ));
        }

        double rescueRatePct = totalNdrs == 0 ? 0.0 : (rescuedCount * 100.0) / totalNdrs;

        Map<String, Object> resp = new HashMap<>();
        resp.put("totalNdrs", totalNdrs);
        resp.put("reached", reachedCount);
        resp.put("contacted", reachedCount);
        resp.put("rescuedCount", rescuedCount);
        resp.put("rescuedRatePercent", Math.round(rescueRatePct * 10.0) / 10.0);
        resp.put("rtoCount", rtoCount);
        resp.put("optOutCount", optOutCount);
        resp.put("medianResolutionSeconds", medianResolutionSeconds);
        resp.put("averageResolutionSeconds", Math.round(averageResolutionSeconds * 10.0) / 10.0);
        resp.put("totalAiCalls", logs.size());
        resp.put("totalAiCostUsd", totalCostUsd);
        resp.put("totalAiCostInr", costLedger.toInr(totalCostUsd));
        resp.put("costPerRescueUsd", costPerRescueUsd);
        resp.put("costPerRescueInr", costLedger.toInr(costPerRescueUsd));
        resp.put("byBrand", sortedByBrand);
        resp.put("rtoByBrand", rtoByBrand);
        resp.put("byModel", byModel);
        resp.put("byReason", sortedByReason);
        resp.put("byLanguage", sortedByLanguage);
        resp.put("brandPerformance", brandPerformance);
        resp.put("rtoBrandBreakdown", rtoBrandBreakdown);
        resp.put("reasonBreakdown", reasonBreakdown);
        resp.put("languageBreakdown", languageBreakdown);
        resp.put("brands", brandRepo.findAll());
        return resp;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
