package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpsAnalyticsServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void aggregatesAnalyticsKpisAndExactTokenCostMathByModelAndBrand() {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:analytics_" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        jdbc.execute("""
                CREATE TABLE brand_configs (
                    brand_name VARCHAR(128) PRIMARY KEY
                )
                """);
        jdbc.execute("""
                CREATE TABLE languages (
                    code VARCHAR(16) PRIMARY KEY,
                    label VARCHAR(64) NOT NULL
                )
                """);
        jdbc.update("INSERT INTO languages (code, label) VALUES (?, ?), (?, ?), (?, ?)",
                "en", "English", "hi", "हिन्दी", "ta", "தமிழ்");
        jdbc.execute("""
                CREATE TABLE shipments (
                    id BIGSERIAL PRIMARY KEY,
                    awb VARCHAR(64) UNIQUE,
                    brand_name VARCHAR(128),
                    reason_code VARCHAR(64),
                    preferred_language VARCHAR(16) REFERENCES languages(code),
                    status VARCHAR(40) DEFAULT 'NDR_OPEN'
                )
                """);
        jdbc.execute("""
                CREATE TABLE conversations (
                    id BIGSERIAL PRIMARY KEY,
                    shipment_id BIGINT NOT NULL REFERENCES shipments(id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE messages (
                    id BIGSERIAL PRIMARY KEY,
                    conversation_id BIGINT NOT NULL REFERENCES conversations(id),
                    direction VARCHAR(16)
                )
                """);
        jdbc.execute("""
                CREATE TABLE rescue_outcomes (
                    id BIGSERIAL PRIMARY KEY,
                    shipment_id BIGINT NOT NULL REFERENCES shipments(id),
                    brand_name VARCHAR(128),
                    outcome VARCHAR(48),
                    resolution_seconds BIGINT
                )
                """);
        jdbc.execute("""
                CREATE TABLE ai_models (
                    model_name VARCHAR(64) PRIMARY KEY
                )
                """);
        jdbc.execute("""
                CREATE TABLE ai_usage_logs (
                    id BIGSERIAL PRIMARY KEY,
                    model_name VARCHAR(64),
                    prompt_tokens INTEGER DEFAULT 0,
                    cached_input_tokens INTEGER DEFAULT 0,
                    question_tokens INTEGER DEFAULT 0,
                    output_tokens INTEGER DEFAULT 0,
                    cost_usd NUMERIC(12, 8) DEFAULT 0.00000000
                )
                """);

        jdbc.update("INSERT INTO brand_configs (brand_name) VALUES (?)", "Wakefit");
        jdbc.update("INSERT INTO brand_configs (brand_name) VALUES (?)", "boAt");
        jdbc.update("INSERT INTO brand_configs (brand_name) VALUES (?)", "Custom Dynamic Brand");

        jdbc.update("INSERT INTO shipments (id, awb, brand_name, reason_code, preferred_language, status) VALUES (?, ?, ?, ?, ?, ?)",
                1L, "AWB-1", "Wakefit", "CUSTOMER_UNAVAILABLE", "en", "NDR_OPEN");
        jdbc.update("INSERT INTO shipments (id, awb, brand_name, reason_code, preferred_language, status) VALUES (?, ?, ?, ?, ?, ?)",
                2L, "AWB-2", "Wakefit", "ADDRESS_ISSUE", "hi", "NDR_OPEN");
        jdbc.update("INSERT INTO shipments (id, awb, brand_name, reason_code, preferred_language, status) VALUES (?, ?, ?, ?, ?, ?)",
                3L, "AWB-3", "boAt", "COD_NOT_READY", "ta", "OPTED_OUT");
        jdbc.update("INSERT INTO shipments (id, awb, brand_name, reason_code, preferred_language, status) VALUES (?, ?, ?, ?, ?, ?)",
                4L, "AWB-4", "Custom Dynamic Brand", "ADDRESS_ISSUE", "en", "NDR_OPEN");

        jdbc.update("INSERT INTO conversations (id, shipment_id) VALUES (?, ?)", 10L, 1L);
        jdbc.update("INSERT INTO conversations (id, shipment_id) VALUES (?, ?)", 20L, 2L);

        jdbc.update("INSERT INTO messages (conversation_id, direction) VALUES (?, ?)", 10L, "OUTBOUND");
        jdbc.update("INSERT INTO messages (conversation_id, direction) VALUES (?, ?)", 20L, "OUTBOUND");
        jdbc.update("INSERT INTO messages (conversation_id, direction) VALUES (?, ?)", 20L, "INBOUND");

        jdbc.update("INSERT INTO rescue_outcomes (shipment_id, brand_name, outcome, resolution_seconds) VALUES (?, ?, ?, ?)",
                1L, "Wakefit", "RESCUED_REATTEMPT", 120L);
        jdbc.update("INSERT INTO rescue_outcomes (shipment_id, brand_name, outcome, resolution_seconds) VALUES (?, ?, ?, ?)",
                2L, "Wakefit", "RTO_CONFIRMED", 300L);
        jdbc.update("INSERT INTO rescue_outcomes (shipment_id, brand_name, outcome, resolution_seconds) VALUES (?, ?, ?, ?)",
                3L, "boAt", "RESCUED_PREPAID", 180L);

        jdbc.update("INSERT INTO ai_models (model_name) VALUES (?)", "gemini-decision-2");
        jdbc.update("INSERT INTO ai_models (model_name) VALUES (?)", "gemini-3.5-flash-lite");
        jdbc.update("INSERT INTO ai_usage_logs (model_name, prompt_tokens, cached_input_tokens, question_tokens, output_tokens, cost_usd) VALUES (?, ?, ?, ?, ?, ?)",
                "gemini-decision-2", 1000, 0, 200, 0, new BigDecimal("0.00012000"));
        jdbc.update("INSERT INTO ai_usage_logs (model_name, prompt_tokens, cached_input_tokens, question_tokens, output_tokens, cost_usd) VALUES (?, ?, ?, ?, ?, ?)",
                "gemini-3.5-flash-lite", 2000, 500, 0, 300, new BigDecimal("0.00146500"));

        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        when(brandRepo.findAll()).thenReturn(List.of());
        AiCostLedgerService costLedger = new AiCostLedgerService(
                mock(AiUsageLogRepository.class), null, null,
                "gemini-decision-2", "gemini-3.5-flash-lite",
                new BigDecimal("0.10"), new BigDecimal("0.30"),
                new BigDecimal("0.03"), new BigDecimal("2.50"),
                new BigDecimal("85.00")
        );

        OpsAnalyticsService analytics = new OpsAnalyticsService(jdbc, brandRepo, costLedger, null, null);

        Map<String, Object> body = analytics.computeSummary();
        assertEquals(4L, body.get("totalNdrs"));
        assertEquals(2L, body.get("reached"));
        assertEquals(2L, body.get("contacted"));
        assertEquals(2L, body.get("rescuedCount"));
        assertEquals(1L, body.get("rtoCount"));
        assertEquals(1L, body.get("optOutCount"));
        assertEquals(180L, body.get("medianResolutionSeconds"));
        assertEquals(200.0, ((Number) body.get("averageResolutionSeconds")).doubleValue(), 1e-6);

        assertEquals(new BigDecimal("0.00158500"), body.get("totalAiCostUsd"));
        assertEquals(new BigDecimal("0.1347"), body.get("totalAiCostInr"));
        assertEquals(new BigDecimal("0.00079250"), body.get("costPerRescueUsd"));
        assertEquals(new BigDecimal("0.0674"), body.get("costPerRescueInr"));

        Map<String, Map<String, Object>> rtoByBrand = (Map<String, Map<String, Object>>) body.get("rtoByBrand");
        assertEquals(1L, rtoByBrand.get("Wakefit").get("rtoCount"));
        assertEquals(50.0, ((Number) rtoByBrand.get("Wakefit").get("rtoRatePercent")).doubleValue(), 1e-6);
        assertEquals(0L, rtoByBrand.get("boAt").get("rtoCount"));
        assertEquals(0.0, ((Number) rtoByBrand.get("boAt").get("rtoRatePercent")).doubleValue(), 1e-6);

        List<Map<String, Object>> brandPerf = (List<Map<String, Object>>) body.get("brandPerformance");
        Map<String, Object> dynamicBrand = brandPerf.stream()
                .filter(row -> "Custom Dynamic Brand".equals(row.get("brand")))
                .findFirst()
                .orElseThrow();
        assertEquals(1L, dynamicBrand.get("totalNdr"));
        assertEquals(0L, dynamicBrand.get("rescued"));
        assertEquals(0L, dynamicBrand.get("rtoConfirmed"));
        assertEquals(0, dynamicBrand.get("rescueRate"));

        Map<String, Map<String, Object>> byModel = (Map<String, Map<String, Object>>) body.get("byModel");
        Map<String, Object> decision = byModel.get("gemini-decision-2");
        assertEquals(1L, decision.get("calls"));
        assertEquals(1200L, decision.get("inputTokens"));
        assertEquals(new BigDecimal("0.00012000"), decision.get("costUsd"));
        assertEquals(new BigDecimal("0.0102"), decision.get("costInr"));

        Map<String, Object> gen = byModel.get("gemini-3.5-flash-lite");
        assertEquals(1L, gen.get("calls"));
        assertEquals(2000L, gen.get("inputTokens"));
        assertEquals(500L, gen.get("cachedTokens"));
        assertEquals(300L, gen.get("outputTokens"));
        assertEquals(new BigDecimal("0.00146500"), gen.get("costUsd"));
        assertEquals(new BigDecimal("0.1245"), gen.get("costInr"));

        Map<String, Long> byReason = (Map<String, Long>) body.get("byReason");
        assertEquals(1L, byReason.get("OTHERS_REASON"));
        assertEquals(2L, byReason.get("ADDRESS_ISSUE"));
        assertEquals(1L, byReason.get("COD_NOT_READY"));
        assertFalse(byReason.containsKey("CUSTOMER_UNAVAILABLE"));
    }

    @Test
    void onAnalyticsDirtyEvictsOnlySummaryCacheKey() {
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        OpsAnalyticsService analytics = new OpsAnalyticsService(
                mock(JdbcTemplate.class),
                mock(BrandConfigRepository.class),
                mock(AiCostLedgerService.class),
                redis,
                null
        );

        analytics.onAnalyticsDirty(new AnalyticsDirtyEvent(AnalyticsDirtyEvent.Reason.NDR_INGESTED));

        verify(redis).evictKey(OpsAnalyticsService.CACHE_KEY_SUMMARY);
    }
}
