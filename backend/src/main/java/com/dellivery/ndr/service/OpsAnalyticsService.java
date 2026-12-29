package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.domain.LanguageSupport;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OpsAnalyticsService {

    public static final String CACHE_KEY_SUMMARY = RedisScratchpadService.KEY_PREFIX + "analytics:summary";
    private static final Duration CACHE_TTL_SUMMARY = Duration.ofSeconds(30);

    private final JdbcTemplate jdbcTemplate;
    private final BrandConfigRepository brandRepo;
    private final AiCostLedgerService costLedger;
    private final RedisScratchpadService redis;
    private final ObjectMapper objectMapper;

    public OpsAnalyticsService(
            JdbcTemplate jdbcTemplate,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger,
            RedisScratchpadService redis,
            ObjectMapper objectMapper
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.brandRepo = brandRepo;
        this.costLedger = costLedger;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> computeSummary() {
        if (redis != null && objectMapper != null) {
            var cached = redis.getCachedJson(CACHE_KEY_SUMMARY);
            if (cached.isPresent()) {
                try {
                    return objectMapper.readValue(cached.get(), new TypeReference<>() {});
                } catch (Exception ignored) {
                    // Fall through and recompute from PostgreSQL
                }
            }
        }
        Map<String, Object> summary = computeSummaryFromDb();
        if (redis != null && objectMapper != null) {
            try {
                redis.putCachedJson(CACHE_KEY_SUMMARY, objectMapper.writeValueAsString(summary), CACHE_TTL_SUMMARY);
            } catch (Exception ignored) {
                // Non-fatal cache write failure
            }
        }
        return summary;
    }

    private Map<String, Object> computeSummaryFromDb() {
        long[] shipmentTotals = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) AS total_ndrs,
                       COALESCE(SUM(CASE WHEN opted_out THEN 1 ELSE 0 END), 0) AS opt_out_count
                FROM shipments
                """,
                (rs, rowNum) -> new long[]{rs.getLong("total_ndrs"), rs.getLong("opt_out_count")}
        );
        long totalNdrs = shipmentTotals == null ? 0L : shipmentTotals[0];
        long optOutCount = shipmentTotals == null ? 0L : shipmentTotals[1];

        Long reachedRaw = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(DISTINCT c.shipment_id)
                FROM messages m
                JOIN conversations c ON c.id = m.conversation_id
                WHERE m.direction = 'OUTBOUND'
                """,
                Long.class
        );
        long reachedCount = reachedRaw == null ? 0L : reachedRaw;

        // Aggregate shipment breakdowns directly in PostgreSQL (zero full-table findAll)
        Map<String, Long> byBrand = new HashMap<>();
        jdbcTemplate.query(
                """
                SELECT CASE
                           WHEN b.brand_name IS NOT NULL AND TRIM(b.brand_name) <> '' THEN TRIM(b.brand_name)
                           WHEN s.brand_code IS NOT NULL AND TRIM(s.brand_code) <> '' THEN TRIM(s.brand_code)
                           ELSE 'Unknown'
                       END AS label,
                       COUNT(*) AS cnt
                FROM shipments s
                LEFT JOIN brand_configs b ON b.brand_code = s.brand_code
                GROUP BY label
                """,
                rs -> {
                    byBrand.merge(rs.getString("label"), rs.getLong("cnt"), Long::sum);
                }
        );

        Map<String, Long> byReason = new HashMap<>();
        jdbcTemplate.query(
                "SELECT reason_code, COUNT(*) AS cnt FROM shipments GROUP BY reason_code",
                rs -> {
                    byReason.merge(NdrReasonCode.normalize(rs.getString("reason_code")), rs.getLong("cnt"), Long::sum);
                }
        );

        Map<String, Long> byLanguage = new HashMap<>();
        jdbcTemplate.query(
                "SELECT preferred_language, COUNT(*) AS cnt FROM shipments GROUP BY preferred_language",
                rs -> {
                    byLanguage.merge(LanguageSupport.normalize(rs.getString("preferred_language")), rs.getLong("cnt"), Long::sum);
                }
        );

        // Aggregate rescue_outcomes grouped by brand label and outcome prefix
        long rescuedCount = 0L;
        long rtoCount = 0L;
        Map<String, Long> rtoCountByBrand = new HashMap<>();
        Map<String, Long> rescuedCountByBrand = new HashMap<>();
        List<Object[]> outcomeRows = jdbcTemplate.query(
                """
                SELECT CASE
                           WHEN b.brand_name IS NOT NULL AND TRIM(b.brand_name) <> '' THEN TRIM(b.brand_name)
                           WHEN o.brand_code IS NOT NULL AND TRIM(o.brand_code) <> '' THEN TRIM(o.brand_code)
                           ELSE 'Unknown'
                       END AS label,
                       o.outcome AS outcome,
                       COUNT(*) AS cnt
                FROM rescue_outcomes o
                LEFT JOIN shipments s ON s.id = o.shipment_id
                LEFT JOIN brand_configs b ON b.brand_code = COALESCE(s.brand_code, o.brand_code)
                GROUP BY label, o.outcome
                """,
                (rs, rowNum) -> new Object[]{rs.getString("label"), rs.getString("outcome"), rs.getLong("cnt")}
        );
        for (Object[] row : outcomeRows) {
            String brandLabel = (String) row[0];
            String outcome = (String) row[1];
            long cnt = (Long) row[2];
            if (outcome != null && outcome.startsWith("RESCUED_")) {
                rescuedCount += cnt;
                rescuedCountByBrand.merge(brandLabel, cnt, Long::sum);
            } else if (outcome != null && outcome.startsWith("RTO_")) {
                rtoCount += cnt;
                rtoCountByBrand.merge(brandLabel, cnt, Long::sum);
            }
        }

        // Resolution time stats: single-row SQL aggregate (avoids loading all rows into JVM)
        double[] resStats = jdbcTemplate.queryForObject(
                """
                SELECT COALESCE(PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY resolution_seconds), 0) AS median_sec,
                       COALESCE(AVG(resolution_seconds), 0) AS avg_sec
                FROM rescue_outcomes
                WHERE resolution_seconds IS NOT NULL
                """,
                (rs, rowNum) -> new double[]{rs.getDouble("median_sec"), rs.getDouble("avg_sec")}
        );
        long medianResolutionSeconds = resStats == null ? 0L : Math.round(resStats[0]);
        double averageResolutionSeconds = resStats == null ? 0.0 : resStats[1];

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

        // Aggregate ai_usage_logs joined to normalized ai_models table
        long totalAiCalls = 0L;
        BigDecimal totalCostUsd = BigDecimal.ZERO;
        Map<String, Map<String, Object>> byModel = new HashMap<>();
        List<Object[]> modelRows = jdbcTemplate.query(
                """
                SELECT COALESCE(m.model_name, 'unknown') AS model_name,
                       COUNT(*) AS calls,
                       COALESCE(SUM(l.prompt_tokens + l.question_tokens), 0) AS input_tokens,
                       COALESCE(SUM(l.cached_input_tokens), 0) AS cached_tokens,
                       COALESCE(SUM(l.output_tokens), 0) AS output_tokens,
                       COALESCE(SUM(l.cost_usd), 0) AS cost_usd
                FROM ai_usage_logs l
                LEFT JOIN ai_models m ON m.id = l.ai_model_id
                GROUP BY COALESCE(m.model_name, 'unknown')
                """,
                (rs, rowNum) -> new Object[]{
                        rs.getString("model_name"),
                        rs.getLong("calls"),
                        rs.getLong("input_tokens"),
                        rs.getLong("cached_tokens"),
                        rs.getLong("output_tokens"),
                        rs.getBigDecimal("cost_usd")
                }
        );
        for (Object[] row : modelRows) {
            String model = (String) row[0];
            long calls = (Long) row[1];
            BigDecimal usd = row[5] == null ? BigDecimal.ZERO : (BigDecimal) row[5];
            totalAiCalls += calls;
            totalCostUsd = totalCostUsd.add(usd);
            byModel.put(model, Map.of(
                    "calls", calls,
                    "inputTokens", row[2],
                    "cachedTokens", row[3],
                    "outputTokens", row[4],
                    "costUsd", usd,
                    "costInr", costLedger.toInr(usd)
            ));
        }

        BigDecimal costPerRescueUsd = rescuedCount == 0 ? BigDecimal.ZERO
                : totalCostUsd.divide(BigDecimal.valueOf(rescuedCount), 8, RoundingMode.HALF_UP);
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
        resp.put("totalAiCalls", totalAiCalls);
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
}
