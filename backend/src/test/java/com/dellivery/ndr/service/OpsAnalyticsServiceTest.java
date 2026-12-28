package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OpsAnalyticsServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void aggregatesAnalyticsKpisAndExactTokenCostMathByModelAndBrand() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        AppProperties props = new AppProperties();
        props.getPricing().setUsdToInr(new BigDecimal("85.00"));
        AiCostLedgerService costLedger = new AiCostLedgerService(props, aiUsageRepo);

        OpsAnalyticsService analytics = new OpsAnalyticsService(
                shipmentRepo, messageRepo, outcomeRepo, aiUsageRepo, brandRepo, costLedger
        );

        Shipment s1 = new Shipment();
        s1.setAwb("AWB-1");
        s1.setBrandCode("WAKEFIT");
        s1.setBrandName("Wakefit");
        s1.setReasonCode("CUSTOMER_UNAVAILABLE");
        s1.setPreferredLanguage("en");

        Shipment s2 = new Shipment();
        s2.setAwb("AWB-2");
        s2.setBrandCode("WAKEFIT");
        s2.setBrandName("Wakefit");
        s2.setReasonCode("ADDRESS_ISSUE");
        s2.setPreferredLanguage("hi");

        Shipment s3 = new Shipment();
        s3.setAwb("AWB-3");
        s3.setBrandCode("BOAT");
        s3.setBrandName("boAt");
        s3.setReasonCode("COD_NOT_READY");
        s3.setPreferredLanguage("ta");
        s3.setOptedOut(true);

        Shipment s4 = new Shipment();
        s4.setAwb("AWB-4");
        s4.setBrandCode("NEW_BRAND");
        s4.setBrandName("Custom Dynamic Brand");
        s4.setReasonCode("ADDRESS_ISSUE");
        s4.setPreferredLanguage("en");

        when(shipmentRepo.findAll()).thenReturn(List.of(s1, s2, s3, s4));

        Message m1 = new Message();
        m1.setAwb("AWB-1");
        m1.setDirection("OUTBOUND");
        Message m2 = new Message();
        m2.setAwb("AWB-2");
        m2.setDirection("OUTBOUND");
        Message m3 = new Message();
        m3.setAwb("AWB-2");
        m3.setDirection("INBOUND");
        when(messageRepo.findAll()).thenReturn(List.of(m1, m2, m3));

        RescueOutcome o1 = new RescueOutcome();
        o1.setAwb("AWB-1");
        o1.setBrandCode("WAKEFIT");
        o1.setOutcome("RESCUED_REATTEMPT");
        o1.setResolutionSeconds(120L);

        RescueOutcome o2 = new RescueOutcome();
        o2.setAwb("AWB-2");
        o2.setBrandCode("WAKEFIT");
        o2.setOutcome("RTO_CONFIRMED");
        o2.setResolutionSeconds(300L);

        RescueOutcome o3 = new RescueOutcome();
        o3.setAwb("AWB-3");
        o3.setBrandCode("BOAT");
        o3.setOutcome("RESCUED_PREPAID");
        o3.setResolutionSeconds(180L);

        when(outcomeRepo.findAll()).thenReturn(List.of(o1, o2, o3));

        AiUsageLog l1 = new AiUsageLog();
        l1.setModelName("gemini-decision-2");
        l1.setPromptTokens(1000);
        l1.setQuestionTokens(200);
        l1.setCachedInputTokens(0);
        l1.setOutputTokens(0);
        l1.setThoughtTokens(0);
        l1.setCostUsd(new BigDecimal("0.00012000"));

        AiUsageLog l2 = new AiUsageLog();
        l2.setModelName("gemini-3.5-flash-lite");
        l2.setPromptTokens(2000);
        l2.setCachedInputTokens(500);
        l2.setOutputTokens(300);
        l2.setThoughtTokens(100);
        l2.setCostUsd(new BigDecimal("0.00146500"));

        when(aiUsageRepo.findAll()).thenReturn(List.of(l1, l2));
        when(brandRepo.findAll()).thenReturn(List.of());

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
        assertEquals(100L, gen.get("thinkingTokens"));
        assertEquals(new BigDecimal("0.00146500"), gen.get("costUsd"));
        assertEquals(new BigDecimal("0.1245"), gen.get("costInr"));

        Map<String, Long> byReason = (Map<String, Long>) body.get("byReason");
        assertEquals(1L, byReason.get("OTHERS_REASON"));
        assertEquals(2L, byReason.get("ADDRESS_ISSUE"));
        assertEquals(1L, byReason.get("COD_NOT_READY"));
        assertFalse(byReason.containsKey("CUSTOMER_UNAVAILABLE"));
    }
}
