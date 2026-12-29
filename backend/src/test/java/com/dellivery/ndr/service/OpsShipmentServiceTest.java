package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.AiModel;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.MessageTemplate;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiModelRepository;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.MessageTemplateRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.service.OpsShipmentService.ManualReplyResult;
import com.dellivery.ndr.service.OpsShipmentService.MaskedConversation;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpsShipmentServiceTest {

    @Test
    void masksRawStreetAddressFromPendingActionPayloadWithoutMutatingEntity() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        AiCostLedgerService costLedger = mock(AiCostLedgerService.class);

        ConversationLedger ledger = new ConversationLedger(
                messageRepo, eventRepo, mock(RescueOutcomeRepository.class), aiUsageRepo, null);
        OpsShipmentService service = new OpsShipmentService(
                shipmentRepo, conversationRepo, messageRepo, eventRepo,
                aiUsageRepo, brandRepo, costLedger, new PiiProtectionService(), ledger, mock(JdbcTemplate.class), null, null
        );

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

        Map<String, Object> body = service.getShipmentDetail("AWB-PII-1").orElseThrow();
        MaskedConversation returned = (MaskedConversation) body.get("activeConversation");
        String payload = returned.pendingActionPayload();

        assertFalse(payload.contains("Flat 402 Sunshine Apartments"), "Raw street address leaked: " + payload);
        assertFalse(payload.contains("Near Metro"), "Raw landmark leaked: " + payload);
        assertTrue(payload.contains("560034"), "Pincode should remain visible: " + payload);
        assertTrue(payload.contains("[REDACTED_ADDRESS]"), "Expected redaction marker: " + payload);
        // Original entity stays unmutated for TMS execution on confirmation
        assertTrue(conv.getPendingActionPayload().contains("Flat 402 Sunshine Apartments"));
    }

    @Test
    void manualReplyRedactsPiiAppendsRedisAndBlocksOptedOutShipments() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        RedisScratchpadService redis = mock(RedisScratchpadService.class);

        ConversationLedger ledger = new ConversationLedger(
                messageRepo, eventRepo, mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class), redis);
        OpsShipmentService service = new OpsShipmentService(
                shipmentRepo, conversationRepo, messageRepo, eventRepo,
                mock(AiUsageLogRepository.class), mock(BrandConfigRepository.class),
                mock(AiCostLedgerService.class), new PiiProtectionService(), ledger, mock(JdbcTemplate.class), null, null
        );

        Conversation conv = new Conversation();
        conv.setId(20L);
        conv.setShipmentId(2L);
        conv.setAwb("AWB-OP-1");
        conv.setLanguage("en");
        conv.setStatus(ConversationStatus.ESCALATED);

        Shipment shipment = new Shipment();
        shipment.setId(2L);
        shipment.setAwb("AWB-OP-1");
        shipment.setOptedOut(false);

        when(conversationRepo.findById(20L)).thenReturn(Optional.of(conv));
        when(shipmentRepo.findById(2L)).thenReturn(Optional.of(shipment));
        when(messageRepo.save(any(Message.class))).thenAnswer(inv -> inv.getArgument(0));

        assertInstanceOf(ManualReplyResult.Invalid.class, service.sendManualReply(20L, "   "));

        ManualReplyResult sent = service.sendManualReply(20L, "Call 9876543210 if needed");
        ManualReplyResult.Sent sentResult = assertInstanceOf(ManualReplyResult.Sent.class, sent);
        assertFalse(sentResult.message().getBodyMasked().contains("9876543210"));
        verify(redis).appendConversationTurn(eq("AWB-OP-1"), eq(20L), eq("OPERATOR"), any());

        shipment.setOptedOut(true);
        assertInstanceOf(ManualReplyResult.OptedOut.class, service.sendManualReply(20L, "Hello again"));
    }

    @Test
    void setHumanTakeoverPersistsFlagAndAuditEvent() {
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        ConversationLedger ledger = new ConversationLedger(
                mock(MessageRepository.class), eventRepo,
                mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class), null);
        OpsShipmentService service = new OpsShipmentService(
                mock(ShipmentRepository.class), conversationRepo, mock(MessageRepository.class),
                eventRepo, mock(AiUsageLogRepository.class), mock(BrandConfigRepository.class),
                mock(AiCostLedgerService.class), new PiiProtectionService(), ledger, mock(JdbcTemplate.class), null, null
        );

        Conversation conv = new Conversation();
        conv.setId(30L);
        conv.setShipmentId(3L);
        conv.setAwb("AWB-HT-1");
        when(conversationRepo.findById(30L)).thenReturn(Optional.of(conv));

        Conversation updated = service.setHumanTakeover(30L, true).orElseThrow();
        assertTrue(updated.isHumanTakeover());

        ArgumentCaptor<ShipmentEvent> evCaptor = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(eventRepo).save(evCaptor.capture());
        assertEquals("HUMAN_TAKEOVER_ON", evCaptor.getValue().getEventType());
        assertEquals("OPERATOR", evCaptor.getValue().getEventSource());
    }

    @Test
    @SuppressWarnings("unchecked")
    void getShipmentDetailEnrichesModelNameAndTemplateKeyFromLookupTables() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);
        AiModelRepository aiModelRepo = mock(AiModelRepository.class);
        MessageTemplateRepository templateRepo = mock(MessageTemplateRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);
        AiCostLedgerService costLedger = mock(AiCostLedgerService.class);

        ConversationLedger ledger = new ConversationLedger(
                messageRepo, eventRepo, mock(RescueOutcomeRepository.class), aiUsageRepo, null);
        OpsShipmentService service = new OpsShipmentService(
                shipmentRepo, conversationRepo, messageRepo, eventRepo,
                aiUsageRepo, brandRepo, costLedger,
                new PiiProtectionService(), ledger, mock(JdbcTemplate.class), null, null,
                aiModelRepo, templateRepo
        );

        Shipment s = new Shipment();
        s.setId(4L);
        s.setAwb("AWB-ENRICH-1");
        s.setBrandCode("SNITCH");
        when(shipmentRepo.findByAwb("AWB-ENRICH-1")).thenReturn(Optional.of(s));
        when(brandRepo.findById("SNITCH")).thenReturn(Optional.of(new BrandConfig("SNITCH", "Snitch")));

        Conversation conv = new Conversation();
        conv.setId(40L);
        conv.setAwb("AWB-ENRICH-1");
        conv.setStatus(ConversationStatus.WAITING_FOR_CUSTOMER);
        when(conversationRepo.findByAwbOrderByCreatedAtDesc("AWB-ENRICH-1")).thenReturn(List.of(conv));

        MessageTemplate tpl = new MessageTemplate("NDR_STARTER_EN");
        tpl.setId((short) 7);
        when(templateRepo.findAll()).thenReturn(List.of(tpl));

        Message botMsg = new Message();
        botMsg.setId(100L);
        botMsg.setConversationId(40L);
        botMsg.setAwb("AWB-ENRICH-1");
        botMsg.setDirection("OUTBOUND");
        botMsg.setSenderType("BOT");
        botMsg.setBodyMasked("Hi, delivery failed.");
        botMsg.setTemplateId((short) 7);
        when(messageRepo.findByConversationIdOrderByCreatedAtAsc(40L)).thenReturn(List.of(botMsg));
        when(eventRepo.findByAwbOrderByCreatedAtAsc("AWB-ENRICH-1")).thenReturn(List.of());

        AiModel model = new AiModel("gemini-2.5-flash");
        model.setId((short) 3);
        when(aiModelRepo.findAll()).thenReturn(List.of(model));

        AiUsageLog log = new AiUsageLog();
        log.setId(200L);
        log.setConversationId(40L);
        log.setAwb("AWB-ENRICH-1");
        log.setAiModelId((short) 3);
        log.setTotalTokens(120);
        log.setCostUsd(new BigDecimal("0.00010000"));
        when(aiUsageRepo.findByAwbOrderByCreatedAtAsc("AWB-ENRICH-1")).thenReturn(List.of(log));
        when(costLedger.toInr(new BigDecimal("0.00010000"))).thenReturn(new BigDecimal("0.0084"));

        Map<String, Object> body = service.getShipmentDetail("AWB-ENRICH-1").orElseThrow();
        OpsShipmentService.EnrichedShipment enrichedShipment =
                (OpsShipmentService.EnrichedShipment) body.get("shipment");
        assertEquals("SNITCH", enrichedShipment.brandCode());
        assertEquals("Snitch", enrichedShipment.brandName());

        List<OpsShipmentService.EnrichedMessage> messages =
                (List<OpsShipmentService.EnrichedMessage>) body.get("messages");
        List<OpsShipmentService.EnrichedAiUsage> usage =
                (List<OpsShipmentService.EnrichedAiUsage>) body.get("aiUsage");

        assertEquals(1, messages.size());
        assertEquals("NDR_STARTER_EN", messages.get(0).templateKey());
        assertEquals((short) 7, messages.get(0).templateId());

        assertEquals(1, usage.size());
        assertEquals("gemini-2.5-flash", usage.get(0).modelName());
        assertEquals((short) 3, usage.get(0).aiModelId());
        assertEquals(120, usage.get(0).totalTokens());
    }
}
