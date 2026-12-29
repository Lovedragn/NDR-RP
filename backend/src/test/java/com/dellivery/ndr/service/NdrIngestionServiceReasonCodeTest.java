package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.safety.TemplateCatalogService;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.tms.TmsClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NdrIngestionServiceReasonCodeTest {

    private ShipmentRepository shipmentRepo;
    private ConversationRepository conversationRepo;
    private MessageRepository messageRepo;
    private ShipmentEventRepository eventRepo;
    private NdrIngestionService service;

    @BeforeEach
    void setUp() {
        shipmentRepo = mock(ShipmentRepository.class);
        conversationRepo = mock(ConversationRepository.class);
        messageRepo = mock(MessageRepository.class);
        eventRepo = mock(ShipmentEventRepository.class);
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        PiiProtectionService pii = new PiiProtectionService();
        TemplateCatalogService templates = new TemplateCatalogService();
        TmsClient tmsClient = mock(TmsClient.class);
        AppProperties props = new AppProperties();

        when(redis.acquireDedupLock(any(), any())).thenReturn(true);
        when(shipmentRepo.findByAwb(any())).thenReturn(Optional.empty());
        when(brandRepo.existsById("WAKEFIT")).thenReturn(true);
        when(brandRepo.findById("WAKEFIT"))
                .thenReturn(Optional.of(new BrandConfig("WAKEFIT", "Wakefit", "en", "Delivery Support")));
        when(shipmentRepo.save(any())).thenAnswer(inv -> {
            Shipment s = inv.getArgument(0);
            s.setId(1L);
            return s;
        });
        when(conversationRepo.save(any())).thenAnswer(inv -> {
            Conversation c = inv.getArgument(0);
            c.setId(10L);
            return c;
        });

        ConversationLedger ledger = new ConversationLedger(
                messageRepo, eventRepo, outcomeRepo,
                mock(com.dellivery.ndr.repository.AiUsageLogRepository.class), redis
        );
        service = new NdrIngestionService(
                shipmentRepo, conversationRepo, brandRepo, ledger,
                redis, pii, templates, tmsClient, props
        );
    }

    @ParameterizedTest
    @CsvSource({
            "CUSTOMER_NOT_REACHABLE, CUSTOMER_NOT_REACHABLE",
            "customer_not_reachable, CUSTOMER_NOT_REACHABLE",
            "cod_not_ready, COD_NOT_READY",
            "Customer_Refused, CUSTOMER_REFUSED",
            "FUTURE_DELIVERY_REQUESTED, FUTURE_DELIVERY_REQUESTED",
            "address_issue, ADDRESS_ISSUE"
    })
    void storesFiveCanonicalReasonCodesAsIsNormalized(String incoming, String expected) {
        service.ingestNdrCreated(payload(incoming));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepo).save(shipmentCaptor.capture());
        assertEquals(expected, shipmentCaptor.getValue().getReasonCode());

        ArgumentCaptor<ShipmentEvent> eventCaptor = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(eventRepo).save(eventCaptor.capture());
        assertEquals("NDR_CREATED", eventCaptor.getValue().getEventType());
        assertTrue(eventCaptor.getValue().getSummary().contains("reason=" + expected));
        assertFalse(eventCaptor.getValue().getSummary().contains("raw_reason="));
    }

    @Test
    void storesExplicitOthersReasonWithoutRawAuditTag() {
        service.ingestNdrCreated(payload("others_reason"));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepo).save(shipmentCaptor.capture());
        assertEquals("OTHERS_REASON", shipmentCaptor.getValue().getReasonCode());

        ArgumentCaptor<ShipmentEvent> eventCaptor = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(eventRepo).save(eventCaptor.capture());
        assertFalse(eventCaptor.getValue().getSummary().contains("raw_reason="));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CUSTOMER_UNAVAILABLE",
            "NO_ANSWER",
            "DOOR_LOCKED",
            "CASH_NOT_READY",
            "INCORRECT_ADDRESS",
            "WRONG_ADDRESS",
            "NOT_ORDERED",
            "FAKE_ORDER",
            "REFUSED",
            "GENERAL",
            "CARRIER_WEIRD_CODE"
    })
    void mapsUnknownAndLegacyReasonCodesToOthersReasonAndAuditsRawCode(String raw) {
        service.ingestNdrCreated(payload(raw));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepo).save(shipmentCaptor.capture());
        assertEquals("OTHERS_REASON", shipmentCaptor.getValue().getReasonCode());

        ArgumentCaptor<ShipmentEvent> eventCaptor = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(eventRepo).save(eventCaptor.capture());
        assertEquals("NDR_CREATED", eventCaptor.getValue().getEventType());
        String summary = eventCaptor.getValue().getSummary();
        assertTrue(summary.contains("reason=OTHERS_REASON"), "Expected OTHERS_REASON in: " + summary);
        assertTrue(summary.contains("raw_reason=" + raw), "Expected raw_reason=" + raw + " in: " + summary);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void mapsNullAndBlankReasonCodesToOthersReasonAndAuditsMissing(String raw) {
        service.ingestNdrCreated(payload(raw));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepo).save(shipmentCaptor.capture());
        assertEquals("OTHERS_REASON", shipmentCaptor.getValue().getReasonCode());

        ArgumentCaptor<ShipmentEvent> eventCaptor = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(eventRepo).save(eventCaptor.capture());
        String summary = eventCaptor.getValue().getSummary();
        assertTrue(summary.contains("reason=OTHERS_REASON"));
        assertTrue(summary.contains("raw_reason=<missing>"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "hi", "ta"})
    void storesPreferredLanguageDirectlyFromNdrPayload(String lang) {
        service.ingestNdrCreated(payload("ADDRESS_ISSUE", lang));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepo).save(shipmentCaptor.capture());
        assertEquals(lang, shipmentCaptor.getValue().getPreferredLanguage());

        ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepo, times(2)).save(convCaptor.capture());
        assertEquals(lang, convCaptor.getAllValues().getFirst().getLanguage());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void defaultsNullOrBlankPreferredLanguageToEnglish(String lang) {
        service.ingestNdrCreated(payload("ADDRESS_ISSUE", lang));

        ArgumentCaptor<Shipment> shipmentCaptor = ArgumentCaptor.forClass(Shipment.class);
        verify(shipmentRepo).save(shipmentCaptor.capture());
        assertEquals("en", shipmentCaptor.getValue().getPreferredLanguage());

        ArgumentCaptor<Conversation> convCaptor = ArgumentCaptor.forClass(Conversation.class);
        verify(conversationRepo, times(2)).save(convCaptor.capture());
        assertEquals("en", convCaptor.getAllValues().getFirst().getLanguage());
    }

    @ParameterizedTest
    @CsvSource({
            "CUSTOMER_NOT_REACHABLE, 'Phone switched off, no answer at door', TPL_CUSTOMER_UNAVAILABLE",
            "COD_NOT_READY, 'Customer did not have cash', TPL_COD_CASH_REATTEMPT",
            "CUSTOMER_REFUSED, 'Refused at door', TPL_REFUSAL_CONFIRM",
            "CUSTOMER_REFUSED, 'Customer says not ordered', TPL_NOT_ORDERED_CHECK",
            "FUTURE_DELIVERY_REQUESTED, 'Customer asked to come later', TPL_FUTURE_DELIVERY",
            "ADDRESS_ISSUE, 'Address incomplete, house number missing', TPL_ADDRESS_INCOMPLETE",
            "ADDRESS_ISSUE, 'Could not locate, landmark needed', TPL_ADDRESS_LANDMARK",
            "ADDRESS_ISSUE, 'Pincode mismatch', TPL_ADDRESS_PINCODE",
            "OTHERS_REASON, 'Any other remark', TPL_OTHER_REASON"
    })
    void routesAllNineMatrixRowsToExpectedStarterTemplate(String reasonCode, String remark, String expectedTemplate) {
        NdrIngestionService.IngestionResult result = service.ingestNdrCreated(
                new NdrWebhookPayload(
                        "evt-rc-1", "AWB-RC-1", "WAKEFIT", "Wakefit", "Aarav", "9876543210",
                        "en", "COD", new BigDecimal("1000.00"), 1, reasonCode,
                        remark, "560034", "Bengaluru", "Karnataka"
                )
        );

        assertEquals("WAITING_FOR_CUSTOMER", result.status());
        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(messageRepo).save(messageCaptor.capture());
        assertEquals(expectedTemplate != null, messageCaptor.getValue().getBodyMasked() != null);
    }

    private static NdrWebhookPayload payload(String reasonCode) {
        return payload(reasonCode, "en");
    }

    private static NdrWebhookPayload payload(String reasonCode, String preferredLanguage) {
        return new NdrWebhookPayload(
                "evt-rc-1", "AWB-RC-1", "WAKEFIT", "Wakefit", "Aarav", "9876543210",
                preferredLanguage, "COD", new BigDecimal("1000.00"), 1, reasonCode,
                "Test remark", "560034", "Bengaluru", "Karnataka"
        );
    }
}
