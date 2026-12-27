package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.DecisionModels.DecisionResult;
import com.dellivery.ndr.ai.DecisionModels.Intent;
import com.dellivery.ndr.ai.GeminiConversationService;
import com.dellivery.ndr.ai.GeminiDecisionService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.DeliveryPolicyValidator;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.safety.StopDetectionService;
import com.dellivery.ndr.safety.TemplateCatalogService;
import com.dellivery.ndr.service.InboundTurnOrchestrator.AddressForm;
import com.dellivery.ndr.service.InboundTurnOrchestrator.TurnRequest;
import com.dellivery.ndr.service.InboundTurnOrchestrator.TurnResponse;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.tms.TmsClient;
import com.dellivery.ndr.tms.TmsModels.PincodeServiceability;
import com.dellivery.ndr.tms.TmsModels.TmsActionResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class InboundTurnOrchestratorTest {

    @Autowired private NdrIngestionService ingestionService;
    @Autowired private InboundTurnOrchestrator orchestrator;
    @Autowired private SlaReminderScheduler slaScheduler;
    @Autowired private ShipmentRepository shipmentRepo;
    @Autowired private ConversationRepository conversationRepo;
    @Autowired private MessageRepository messageRepo;
    @Autowired private ShipmentEventRepository eventRepo;
    @Autowired private RescueOutcomeRepository outcomeRepo;
    @Autowired private AiUsageLogRepository aiUsageRepo;
    @Autowired private DeliveryPolicyValidator policyValidator;
    @Autowired private StopDetectionService stopDetector;
    @Autowired private PiiProtectionService pii;
    @Autowired private TemplateCatalogService templates;
    @Autowired private GeminiConversationService conversationService;
    @Autowired private RedisScratchpadService redis;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppProperties props;

    @MockitoBean private TmsClient tmsClient;

    @BeforeEach
    void resetMocks() {
        reset(tmsClient);
        when(tmsClient.optOut(any(), any(), any()))
                .thenAnswer(inv -> new TmsActionResult(true, 200, inv.getArgument(2), "{}", false, null));
        when(tmsClient.triggerRto(any(), any(), any()))
                .thenAnswer(inv -> new TmsActionResult(true, 200, inv.getArgument(2), "{}", false, null));
        when(tmsClient.reattempt(any(), any(), any()))
                .thenAnswer(inv -> new TmsActionResult(true, 200, inv.getArgument(2), "{}", false, null));
        when(tmsClient.updateAddress(any(), any(), any()))
                .thenAnswer(inv -> new TmsActionResult(true, 200, inv.getArgument(2), "{}", false, null));
        when(tmsClient.changePaymentMode(any(), any(), any()))
                .thenAnswer(inv -> new TmsActionResult(true, 200, inv.getArgument(2), "{}", false, null));
    }

    private String uniqueAwb() {
        return "AWB-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String ingest(String awb, String lang, int attemptNo, String reason) {
        var res = ingestionService.ingestNdrCreated(new NdrWebhookPayload(
                "evt-" + awb + "-" + attemptNo, awb, "WAKEFIT", "Wakefit",
                "Test User", "9876543210", lang, "COD", new BigDecimal("1299.00"),
                attemptNo, reason, "Customer unavailable", "560034", "Bengaluru", "Karnataka"
        ));
        return res.status();
    }

    @Test
    void deduplicatesDuplicateNdrWebhookForSameAwbAndEvent() {
        String awb = uniqueAwb();
        var payload = new NdrWebhookPayload("evt-dup-1", awb, "BOAT", "boAt",
                "User", "9876543210", "en", "COD", BigDecimal.TEN, 1,
                "CUSTOMER_UNAVAILABLE", "Door locked", "560034", "Bengaluru", "KA");
        assertFalse(ingestionService.ingestNdrCreated(payload).deduplicated());
        assertTrue(ingestionService.ingestNdrCreated(payload).deduplicated());
    }

    @Test
    void nonTextMessageReturnsPleaseReplyInTextWithZeroAiCalls() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "ADDRESS_ISSUE");

        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(awb, "IMAGE", "photo.jpg", null));
        assertEquals("Please reply in text", resp.reply());
        assertEquals(0, resp.aiCalls());
        assertEquals("NON_TEXT_GATE", resp.route());
    }

    @Test
    void explicitStopBeatsHumanTakeoverWithZeroAiCalls() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");
        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow();
        conv.setHumanTakeover(true);
        conversationRepo.save(conv);

        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "STOP", null));
        assertEquals("OPTED_OUT", resp.status());
        assertEquals(0, resp.aiCalls());
        verify(tmsClient).optOut(eq(awb), any(), eq("OPT-OUT-" + awb));

        // Subsequent message must be permanently blocked with zero outbound reply
        TurnResponse after = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "Hello?", null));
        assertEquals("OPTED_OUT_BLOCKED", after.route());
        assertNull(after.reply());
    }

    @Test
    void combinedRefusalAndStopEnforcesOptOutFirstAndLogsRefusalIntent() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        TurnResponse resp = orchestrator.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "cancel my order and stop messaging me", null));
        assertEquals("OPTED_OUT", resp.status());
        assertEquals(0, resp.aiCalls());
        verify(tmsClient).optOut(eq(awb), any(), eq("OPT-OUT-" + awb));
        verify(tmsClient, never()).triggerRto(any(), any(), any());

        List<ShipmentEvent> events = eventRepo.findByAwbOrderByCreatedAtAsc(awb);
        assertTrue(events.stream().anyMatch(e -> "REFUSAL_INTENT_LOGGED".equals(e.getEventType())));
    }

    @Test
    void naturalLanguageRefusalRequiresConfirmationBeforeRto() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        TurnResponse first = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "please cancel my order", null));
        assertEquals("WAITING_FOR_CONFIRMATION", first.status());
        assertTrue(first.awaitingConfirmation());
        verify(tmsClient, never()).triggerRto(any(), any(), any());

        TurnResponse confirm = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "YES", null));
        assertEquals("RESOLVED", confirm.status());
        assertEquals("RTO_CONFIRMED", confirm.route());
        verify(tmsClient).triggerRto(eq(awb), any(), any());
    }

    @Test
    void naturalLanguageStopRequestTriggersOptOut() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "can you please stop it", null));
        assertEquals("OPTED_OUT", resp.status());
        verify(tmsClient).optOut(eq(awb), any(), any());
    }

    @Test
    void abusiveMessageEscalatesCalmlyWithoutWritingToTms() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "you guys are scam fraud idiots", null));
        assertEquals("ESCALATED", resp.status());
        verify(tmsClient, never()).triggerRto(any(), any(), any());
    }

    @Test
    void escalatingOneShipmentDoesNotEscalateOtherActiveShipments() {
        String escalatedAwb = uniqueAwb();
        String untouchedAwb = uniqueAwb();
        ingest(escalatedAwb, "en", 1, "CUSTOMER_UNAVAILABLE");
        ingest(untouchedAwb, "en", 1, "ADDRESS_ISSUE");

        TurnResponse resp = orchestrator.handleCustomerTurn(
                new TurnRequest(escalatedAwb, "TEXT", "you guys are scam fraud idiots", null));
        assertEquals("ESCALATED", resp.status());

        Shipment escalatedShipment = shipmentRepo.findByAwb(escalatedAwb).orElseThrow();
        Conversation escalatedConv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(escalatedAwb).orElseThrow();
        Shipment untouchedShipment = shipmentRepo.findByAwb(untouchedAwb).orElseThrow();
        Conversation untouchedConv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(untouchedAwb).orElseThrow();

        assertEquals("ESCALATED", escalatedShipment.getStatus());
        assertEquals(ConversationStatus.ESCALATED, escalatedConv.getStatus());
        assertEquals("NDR_OPEN", untouchedShipment.getStatus());
        assertEquals(ConversationStatus.WAITING_FOR_CUSTOMER, untouchedConv.getStatus());
    }

    @Test
    void attemptGreaterThan5AutoRtosWithZeroAiAndSilentWhenOptedOut() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");
        // First opt out
        orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "STOP", null));
        reset(tmsClient);
        when(tmsClient.triggerRto(any(), any(), any()))
                .thenAnswer(inv -> new TmsActionResult(true, 200, inv.getArgument(2), "{}", false, null));

        // Now ingest attempt 6 for same AWB
        String status = ingest(awb, "en", 6, "CUSTOMER_UNAVAILABLE");
        assertEquals("RTO_AUTO_MAX_ATTEMPTS", status);
        verify(tmsClient).triggerRto(eq(awb), any(), eq("AUTO-RTO-MAX-ATTEMPTS-" + awb));

        // Zero outbound messages on the new attempt-6 conversation because shipment is opted out
        Conversation latest = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow();
        List<Message> msgs = messageRepo.findByConversationIdOrderByCreatedAtAsc(latest.getId());
        assertTrue(msgs.isEmpty());
    }

    @Test
    void unserviceablePincodeBlocksAddressWrite() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "ADDRESS_ISSUE");
        when(tmsClient.checkPincode("999999"))
                .thenReturn(new PincodeServiceability("999999", false, null, null, false, "Not serviceable"));

        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(
                awb, "ADDRESS_FORM", "", new AddressForm("Flat 12 MG Road", "Near Mall", "TestCity", "999999")));
        assertEquals("PINCODE_UNSERVICEABLE", resp.route());
        verify(tmsClient, never()).updateAddress(any(), any(), any());
    }

    @Test
    void validatesIstDateAndRejectsSundays() {
        LocalDate sunday = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        while (sunday.getDayOfWeek() != DayOfWeek.SUNDAY) {
            sunday = sunday.plusDays(1);
        }
        assertFalse(policyValidator.validateReattemptDateAndSlot(sunday.toString(), "morning").valid());
        assertTrue(policyValidator.validateReattemptDateAndSlot(policyValidator.nextValidIstDate().toString(), "evening").valid());
    }

    @Test
    void redactsPhoneAndAddressFromPersistedMessages() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "ADDRESS_ISSUE");
        orchestrator.handleCustomerTurn(new TurnRequest(
                awb, "TEXT", "Call me on 9876543210 at Flat 402 Sunshine Apartments Bengaluru 560034", null));

        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow();
        List<Message> msgs = messageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        boolean containsRawPhone = msgs.stream().anyMatch(m -> m.getBodyMasked().contains("9876543210"));
        assertFalse(containsRawPhone);
        assertTrue(msgs.stream().anyMatch(m -> m.getBodyMasked().contains("[REDACTED_PHONE]")));
    }

    @Test
    void slaReminderThenEscalatesWithZeroAiCalls() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");
        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow();
        assertEquals(ConversationStatus.WAITING_FOR_CUSTOMER, conv.getStatus());

        slaScheduler.stepConversationSlaForDemo(conv.getId());
        conv = conversationRepo.findById(conv.getId()).orElseThrow();
        assertTrue(conv.isSlaReminderSent());
        assertEquals(ConversationStatus.WAITING_FOR_CUSTOMER, conv.getStatus());

        slaScheduler.stepConversationSlaForDemo(conv.getId());
        conv = conversationRepo.findById(conv.getId()).orElseThrow();
        assertEquals(ConversationStatus.ESCALATED, conv.getStatus());
        assertEquals("SLA_NO_RESPONSE_TIMEOUT", conv.getEscalationReason());
    }

    @Test
    void doesNotSendConfirmedReplyWhenTmsWriteFails() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        TurnResponse first = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "please cancel my order", null));
        assertEquals("WAITING_FOR_CONFIRMATION", first.status());

        when(tmsClient.triggerRto(eq(awb), any(), any()))
                .thenReturn(new TmsActionResult(false, 503, "KEY-FAIL", null, false, "TMS unavailable"));

        TurnResponse confirm = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "YES", null));
        assertEquals("ESCALATED", confirm.status());
        assertEquals("ACTION_FAILED", confirm.route());
        assertFalse(confirm.reply().toLowerCase().contains("confirmed"),
                "Must not claim action is confirmed when TMS write fails: " + confirm.reply());
    }

    @Test
    void parsesNaturalLanguageTomorrowAndKalForReattempt() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(1);
        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "deliver kal morning", null));

        if (tomorrow.getDayOfWeek() == DayOfWeek.SUNDAY) {
            assertEquals("INVALID_DATE_OR_SLOT", resp.route());
            assertTrue(resp.reply().toLowerCase().contains("sunday"), resp.reply());
        } else {
            assertEquals("CONFIRM_REATTEMPT", resp.route());
            assertTrue(resp.awaitingConfirmation());
            assertTrue(resp.reply().contains(tomorrow.toString()),
                    "Expected reply to contain resolved date " + tomorrow + " but got: " + resp.reply());
        }
    }

    @Test
    void optOutConfidence080DisambiguatesAnd085OptsOutImmediately() {
        AppProperties defaultProps = new AppProperties();
        assertEquals(0.85, defaultProps.getAi().getDecisionConfidenceThreshold(), 1e-6);

        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        InboundTurnOrchestrator customOrchestrator = new InboundTurnOrchestrator(
                shipmentRepo, conversationRepo, messageRepo, eventRepo, outcomeRepo, aiUsageRepo,
                stopDetector, pii, policyValidator, templates,
                mockedDecision, conversationService, tmsClient, redis, objectMapper, defaultProps
        );

        String awb80 = uniqueAwb();
        ingest(awb80, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awb80), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.OPT_OUT_REQUEST, 0.80, 0.80, 0.0, 0.0, false, 100, 20));

        TurnResponse disambig = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb80, "TEXT", "maybe stop bothering me", null));
        assertEquals("WAITING_FOR_CONFIRMATION", disambig.status());
        assertEquals("OPT_OUT_DISAMBIGUATION", disambig.route());
        verify(tmsClient, never()).optOut(eq(awb80), any(), any());

        String awb85 = uniqueAwb();
        ingest(awb85, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awb85), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.OPT_OUT_REQUEST, 0.85, 0.85, 0.0, 0.0, false, 100, 20));

        TurnResponse optedOut = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb85, "TEXT", "please stop contacting me forever", null));
        assertEquals("OPTED_OUT", optedOut.status());
        verify(tmsClient).optOut(eq(awb85), any(), eq("OPT-OUT-" + awb85));
    }

    @Test
    void passesIdenticalRedactedHistoryToDecisionAndGenerativeModelsAndGatesSystemTwo() {
        AppProperties customProps = new AppProperties();
        customProps.getAi().setGenerativeReplyThreshold(0.50);

        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator customOrchestrator = new InboundTurnOrchestrator(
                shipmentRepo, conversationRepo, messageRepo, eventRepo, outcomeRepo, aiUsageRepo,
                stopDetector, pii, policyValidator, templates,
                mockedDecision, mockedGen, tmsClient, redis, objectMapper, customProps
        );

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        // Below threshold -> System Two skipped (1 AI call total)
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.UNKNOWN, 0.55, 0.0, 0.0, 0.0, 0.25, false, 100, 20));
        TurnResponse skipped = customOrchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "not sure", null));
        assertEquals(1, skipped.aiCalls());
        verify(mockedGen, never()).generateReply(any(), eq(awb), any(), any(), any(), any());

        // At/above threshold -> System Two called with EXACT SAME redacted history window (2 AI calls total)
        org.mockito.ArgumentCaptor<String> decisionHist = org.mockito.ArgumentCaptor.forClass(String.class);
        org.mockito.ArgumentCaptor<String> genHist = org.mockito.ArgumentCaptor.forClass(String.class);
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), decisionHist.capture()))
                .thenReturn(new DecisionResult(Intent.UNKNOWN, 0.55, 0.0, 0.0, 0.0, 0.80, false, 120, 25));
        when(mockedGen.generateReply(any(), eq(awb), any(), any(), any(), genHist.capture()))
                .thenReturn("Could you share a date and slot?");

        TurnResponse invoked = customOrchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "tomorrow maybe", null));
        assertEquals(2, invoked.aiCalls());
        assertEquals("Could you share a date and slot?", invoked.reply());
        assertEquals(decisionHist.getValue(), genHist.getValue());
        assertTrue(decisionHist.getValue().contains("not sure"));
    }

    @Test
    void hardSafetyGateNeverCallsGenerativeModelEvenWhenProbabilityIsHigh() {
        AppProperties customProps = new AppProperties();
        customProps.getAi().setGenerativeReplyThreshold(0.50);

        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator customOrchestrator = new InboundTurnOrchestrator(
                shipmentRepo, conversationRepo, messageRepo, eventRepo, outcomeRepo, aiUsageRepo,
                stopDetector, pii, policyValidator, templates,
                mockedDecision, mockedGen, tmsClient, redis, objectMapper, customProps
        );

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REFUSE_DELIVERY, 0.92, 0.0, 0.95, 0.0, 1.0, false, 100, 20));
        TurnResponse resp = customOrchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "cancel it", null));
        assertEquals("WAITING_FOR_CONFIRMATION", resp.status());
        assertEquals(1, resp.aiCalls());
        verify(mockedGen, never()).generateReply(any(), eq(awb), any(), any(), any(), any());
    }

    @Test
    void confirmedPrepaidSwitchIncludesImmediateOrPolledPaymentUrlAndHandlesTimeout() {
        AppProperties customProps = new AppProperties();
        customProps.getTms().setPaymentUrlWaitTimeoutMs(120);
        customProps.getTms().setPaymentUrlPollIntervalMs(25);

        GeminiDecisionService realDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        InboundTurnOrchestrator customOrchestrator = new InboundTurnOrchestrator(
                shipmentRepo, conversationRepo, messageRepo, eventRepo, outcomeRepo, aiUsageRepo,
                stopDetector, pii, policyValidator, templates,
                realDecision, conversationService, tmsClient, redis, objectMapper, customProps
        );

        // Case 1: Immediate payment URL returned in POST response
        String awbImmediate = uniqueAwb();
        ingest(awbImmediate, "en", 1, "COD_NOT_READY");
        when(realDecision.classify(any(), eq(awbImmediate), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.PREPAID_SWITCH, 0.90, 0.0, 0.0, 0.0, 0.0, true, 0, 0))
                .thenReturn(new DecisionResult(Intent.CONFIRM_YES, 0.95, 0.0, 0.0, 0.0, 0.0, true, 0, 0));
        when(tmsClient.changePaymentMode(eq(awbImmediate), any(), any()))
                .thenReturn(new TmsActionResult(true, 200, "K1", "{\"payment_url\":\"https://pay.test/immediate\"}", false, null));

        customOrchestrator.handleCustomerTurn(new TurnRequest(awbImmediate, "TEXT", "pay online", null));
        TurnResponse resp1 = customOrchestrator.handleCustomerTurn(new TurnRequest(awbImmediate, "TEXT", "YES", null));
        assertEquals("RESCUED_PREPAID_SWITCH", resp1.route());
        assertTrue(resp1.reply().contains("https://pay.test/immediate"), resp1.reply());

        // Case 2: URL absent initially, appears after polling GET /v1/shipments/{awb}
        String awbPolled = uniqueAwb();
        ingest(awbPolled, "en", 1, "COD_NOT_READY");
        when(realDecision.classify(any(), eq(awbPolled), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.PREPAID_SWITCH, 0.90, 0.0, 0.0, 0.0, 0.0, true, 0, 0))
                .thenReturn(new DecisionResult(Intent.CONFIRM_YES, 0.95, 0.0, 0.0, 0.0, 0.0, true, 0, 0));
        when(tmsClient.changePaymentMode(eq(awbPolled), any(), any()))
                .thenReturn(new TmsActionResult(true, 200, "K2", "{\"status\":\"pending\"}", false, null));
        com.dellivery.ndr.tms.TmsModels.TmsShipment readyShip = new com.dellivery.ndr.tms.TmsModels.TmsShipment(
                awbPolled, "WAKEFIT", "Wakefit", "User", "999", "en", "PREPAID",
                BigDecimal.TEN, 1, "COD_NOT_READY", "", "560034", "Bengaluru", "KA", "PREPAID", "https://pay.test/polled");
        when(tmsClient.getShipment(awbPolled))
                .thenReturn(java.util.Optional.empty())
                .thenReturn(java.util.Optional.of(readyShip));

        customOrchestrator.handleCustomerTurn(new TurnRequest(awbPolled, "TEXT", "upi please", null));
        TurnResponse resp2 = customOrchestrator.handleCustomerTurn(new TurnRequest(awbPolled, "TEXT", "YES", null));
        assertTrue(resp2.reply().contains("https://pay.test/polled"), resp2.reply());

        // Case 3: URL still unavailable after wait budget -> graceful confirmation + audit log
        String awbTimeout = uniqueAwb();
        ingest(awbTimeout, "en", 1, "COD_NOT_READY");
        when(realDecision.classify(any(), eq(awbTimeout), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.PREPAID_SWITCH, 0.90, 0.0, 0.0, 0.0, 0.0, true, 0, 0))
                .thenReturn(new DecisionResult(Intent.CONFIRM_YES, 0.95, 0.0, 0.0, 0.0, 0.0, true, 0, 0));
        when(tmsClient.changePaymentMode(eq(awbTimeout), any(), any()))
                .thenReturn(new TmsActionResult(true, 200, "K3", "{}", false, null));
        when(tmsClient.getShipment(awbTimeout)).thenReturn(java.util.Optional.empty());

        customOrchestrator.handleCustomerTurn(new TurnRequest(awbTimeout, "TEXT", "prepaid", null));
        TurnResponse resp3 = customOrchestrator.handleCustomerTurn(new TurnRequest(awbTimeout, "TEXT", "YES", null));
        assertEquals("RESCUED_PREPAID_SWITCH", resp3.route());
        assertTrue(resp3.reply().toLowerCase().contains("confirmed"));
        List<ShipmentEvent> events = eventRepo.findByAwbOrderByCreatedAtAsc(awbTimeout);
        assertTrue(events.stream().anyMatch(e -> e.getSummary().contains("paymentUrlTimedOut=true")));
    }

    @Test
    void staysLockedToPreferredLanguageWithoutRegexDetectionAndSwitchesOnlyWhenModelRequests() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        InboundTurnOrchestrator customOrchestrator = new InboundTurnOrchestrator(
                shipmentRepo, conversationRepo, messageRepo, eventRepo, outcomeRepo, aiUsageRepo,
                stopDetector, pii, policyValidator, templates,
                mockedDecision, conversationService, tmsClient, redis, objectMapper, props
        );

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        // Hinglish marker words in inbound text must NOT switch language when model keeps current language
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.UNKNOWN, 0.50, 0.0, 0.0, 0.0, 0.0, false, 80, 15, null));
        TurnResponse stayed = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "kal subah bhej do haan ji", null));
        assertEquals("en", stayed.language());
        assertEquals("en", conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow().getLanguage());

        // When model returns a switched language (e.g. hi), conversation updates and persists it
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.ADDRESS_UPDATE, 0.90, 0.0, 0.0, 0.0, 0.0, false, 90, 18, "hi"));
        TurnResponse switched = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "please reply in hindi, I need to change address", null));
        assertEquals("hi", switched.language());
        assertTrue(switched.reply().contains("धन्यवाद!"), switched.reply());
        assertEquals("hi", conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow().getLanguage());

        // Subsequent turn with no switch stays in hi
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.UNKNOWN, 0.50, 0.0, 0.0, 0.0, 0.0, false, 90, 18, null));
        TurnResponse persisted = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "ok got it", null));
        assertEquals("hi", persisted.language());
    }

    @Test
    void ingestionDefaultsNullPreferredLanguageToEnglishAndKeepsHiTaEnDirectly() {
        for (String lang : List.of("en", "hi", "ta")) {
            String awb = uniqueAwb();
            ingest(awb, lang, 1, "CUSTOMER_UNAVAILABLE");
            assertEquals(lang, shipmentRepo.findByAwb(awb).orElseThrow().getPreferredLanguage());
            assertEquals(lang, conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow().getLanguage());
        }

        String awbNull = uniqueAwb();
        ingest(awbNull, null, 1, "CUSTOMER_UNAVAILABLE");
        assertEquals("en", shipmentRepo.findByAwb(awbNull).orElseThrow().getPreferredLanguage());
        assertEquals("en", conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awbNull).orElseThrow().getLanguage());
    }

    private InboundTurnOrchestrator customOrchestrator(
            GeminiDecisionService mockedDecision,
            GeminiConversationService mockedGen,
            AppProperties customProps
    ) {
        return customOrchestrator(mockedDecision, mockedGen, customProps, policyValidator);
    }

    private InboundTurnOrchestrator customOrchestrator(
            GeminiDecisionService mockedDecision,
            GeminiConversationService mockedGen,
            AppProperties customProps,
            DeliveryPolicyValidator validator
    ) {
        return new InboundTurnOrchestrator(
                shipmentRepo, conversationRepo, messageRepo, eventRepo, outcomeRepo, aiUsageRepo,
                stopDetector, pii, validator, templates,
                mockedDecision, mockedGen, tmsClient, redis, objectMapper, customProps
        );
    }

    private DeliveryPolicyValidator fixedSaturdayValidator() {
        // 2026-12-26T06:00:00Z = Saturday 2026-12-26 11:30 IST (window: 2026-12-26 .. 2026-12-29)
        return new DeliveryPolicyValidator(java.time.Clock.fixed(
                Instant.parse("2026-12-26T06:00:00Z"),
                DeliveryPolicyValidator.IST
        ));
    }

    @Test
    void suppressesClosingAcknowledgmentOnResolvedConversationWithNoReplyTurn() {
        AppProperties customProps = new AppProperties();
        assertEquals(0.50, customProps.getAi().getReplyRequiredThreshold(), 1e-6);

        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(mockedDecision, mockedGen, customProps);

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");
        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow();
        conv.setStatus(ConversationStatus.RESOLVED);
        conversationRepo.save(conv);
        int messagesBefore = messageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId()).size();

        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.UNKNOWN, 0.90, 0.01, 0.01, 0.01, 0.80, 0.12, false, 100, 25, null));

        TurnResponse resp = orchestratorUnderTest.handleCustomerTurn(new TurnRequest(awb, "TEXT", "thanks!", null));

        assertEquals("NO_REPLY_TURN", resp.route());
        assertNull(resp.reply());
        assertEquals("RESOLVED", resp.status());
        assertEquals(1, resp.aiCalls());
        verify(mockedGen, never()).generateReply(any(), eq(awb), any(), any(), any(), any());

        // Only the customer's inbound message is saved; zero outbound bot messages
        List<Message> afterMsgs = messageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        assertEquals(messagesBefore + 1, afterMsgs.size());
        assertEquals("INBOUND", afterMsgs.get(afterMsgs.size() - 1).getDirection());

        // Conversation remains RESOLVED in persistence and NO_REPLY_TURN audit event is logged
        assertEquals(ConversationStatus.RESOLVED, conversationRepo.findById(conv.getId()).orElseThrow().getStatus());
        List<ShipmentEvent> events = eventRepo.findByAwbOrderByCreatedAtAsc(awb);
        assertTrue(events.stream().anyMatch(e -> "NO_REPLY_TURN".equals(e.getEventType())));
    }

    @Test
    void hardSafetyGateOverridesLowReplyRequiredProbability() {
        AppProperties customProps = new AppProperties();
        customProps.getAi().setReplyRequiredThreshold(0.50);

        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(mockedDecision, mockedGen, customProps);

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REFUSE_DELIVERY, 0.92, 0.0, 0.95, 0.0, 0.0, 0.05, false, 100, 20, null));

        TurnResponse resp = orchestratorUnderTest.handleCustomerTurn(new TurnRequest(awb, "TEXT", "cancel my order", null));
        assertEquals("WAITING_FOR_CONFIRMATION", resp.status());
        assertEquals("CONFIRM_RTO", resp.route());
    }

    @Test
    void incompleteReattemptIsNotSuppressedByLowReplyRequiredProbability() {
        AppProperties customProps = new AppProperties();
        customProps.getAi().setReplyRequiredThreshold(0.50);
        customProps.getAi().setGenerativeReplyThreshold(0.50);

        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(mockedDecision, mockedGen, customProps);

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");

        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.85, 0.0, 0.0, 0.0, 0.80, 0.10, false, 100, 20, null));
        when(mockedGen.generateReply(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn("Which slot works tomorrow?");

        TurnResponse resp = orchestratorUnderTest.handleCustomerTurn(new TurnRequest(awb, "TEXT", "tomorrow", null));
        assertEquals("REATTEMPT", resp.route());
        assertEquals("Which slot works tomorrow?", resp.reply());
        assertEquals(2, resp.aiCalls());
    }

    @Test
    void parsesValidWeekdayAndSlotIntoWaitingForConfirmationWithoutSystemTwo() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(
                mockedDecision, mockedGen, props, fixedSaturdayValidator());

        // +2 days: Monday 2026-12-28
        String awbMon = uniqueAwb();
        ingest(awbMon, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbMon), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        TurnResponse monResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbMon, "TEXT", "Monday afternoon is good or what?", null));
        assertEquals("WAITING_FOR_CONFIRMATION", monResp.status());
        assertEquals("CONFIRM_REATTEMPT", monResp.route());
        assertTrue(monResp.awaitingConfirmation());
        assertEquals("REATTEMPT", monResp.pendingAction());
        assertTrue(monResp.reply().contains("2026-12-28"), "Expected Monday 2026-12-28 in reply: " + monResp.reply());
        assertEquals(1, monResp.aiCalls());
        verify(mockedGen, never()).generateReply(any(), eq(awbMon), any(), any(), any(), any());

        // Same-day (+0): Saturday 2026-12-26
        String awbSat = uniqueAwb();
        ingest(awbSat, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbSat), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        TurnResponse satResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbSat, "TEXT", "saturday evening", null));
        assertEquals("WAITING_FOR_CONFIRMATION", satResp.status());
        assertEquals("CONFIRM_REATTEMPT", satResp.route());
        assertTrue(satResp.reply().contains("2026-12-26"), "Expected Saturday 2026-12-26 in reply: " + satResp.reply());
        verify(mockedGen, never()).generateReply(any(), eq(awbSat), any(), any(), any(), any());

        // Exact +3 boundary: Tuesday 2026-12-29
        String awbTue = uniqueAwb();
        ingest(awbTue, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbTue), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        TurnResponse tueResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbTue, "TEXT", "tuesday morning", null));
        assertEquals("WAITING_FOR_CONFIRMATION", tueResp.status());
        assertEquals("CONFIRM_REATTEMPT", tueResp.route());
        assertTrue(tueResp.reply().contains("2026-12-29"), "Expected Tuesday 2026-12-29 in reply: " + tueResp.reply());
        verify(mockedGen, never()).generateReply(any(), eq(awbTue), any(), any(), any(), any());
    }

    @Test
    void rejectsSundayAndOutOfWindowWeekdaysViaPolicyValidatorWithoutSystemTwo() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(
                mockedDecision, mockedGen, props, fixedSaturdayValidator());

        String awbSun = uniqueAwb();
        ingest(awbSun, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbSun), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        TurnResponse sunResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbSun, "TEXT", "sunday morning", null));
        assertEquals("INVALID_DATE_OR_SLOT", sunResp.route());
        assertEquals("COLLECTING_DETAILS", sunResp.status());
        assertTrue(sunResp.reply().toLowerCase().contains("sunday"), sunResp.reply());
        verify(mockedGen, never()).generateReply(any(), eq(awbSun), any(), any(), any(), any());

        String awbWed = uniqueAwb();
        ingest(awbWed, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbWed), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        TurnResponse wedResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbWed, "TEXT", "WEDNESDAY evening", null));
        assertEquals("INVALID_DATE_OR_SLOT", wedResp.route());
        assertEquals("COLLECTING_DETAILS", wedResp.status());
        verify(mockedGen, never()).generateReply(any(), eq(awbWed), any(), any(), any(), any());

        // Week rollover (+6 days: Friday 2027-01-01)
        String awbFri = uniqueAwb();
        ingest(awbFri, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbFri), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        TurnResponse friResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbFri, "TEXT", "friday morning", null));
        assertEquals("INVALID_DATE_OR_SLOT", friResp.route());
        assertEquals("COLLECTING_DETAILS", friResp.status());
        verify(mockedGen, never()).generateReply(any(), eq(awbFri), any(), any(), any(), any());
    }

    @Test
    void doesNotMatchPartialWeekdaySubstrings() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(
                mockedDecision, mockedGen, props, fixedSaturdayValidator());

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));
        when(mockedGen.generateReply(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn("Which exact date works for you?");

        TurnResponse resp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "monsoon afternoon maybe", null));
        assertEquals("REATTEMPT", resp.route());
        assertFalse(resp.awaitingConfirmation());
    }

    @Test
    void barePincodeReplyInAddressIssueChecksServiceabilityAsksConfirmationAndUpdatesOnYes() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "ADDRESS_ISSUE");
        when(tmsClient.checkPincode("600016"))
                .thenReturn(new PincodeServiceability("600016", true, "Chennai", "Tamil Nadu", true, "OK"));

        TurnResponse first = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "600016", null));
        assertEquals("WAITING_FOR_CONFIRMATION", first.status());
        assertEquals("CONFIRM_ADDRESS", first.route());
        assertTrue(first.awaitingConfirmation());
        assertEquals("ADDRESS_UPDATE", first.pendingAction());
        assertEquals(0, first.aiCalls());
        assertTrue(first.reply().contains("600016"), first.reply());
        assertTrue(first.reply().contains("Chennai"), first.reply());
        verify(tmsClient).checkPincode("600016");
        verify(tmsClient, never()).updateAddress(eq(awb), any(), any());

        // Persisted inbound message stays PII-redacted as [PINCODE]
        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElseThrow();
        List<Message> msgs = messageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        assertTrue(msgs.stream().anyMatch(m -> "INBOUND".equals(m.getDirection()) && "[PINCODE]".equals(m.getBodyMasked())));

        // Replying YES executes /address with pincode 600016 and city Chennai
        TurnResponse confirm = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "YES", null));
        assertEquals("RESOLVED", confirm.status());
        assertEquals("RESCUED_ADDRESS_UPDATE", confirm.route());
        org.mockito.ArgumentCaptor<com.dellivery.ndr.tms.TmsModels.AddressUpdateRequest> addrCaptor =
                org.mockito.ArgumentCaptor.forClass(com.dellivery.ndr.tms.TmsModels.AddressUpdateRequest.class);
        verify(tmsClient).updateAddress(eq(awb), addrCaptor.capture(), any());
        assertEquals("600016", addrCaptor.getValue().pincode());
        assertEquals("Chennai", addrCaptor.getValue().city());
    }

    @Test
    void bareUnserviceablePincodeBlocksAddressWriteInAddressIssue() {
        String awb = uniqueAwb();
        ingest(awb, "en", 1, "ADDRESS_ISSUE");
        when(tmsClient.checkPincode("999999"))
                .thenReturn(new PincodeServiceability("999999", false, null, null, false, "Not serviceable"));

        TurnResponse resp = orchestrator.handleCustomerTurn(new TurnRequest(awb, "TEXT", "999999", null));
        assertEquals("COLLECTING_DETAILS", resp.status());
        assertEquals("PINCODE_UNSERVICEABLE", resp.route());
        assertEquals(0, resp.aiCalls());
        verify(tmsClient).checkPincode("999999");
        verify(tmsClient, never()).updateAddress(eq(awb), any(), any());
    }

    @Test
    void inlinePincodeWithAddressUpdateIntentChecksServiceabilityInsteadOfReaskingForm() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(mockedDecision, mockedGen, props);

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "ADDRESS_ISSUE");
        when(tmsClient.checkPincode("600016"))
                .thenReturn(new PincodeServiceability("600016", true, "Chennai", "Tamil Nadu", true, "OK"));
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.ADDRESS_UPDATE, 0.92, 0.0, 0.0, 0.0, 0.0, 1.0, false, 100, 20, null));

        TurnResponse resp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "please update pincode to 600016", null));
        assertEquals("WAITING_FOR_CONFIRMATION", resp.status());
        assertEquals("CONFIRM_ADDRESS", resp.route());
        assertTrue(resp.awaitingConfirmation());
        verify(tmsClient).checkPincode("600016");
        verify(tmsClient, never()).updateAddress(eq(awb), any(), any());
    }

    @Test
    void parsesDayAfterTomorrowTypoWithNightAndAfternoonIntoConfirmReattempt() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(
                mockedDecision, mockedGen, props, fixedSaturdayValidator());

        String awb = uniqueAwb();
        ingest(awb, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awb), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.90, 0.0, 0.0, 0.0, 0.85, 1.0, false, 100, 20, null));

        TurnResponse resp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awb, "TEXT", "dayafter tomorro noght or afternoon", null));
        assertEquals("WAITING_FOR_CONFIRMATION", resp.status());
        assertEquals("CONFIRM_REATTEMPT", resp.route());
        assertTrue(resp.awaitingConfirmation());
        assertEquals("REATTEMPT", resp.pendingAction());
        assertTrue(resp.reply().contains("2026-12-28"), "Expected day after tomorrow 2026-12-28: " + resp.reply());
        assertTrue(resp.reply().contains("afternoon"), resp.reply());
        assertTrue(resp.reply().toLowerCase().contains("night deliveries are not available"), resp.reply());
        assertEquals(1, resp.aiCalls());
        verify(mockedGen, never()).generateReply(any(), eq(awb), any(), any(), any(), any());
    }

    @Test
    void parsesClockTimeIntoDeliverySlotForConfirmReattempt() {
        GeminiDecisionService mockedDecision = org.mockito.Mockito.mock(GeminiDecisionService.class);
        GeminiConversationService mockedGen = org.mockito.Mockito.mock(GeminiConversationService.class);
        InboundTurnOrchestrator orchestratorUnderTest = customOrchestrator(
                mockedDecision, mockedGen, props, fixedSaturdayValidator());

        // "tomorrow 10am" -> 2026-12-27 + morning slot (note: 2026-12-27 is Sunday in fixedSaturdayValidator, so test "today 10am" and "tuesday 2:30 pm")
        String awbMorning = uniqueAwb();
        ingest(awbMorning, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbMorning), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.97, 0.0, 0.0, 0.0, 0.35, 1.0, false, 100, 20, null));

        TurnResponse morningResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbMorning, "TEXT", "today 10am", null));
        assertEquals("WAITING_FOR_CONFIRMATION", morningResp.status());
        assertEquals("CONFIRM_REATTEMPT", morningResp.route());
        assertTrue(morningResp.reply().contains("2026-12-26"), morningResp.reply());
        assertTrue(morningResp.reply().contains("morning"), morningResp.reply());
        verify(mockedGen, never()).generateReply(any(), eq(awbMorning), any(), any(), any(), any());

        String awbAfternoon = uniqueAwb();
        ingest(awbAfternoon, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbAfternoon), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.97, 0.0, 0.0, 0.0, 0.35, 1.0, false, 100, 20, null));

        TurnResponse afternoonResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbAfternoon, "TEXT", "monday 2:30 pm", null));
        assertEquals("WAITING_FOR_CONFIRMATION", afternoonResp.status());
        assertEquals("CONFIRM_REATTEMPT", afternoonResp.route());
        assertTrue(afternoonResp.reply().contains("afternoon"), afternoonResp.reply());

        String awbEvening = uniqueAwb();
        ingest(awbEvening, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awbEvening), any(), any(), any(), any()))
                .thenReturn(new DecisionResult(Intent.REATTEMPT, 0.97, 0.0, 0.0, 0.0, 0.35, 1.0, false, 100, 20, null));

        TurnResponse eveningResp = orchestratorUnderTest.handleCustomerTurn(
                new TurnRequest(awbEvening, "TEXT", "tuesday 18:00", null));
        assertEquals("WAITING_FOR_CONFIRMATION", eveningResp.status());
        assertEquals("CONFIRM_REATTEMPT", eveningResp.route());
        assertTrue(eveningResp.reply().contains("evening"), eveningResp.reply());
    }
}
