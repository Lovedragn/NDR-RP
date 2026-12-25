package com.dellivery.ndr.api;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.Conversation;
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
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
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
}
