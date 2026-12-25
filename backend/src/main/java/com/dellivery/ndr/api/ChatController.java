package com.dellivery.ndr.api;

import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.InboundTurnOrchestrator;
import com.dellivery.ndr.service.InboundTurnOrchestrator.TurnRequest;
import com.dellivery.ndr.service.InboundTurnOrchestrator.TurnResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/v1/chat")
public class ChatController {

    private final InboundTurnOrchestrator orchestrator;
    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final MessageRepository messageRepo;

    public ChatController(
            InboundTurnOrchestrator orchestrator,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo
    ) {
        this.orchestrator = orchestrator;
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
    }

    @PostMapping("/turn")
    public ResponseEntity<TurnResponse> handleTurn(@RequestBody TurnRequest request) {
        if (request == null || request.awb() == null || request.awb().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(orchestrator.handleCustomerTurn(request));
    }

    @GetMapping("/{awb}")
    public ResponseEntity<?> getChatState(@PathVariable String awb) {
        Shipment shipment = shipmentRepo.findByAwb(awb).orElse(null);
        if (shipment == null) {
            return ResponseEntity.notFound().build();
        }
        Conversation conv = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb).orElse(null);
        List<Message> messages = conv == null ? List.of()
                : messageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        return ResponseEntity.ok(Map.of(
                "awb", shipment.getAwb(),
                "brandName", shipment.getBrandName(),
                "reasonCode", shipment.getReasonCode(),
                "attemptNo", shipment.getAttemptNo(),
                "optedOut", shipment.isOptedOut(),
                "status", conv == null ? "NONE" : conv.getStatus().name(),
                "language", conv == null ? shipment.getPreferredLanguage() : conv.getLanguage(),
                "humanTakeover", conv != null && conv.isHumanTakeover(),
                "pendingAction", conv == null || conv.getPendingAction() == null ? "" : conv.getPendingAction(),
                "messages", messages
        ));
    }
}
