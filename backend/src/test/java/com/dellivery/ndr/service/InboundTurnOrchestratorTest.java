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
import com.dellivery.ndr.safety.LanguageResolverService;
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
    @Autowired private LanguageResolverService languageResolver;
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
                stopDetector, pii, languageResolver, policyValidator, templates,
                mockedDecision, conversationService, tmsClient, redis, objectMapper, defaultProps
        );

        String awb80 = uniqueAwb();
        ingest(awb80, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awb80), any(), any()))
                .thenReturn(new DecisionResult(Intent.OPT_OUT_REQUEST, 0.80, 0.80, 0.0, 0.0, false, 100, 20));

        TurnResponse disambig = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb80, "TEXT", "maybe stop bothering me", null));
        assertEquals("WAITING_FOR_CONFIRMATION", disambig.status());
        assertEquals("OPT_OUT_DISAMBIGUATION", disambig.route());
        verify(tmsClient, never()).optOut(eq(awb80), any(), any());

        String awb85 = uniqueAwb();
        ingest(awb85, "en", 1, "CUSTOMER_UNAVAILABLE");
        when(mockedDecision.classify(any(), eq(awb85), any(), any()))
                .thenReturn(new DecisionResult(Intent.OPT_OUT_REQUEST, 0.85, 0.85, 0.0, 0.0, false, 100, 20));

        TurnResponse optedOut = customOrchestrator.handleCustomerTurn(
                new TurnRequest(awb85, "TEXT", "please stop contacting me forever", null));
        assertEquals("OPTED_OUT", optedOut.status());
        verify(tmsClient).optOut(eq(awb85), any(), eq("OPT-OUT-" + awb85));
    }
}
