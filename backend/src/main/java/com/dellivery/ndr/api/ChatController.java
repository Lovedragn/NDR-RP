package com.dellivery.ndr.api;

import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.InboundTurnOrchestrator;
import com.dellivery.ndr.service.InboundTurnOrchestrator.TurnRequest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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

    @GetMapping("/threads")
    public ResponseEntity<List<Shipment>> listRecentThreads(
            @RequestParam(defaultValue = "10") int limit
    ) {
        int clamped = Math.max(1, Math.min(limit, 10));
        return ResponseEntity.ok(shipmentRepo.findRecentWithStarterMessage(PageRequest.of(0, clamped)));
    }

    @PostMapping("/turn")
    public ResponseEntity<?> handleTurn(@RequestBody TurnRequest request) {
        if (request == null || request.awb() == null || request.awb().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "AWB is required"));
        }
        try {
            return ResponseEntity.ok(orchestrator.handleCustomerTurn(request));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", ex.getMessage() == null ? "Shipment or conversation not found" : ex.getMessage()));
        }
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
