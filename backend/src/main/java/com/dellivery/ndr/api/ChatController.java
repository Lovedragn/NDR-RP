package com.dellivery.ndr.api;

import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.MessageTemplateRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.InboundTurnOrchestrator;
import com.dellivery.ndr.service.InboundTurnOrchestrator.TurnRequest;
import com.dellivery.ndr.service.OpsShipmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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

@Slf4j
@RestController
@RequestMapping("/v1/chat")
@Tag(name = "Chat", description = "Customer NDR chat threads and turn orchestration")
public class ChatController {

    private final InboundTurnOrchestrator orchestrator;
    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final MessageRepository messageRepo;
    private final MessageTemplateRepository templateRepo;
    private final BrandConfigRepository brandRepo;

    public ChatController(
            InboundTurnOrchestrator orchestrator,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo
    ) {
        this(orchestrator, shipmentRepo, conversationRepo, messageRepo, null, null);
    }

    public ChatController(
            InboundTurnOrchestrator orchestrator,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            MessageTemplateRepository templateRepo
    ) {
        this(orchestrator, shipmentRepo, conversationRepo, messageRepo, templateRepo, null);
    }

    @Autowired
    public ChatController(
            InboundTurnOrchestrator orchestrator,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            MessageTemplateRepository templateRepo,
            BrandConfigRepository brandRepo
    ) {
        this.orchestrator = orchestrator;
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.templateRepo = templateRepo;
        this.brandRepo = brandRepo;
    }

    @GetMapping("/threads")
    @Operation(summary = "List recent chat threads")
    public ResponseEntity<List<OpsShipmentService.EnrichedShipment>> listRecentThreads(
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(defaultValue = "NDR_OPEN") String status
    ) {
        int clamped = Math.max(1, Math.min(limit, 10));
        String normalizedStatus = (status == null || status.isBlank()) ? "NDR_OPEN" : status.trim().toUpperCase();
        log.info("[CHAT] GET /v1/chat/threads status={} limit={}", normalizedStatus, clamped);
        return ResponseEntity.ok(
                OpsShipmentService.enrichShipments(
                        shipmentRepo.findRecentWithStarterMessageByStatus(normalizedStatus, PageRequest.of(0, clamped)),
                        brandRepo
                )
        );
    }

    @PostMapping("/turn")
    @Operation(summary = "Process a customer chat turn")
    public ResponseEntity<?> handleTurn(@Valid @RequestBody TurnRequest request) {
        if (request == null || request.awb() == null || request.awb().isBlank()) {
            log.warn("[CHAT] POST /v1/chat/turn rejected: missing AWB");
            return ResponseEntity.badRequest().body(Map.of("error", "AWB is required"));
        }
        log.info("[CHAT] POST /v1/chat/turn awb={} contentType={} hasAddressForm={}",
                request.awb(), request.contentType(), request.addressForm() != null);
        try {
            var response = orchestrator.handleCustomerTurn(request);
            log.info("[CHAT] Turn completed awb={} convId={} status={} route={} aiCalls={} lang={}",
                    response.awb(), response.conversationId(), response.status(),
                    response.route(), response.aiCalls(), response.language());
            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException ex) {
            log.warn("[CHAT] Turn failed awb={}: {}", request.awb(), ex.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", ex.getMessage() == null ? "Shipment or conversation not found" : ex.getMessage()));
        }
    }

    @GetMapping("/{awb}")
    @Operation(summary = "Get chat state for a shipment AWB")
    public ResponseEntity<?> getChatState(@PathVariable String awb) {
        log.info("[CHAT] GET /v1/chat/{}", awb);
        Shipment shipment = shipmentRepo.findByAwb(awb).orElse(null);
        if (shipment == null) {
            log.warn("[CHAT] Shipment not found for awb={}", awb);
            return ResponseEntity.notFound().build();
        }
        Conversation conv = conversationRepo.findFirstByShipmentIdOrderByCreatedAtDesc(shipment.getId()).orElse(null);
        List<Message> messages = conv == null ? List.of()
                : messageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        String activeLang = conv == null ? shipment.getPreferredLanguage() : conv.getLanguage();
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("awb", shipment.getAwb());
        body.put("brandName", shipment.getBrandName());
        body.put("reasonCode", shipment.getReasonCode());
        body.put("attemptNo", shipment.getAttemptNo());
        body.put("optedOut", shipment.isOptedOut());
        body.put("status", conv == null ? "NONE" : conv.getStatus().name());
        body.put("language", activeLang);
        body.put("languageLabel", com.dellivery.ndr.domain.LanguageSupport.label(activeLang));
        body.put("humanTakeover", conv != null && conv.isHumanTakeover());
        body.put("pendingAction", conv == null || conv.getPendingAction() == null ? "" : conv.getPendingAction());
        body.put("messages", OpsShipmentService.enrichMessages(messages, shipment.getAwb(), templateRepo));
        return ResponseEntity.ok(body);
    }
}
