package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.GeminiConversationService;
import com.dellivery.ndr.ai.GeminiDecisionService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.BrandConfig;
import com.dellivery.ndr.entity.Conversation;
import com.dellivery.ndr.entity.RescueOutcome;
import com.dellivery.ndr.entity.Shipment;
import com.dellivery.ndr.entity.domain.ConversationStatus;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.safety.DeliveryPolicyValidator;
import com.dellivery.ndr.service.safety.PiiProtectionService;
import com.dellivery.ndr.service.safety.StopDetectionService;
import com.dellivery.ndr.service.safety.TemplateCatalogService;
import com.dellivery.ndr.service.tms.TmsClient;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SelectiveAnalyticsCacheInvalidationTest {

    @Test
    void ndrIngestionPublishesDirtyEventOnlyWhenShipmentIsSavedNotOnDedupSkip() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        ConversationLedger ledger = mock(ConversationLedger.class);
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        TemplateCatalogService templates = mock(TemplateCatalogService.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        AppProperties props = new AppProperties();

        NdrIngestionService service = new NdrIngestionService(
                shipmentRepo, convRepo, brandRepo, ledger, redis,
                new PiiProtectionService(), templates, mock(TmsClient.class),
                props, null, null, null, publisher
        );

        NdrWebhookPayload payload = new NdrWebhookPayload(
                "evt-1", "AWB-CACHE-1", "Wakefit", "Dev", "9876543210",
                "en", "COD", new BigDecimal("500.00"), 1,
                "ADDRESS_ISSUE", "Incomplete", "560034", "Bengaluru", "Karnataka"
        );

        // Dedup skip must NOT publish analytics.dirty
        when(redis.acquireDedupLock("AWB-CACHE-1", "evt-1")).thenReturn(false);
        when(shipmentRepo.findByAwb("AWB-CACHE-1")).thenReturn(Optional.empty());
        service.ingestNdrCreated(payload);
        verify(publisher, never()).publishEvent(any());

        // Real ingestion MUST publish NDR_INGESTED
        when(redis.acquireDedupLock("AWB-CACHE-1", "evt-1")).thenReturn(true);
        when(brandRepo.findById("Wakefit")).thenReturn(Optional.of(new BrandConfig("Wakefit")));
        when(shipmentRepo.save(any(Shipment.class))).thenAnswer(inv -> {
            Shipment s = inv.getArgument(0);
            s.setId(10L);
            return s;
        });
        when(convRepo.save(any(Conversation.class))).thenAnswer(inv -> {
            Conversation c = inv.getArgument(0);
            c.setId(20L);
            return c;
        });
        when(templates.starterTemplateKey(anyString(), anyString())).thenReturn("TPL_START");
        when(templates.renderStarter(anyString(), anyString(), anyString(), anyString())).thenReturn("Hello");

        service.ingestNdrCreated(payload);

        ArgumentCaptor<AnalyticsDirtyEvent> captor = ArgumentCaptor.forClass(AnalyticsDirtyEvent.class);
        verify(publisher).publishEvent(captor.capture());
        assertEquals(AnalyticsDirtyEvent.Reason.NDR_INGESTED, captor.getValue().reason());
    }

    @Test
    void conversationLedgerPublishesDirtyEventWhenOutcomeRecorded() {
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        ConversationLedger ledger = new ConversationLedger(
                mock(MessageRepository.class),
                mock(ShipmentEventRepository.class),
                outcomeRepo,
                mock(AiUsageLogRepository.class),
                null, null, null, null, null,
                publisher
        );

        Shipment shipment = new Shipment();
        shipment.setId(1L);
        shipment.setBrandName("Wakefit");
        shipment.setReasonCode("ADDRESS_ISSUE");
        Conversation conv = new Conversation();
        conv.setId(2L);
        conv.setLanguage("en");
        conv.setCreatedAt(Instant.now().minusSeconds(60));

        ledger.recordOutcome(shipment, conv, "RESCUED_REATTEMPT", "REATTEMPT", "KEY-1");

        verify(outcomeRepo).save(any(RescueOutcome.class));
        ArgumentCaptor<AnalyticsDirtyEvent> captor = ArgumentCaptor.forClass(AnalyticsDirtyEvent.class);
        verify(publisher).publishEvent(captor.capture());
        assertEquals(AnalyticsDirtyEvent.Reason.OUTCOME_RECORDED, captor.getValue().reason());
    }

    @Test
    void inboundTurnOptOutPublishesShipmentStatusUpdated() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ConversationLedger ledger = mock(ConversationLedger.class);
        TmsClient tms = mock(TmsClient.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        AppProperties props = new AppProperties();

        Shipment shipment = new Shipment();
        shipment.setId(10L);
        shipment.setAwb("AWB-STOP-1");
        shipment.setAttemptNo(1);
        shipment.setOptedOut(false);
        shipment.setStatus("NDR_OPEN");

        Conversation conv = new Conversation();
        conv.setId(20L);
        conv.setShipmentId(10L);
        conv.setStatus(ConversationStatus.WAITING_FOR_CUSTOMER);
        conv.setLanguage("en");

        when(shipmentRepo.findByAwb("AWB-STOP-1")).thenReturn(Optional.of(shipment));
        when(convRepo.findFirstByShipmentIdOrderByCreatedAtDesc(10L)).thenReturn(Optional.of(conv));
        when(tms.optOut(anyString(), any(), anyString())).thenReturn(
                new TmsActionResult(true, 200, "OPT-OUT-AWB-STOP-1", "{}", false, null));

        InboundTurnOrchestrator orchestrator = new InboundTurnOrchestrator(
                shipmentRepo, convRepo, ledger,
                new StopDetectionService(),
                new PiiProtectionService(),
                new DeliveryPolicyValidator(Clock.systemUTC()),
                new TemplateCatalogService(),
                mock(GeminiDecisionService.class),
                mock(GeminiConversationService.class),
                tms,
                new ObjectMapper(),
                props,
                null, null, null,
                publisher
        );

        orchestrator.handleCustomerTurn(new InboundTurnOrchestrator.TurnRequest("AWB-STOP-1", "TEXT", "STOP", null));

        ArgumentCaptor<AnalyticsDirtyEvent> captor = ArgumentCaptor.forClass(AnalyticsDirtyEvent.class);
        verify(publisher).publishEvent(captor.capture());
        assertEquals(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED, captor.getValue().reason());
    }

    @Test
    void slaEscalationPublishesShipmentStatusUpdated() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        AppProperties props = new AppProperties();

        Shipment shipment = new Shipment();
        shipment.setId(5L);
        shipment.setAwb("AWB-SLA-1");
        shipment.setBrandName("Wakefit");
        shipment.setOptedOut(false);
        shipment.setStatus("NDR_OPEN");

        Conversation conv = new Conversation();
        conv.setId(6L);
        conv.setShipmentId(5L);
        conv.setStatus(ConversationStatus.WAITING_FOR_CUSTOMER);
        conv.setSlaReminderSent(true);
        conv.setLanguage("en");

        when(convRepo.findById(6L)).thenReturn(Optional.of(conv));
        when(shipmentRepo.findById(5L)).thenReturn(Optional.of(shipment));

        SlaReminderScheduler scheduler = new SlaReminderScheduler(
                convRepo, shipmentRepo, mock(ConversationLedger.class),
                new TemplateCatalogService(), props, null, null, publisher
        );

        scheduler.stepConversationSlaForDemo(6L);

        ArgumentCaptor<AnalyticsDirtyEvent> captor = ArgumentCaptor.forClass(AnalyticsDirtyEvent.class);
        verify(publisher).publishEvent(captor.capture());
        assertEquals(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED, captor.getValue().reason());
    }
}
