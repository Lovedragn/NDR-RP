package com.dellivery.ndr.api;

import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.MessageTemplate;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.MessageTemplateRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.InboundTurnOrchestrator;
import com.dellivery.ndr.service.OpsShipmentService.EnrichedMessage;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatControllerTest {

    @Test
    @SuppressWarnings("unchecked")
    void getChatStateIncludesTemplateKeyOnOutboundBotMessages() {
        ShipmentRepository shipmentRepo = mock(ShipmentRepository.class);
        ConversationRepository conversationRepo = mock(ConversationRepository.class);
        MessageRepository messageRepo = mock(MessageRepository.class);
        MessageTemplateRepository templateRepo = mock(MessageTemplateRepository.class);
        BrandConfigRepository brandRepo = mock(BrandConfigRepository.class);

        ChatController controller = new ChatController(
                mock(InboundTurnOrchestrator.class),
                shipmentRepo,
                conversationRepo,
                messageRepo,
                templateRepo,
                brandRepo
        );

        Shipment shipment = new Shipment();
        shipment.setId(5L);
        shipment.setAwb("AWB-CHAT-1");
        shipment.setBrandCode("WAKEFIT");
        shipment.setReasonCode("ADDRESS_ISSUE");
        shipment.setAttemptNo(1);
        shipment.setPreferredLanguage("en");
        when(shipmentRepo.findByAwb("AWB-CHAT-1")).thenReturn(Optional.of(shipment));
        when(brandRepo.findById("WAKEFIT")).thenReturn(Optional.of(new BrandConfig("WAKEFIT", "Wakefit")));

        Conversation conv = new Conversation();
        conv.setId(50L);
        conv.setShipmentId(5L);
        conv.setStatus(ConversationStatus.WAITING_FOR_CUSTOMER);
        conv.setLanguage("en");
        when(conversationRepo.findFirstByShipmentIdOrderByCreatedAtDesc(5L)).thenReturn(Optional.of(conv));

        MessageTemplate tpl = new MessageTemplate("SLA_REMINDER_EN");
        tpl.setId((short) 12);
        when(templateRepo.findAll()).thenReturn(List.of(tpl));

        Message botMsg = new Message();
        botMsg.setId(301L);
        botMsg.setConversationId(50L);
        botMsg.setDirection("OUTBOUND");
        botMsg.setSenderType("BOT");
        botMsg.setBodyMasked("Reminder: please confirm delivery.");
        botMsg.setTemplateId((short) 12);

        Message customerMsg = new Message();
        customerMsg.setId(302L);
        customerMsg.setConversationId(50L);
        customerMsg.setDirection("INBOUND");
        customerMsg.setSenderType("CUSTOMER");
        customerMsg.setBodyMasked("Tomorrow morning works.");

        when(messageRepo.findByConversationIdOrderByCreatedAtAsc(50L)).thenReturn(List.of(botMsg, customerMsg));

        ResponseEntity<?> response = controller.getChatState("AWB-CHAT-1");
        assertEquals(200, response.getStatusCode().value());

        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertEquals("Wakefit", body.get("brandName"));
        List<EnrichedMessage> messages = (List<EnrichedMessage>) body.get("messages");
        assertEquals(2, messages.size());
        assertEquals("AWB-CHAT-1", messages.get(0).awb());
        assertEquals("SLA_REMINDER_EN", messages.get(0).templateKey());
        assertEquals((short) 12, messages.get(0).templateId());
        assertNull(messages.get(1).templateKey());
    }
}
