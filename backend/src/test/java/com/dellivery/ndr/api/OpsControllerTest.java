package com.dellivery.ndr.api;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.service.NdrIngestionService;
import com.dellivery.ndr.service.SlaReminderScheduler;
import com.dellivery.ndr.tms.TmsClient;
import com.dellivery.ndr.tms.TmsModels.SandboxNdrRequest;
import com.dellivery.ndr.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.tms.TmsModels.TmsWebhookRegisterRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpsControllerTest {

    @Test
    @SuppressWarnings("unchecked")
    void masksRawStreetAddressFromPendingActionPayloadInShipmentDetail() {
        AdminAuthService authService = mock(AdminAuthService.class);
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        AiCostLedgerService costLedger = mock(AiCostLedgerService.class);
        NdrIngestionService ingestionService = mock(NdrIngestionService.class);
        SlaReminderScheduler slaScheduler = mock(SlaReminderScheduler.class);
        TmsClient tmsClient = mock(TmsClient.class);
        PiiProtectionService pii = new PiiProtectionService();

        OpsController controller = new OpsController(
                authService, shipmentRepo, conversationRepo, messageRepo, eventRepo,
                outcomeRepo, aiUsageRepo, brandRepo, costLedger, ingestionService,
                slaScheduler, tmsClient, pii
        );

        when(authService.isValidToken("Bearer ok")).thenReturn(true);

        Shipment s = new Shipment();
        s.setId(1L);
        s.setAwb("AWB-PII-1");
        when(shipmentRepo.findByAwb("AWB-PII-1")).thenReturn(Optional.of(s));

        Conversation conv = new Conversation();
        conv.setId(10L);
        conv.setAwb("AWB-PII-1");
        conv.setStatus(ConversationStatus.WAITING_FOR_CONFIRMATION);
        conv.setPendingAction("ADDRESS_UPDATE");
        conv.setPendingActionPayload("{\"line1\":\"Flat 402 Sunshine Apartments\",\"landmark\":\"Near Metro\",\"city\":\"Bengaluru\",\"pincode\":\"560034\"}");
        when(conversationRepo.findByAwbOrderByCreatedAtDesc("AWB-PII-1")).thenReturn(List.of(conv));
        when(messageRepo.findByConversationIdOrderByCreatedAtAsc(10L)).thenReturn(List.of());
        when(eventRepo.findByAwbOrderByCreatedAtAsc("AWB-PII-1")).thenReturn(List.of());
        when(aiUsageRepo.findByAwbOrderByCreatedAtAsc("AWB-PII-1")).thenReturn(List.of());
        when(costLedger.toInr(BigDecimal.ZERO)).thenReturn(BigDecimal.ZERO);

        ResponseEntity<?> resp = controller.getShipmentDetail("Bearer ok", "AWB-PII-1");
        assertEquals(200, resp.getStatusCode().value());

        Map<String, Object> body = (Map<String, Object>) resp.getBody();
        Conversation returned = (Conversation) body.get("activeConversation");
        String payload = returned.getPendingActionPayload();

        assertFalse(payload.contains("Flat 402 Sunshine Apartments"), "Raw street address leaked: " + payload);
        assertFalse(payload.contains("Near Metro"), "Raw landmark leaked: " + payload);
        assertTrue(payload.contains("560034"), "Pincode should remain visible: " + payload);
        assertTrue(payload.contains("[REDACTED_ADDRESS]"), "Expected redaction marker: " + payload);
        // Original entity must stay unmutated for TMS execution on confirmation
        assertTrue(conv.getPendingActionPayload().contains("Flat 402 Sunshine Apartments"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aggregatesAnalyticsKpisAndExactTokenCostMathByModelAndBrand() {
        AdminAuthService authService = mock(AdminAuthService.class);
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        AppProperties props = new AppProperties();
        props.getPricing().setUsdToInr(new BigDecimal("85.00"));
        AiCostLedgerService costLedger = new AiCostLedgerService(props, aiUsageRepo);
        NdrIngestionService ingestionService = mock(NdrIngestionService.class);
        SlaReminderScheduler slaScheduler = mock(SlaReminderScheduler.class);
        TmsClient tmsClient = mock(TmsClient.class);
        PiiProtectionService pii = new PiiProtectionService();

        OpsController controller = new OpsController(
                authService, shipmentRepo, conversationRepo, messageRepo, eventRepo,
                outcomeRepo, aiUsageRepo, brandRepo, costLedger, ingestionService,
                slaScheduler, tmsClient, pii
        );
        when(authService.isValidToken("Bearer ok")).thenReturn(true);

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

        ResponseEntity<?> resp = controller.getAnalytics("Bearer ok");
        assertEquals(200, resp.getStatusCode().value());

        Map<String, Object> body = (Map<String, Object>) resp.getBody();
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
        assertEquals(0L, decision.get("cachedTokens"));
        assertEquals(0L, decision.get("outputTokens"));
        assertEquals(0L, decision.get("thinkingTokens"));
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

    @Test
    void triggerDemoSandboxNdrSendsCanonicalReasonToTmsAndPreservesRawReasonForIngestionAudit() {
        AdminAuthService authService = mock(AdminAuthService.class);
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        AiCostLedgerService costLedger = mock(AiCostLedgerService.class);
        NdrIngestionService ingestionService = mock(NdrIngestionService.class);
        SlaReminderScheduler slaScheduler = mock(SlaReminderScheduler.class);
        TmsClient tmsClient = mock(TmsClient.class);
        PiiProtectionService pii = new PiiProtectionService();

        OpsController controller = new OpsController(
                authService, shipmentRepo, conversationRepo, messageRepo, eventRepo,
                outcomeRepo, aiUsageRepo, brandRepo, costLedger, ingestionService,
                slaScheduler, tmsClient, pii
        );
        when(authService.isValidToken("Bearer ok")).thenReturn(true);
        when(ingestionService.ingestNdrCreated(any()))
                .thenReturn(new NdrIngestionService.IngestionResult(false, "AWB-DEMO-1", 1L, "WAITING_FOR_CUSTOMER", "ok"));

        controller.triggerDemoSandboxNdr("Bearer ok", new OpsController.DemoNdrRequest(
                "AWB-DEMO-1", "WAKEFIT", "Wakefit", "Dev", "9876543210", "en",
                new BigDecimal("999.00"), 1, "DOOR_LOCKED", "Door locked", "560034", "Bengaluru", "Karnataka"
        ));

        ArgumentCaptor<SandboxNdrRequest> tmsCaptor = ArgumentCaptor.forClass(SandboxNdrRequest.class);
        verify(tmsClient).triggerSandboxNdr(tmsCaptor.capture(), eq("SANDBOX-AWB-DEMO-1-A1"));
        assertEquals("OTHERS_REASON", tmsCaptor.getValue().reasonCode());

        ArgumentCaptor<NdrIngestionService.NdrWebhookPayload> captor =
                ArgumentCaptor.forClass(NdrIngestionService.NdrWebhookPayload.class);
        verify(ingestionService).ingestNdrCreated(captor.capture());
        assertEquals("DOOR_LOCKED", captor.getValue().reasonCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void registerWebhookNormalizesBareHostAndFullUrlAndUsesDeterministicIdempotencyKey() {
        AdminAuthService authService = mock(AdminAuthService.class);
        TmsClient tmsClient = mock(TmsClient.class);
        AppProperties props = new AppProperties();
        props.getTms().setWebhookPublicUrl("https://my-app.onrender.com/");
        Environment env = mock(Environment.class);
        when(env.getActiveProfiles()).thenReturn(new String[]{"prod"});
        when(authService.isValidToken("Bearer ok")).thenReturn(true);
        when(tmsClient.registerWebhook(any(), any()))
                .thenReturn(new TmsActionResult(true, 200, "WEBHOOK-REGISTER-test", "{\"ok\":true}", false, null));

        OpsController controller = new OpsController(
                authService, mock(ShipmentRepository.class), mock(ConversationRepository.class),
                mock(MessageRepository.class), mock(ShipmentEventRepository.class),
                mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class),
                mock(BrandConfigRepository.class), mock(AiCostLedgerService.class),
                mock(NdrIngestionService.class), mock(SlaReminderScheduler.class),
                tmsClient, new PiiProtectionService(), props, env
        );

        // Bare host from env fallback appends /v1/webhooks/ndr
        ResponseEntity<?> r1 = controller.registerWebhook("Bearer ok", null);
        assertEquals(200, r1.getStatusCode().value());
        Map<String, Object> body1 = (Map<String, Object>) r1.getBody();
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", body1.get("callbackUrl"));
        assertEquals(true, body1.get("success"));

        // Full callback URL is NOT double-appended and produces identical idempotency key
        ResponseEntity<?> r2 = controller.registerWebhook("Bearer ok",
                new OpsController.WebhookRegisterRequest("https://my-app.onrender.com/v1/webhooks/ndr/", null, null));
        assertEquals(200, r2.getStatusCode().value());
        Map<String, Object> body2 = (Map<String, Object>) r2.getBody();
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", body2.get("callbackUrl"));

        ArgumentCaptor<TmsWebhookRegisterRequest> reqCaptor = ArgumentCaptor.forClass(TmsWebhookRegisterRequest.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(tmsClient, org.mockito.Mockito.times(2)).registerWebhook(reqCaptor.capture(), keyCaptor.capture());
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", reqCaptor.getAllValues().get(0).url());
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", reqCaptor.getAllValues().get(1).url());
        assertEquals(keyCaptor.getAllValues().get(0), keyCaptor.getAllValues().get(1));
    }

    @Test
    void registerWebhookRejectsUnauthenticatedAndNonHttpsInProd() {
        AdminAuthService authService = mock(AdminAuthService.class);
        TmsClient tmsClient = mock(TmsClient.class);
        AppProperties props = new AppProperties();
        Environment env = mock(Environment.class);
        when(env.getActiveProfiles()).thenReturn(new String[]{"prod"});
        when(authService.isValidToken("Bearer bad")).thenReturn(false);
        when(authService.isValidToken("Bearer ok")).thenReturn(true);

        OpsController controller = new OpsController(
                authService, mock(ShipmentRepository.class), mock(ConversationRepository.class),
                mock(MessageRepository.class), mock(ShipmentEventRepository.class),
                mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class),
                mock(BrandConfigRepository.class), mock(AiCostLedgerService.class),
                mock(NdrIngestionService.class), mock(SlaReminderScheduler.class),
                tmsClient, new PiiProtectionService(), props, env
        );

        ResponseEntity<?> unauth = controller.registerWebhook("Bearer bad",
                new OpsController.WebhookRegisterRequest("https://my-app.onrender.com", null, null));
        assertEquals(401, unauth.getStatusCode().value());

        ResponseEntity<?> httpInProd = controller.registerWebhook("Bearer ok",
                new OpsController.WebhookRegisterRequest("http://localhost:8080", null, null));
        assertEquals(400, httpInProd.getStatusCode().value());
    }
}
