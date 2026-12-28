package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Deep persistence + cache module owning the invariants:
 * - Every saved Message appends to the bounded 12-turn Redis window.
 * - Redacted history reads cache-aside from Redis and hydrate from the last 12 DB messages on miss.
 * - Every RescueOutcome computes AI cost/call rollups consistently from ai_usage_logs.
 */
@Service
public class ConversationLedger {

    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final RescueOutcomeRepository outcomeRepo;
    private final AiUsageLogRepository aiUsageRepo;
    private final RedisScratchpadService redis;

    public ConversationLedger(
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            RedisScratchpadService redis
    ) {
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.outcomeRepo = outcomeRepo;
        this.aiUsageRepo = aiUsageRepo;
        this.redis = redis;
    }

    public Message appendMessage(
            Conversation conv,
            String direction,
            String senderType,
            String contentType,
            String bodyMasked,
            String templateKey,
            String aiModel,
            BigDecimal aiConfidence
    ) {
        return appendMessage(conv, direction, senderType, contentType, bodyMasked, templateKey, aiModel, aiConfidence, Instant.now());
    }

    public Message appendMessage(
            Conversation conv,
            String direction,
            String senderType,
            String contentType,
            String bodyMasked,
            String templateKey,
            String aiModel,
            BigDecimal aiConfidence,
            Instant createdAt
    ) {
        Message msg = new Message();
        msg.setConversationId(conv.getId());
        msg.setAwb(conv.getAwb());
        msg.setDirection(direction);
        msg.setSenderType(senderType);
        msg.setContentType(contentType);
        msg.setBodyMasked(bodyMasked);
        msg.setLanguage(conv.getLanguage());
        msg.setTemplateKey(templateKey);
        msg.setAiModel(aiModel);
        msg.setAiConfidence(aiConfidence);
        msg.setCreatedAt(createdAt == null ? Instant.now() : createdAt);
        messageRepo.save(msg);
        if (redis != null) {
            redis.appendConversationTurn(conv.getAwb(), conv.getId(), senderType, bodyMasked);
        }
        return msg;
    }

    public String recentRedactedHistory(String awb, Long conversationId) {
        if (redis != null) {
            var cached = redis.getRecentConversationTurns(awb, conversationId);
            if (cached.isPresent() && !cached.get().isEmpty()) {
                return String.join("\n", cached.get());
            }
        }
        List<Message> recentDesc = messageRepo.findTop12ByConversationIdOrderByCreatedAtDesc(conversationId);
        if (recentDesc == null || recentDesc.isEmpty()) {
            return "";
        }
        List<String> chronological = new ArrayList<>(recentDesc.size());
        for (int i = recentDesc.size() - 1; i >= 0; i--) {
            Message m = recentDesc.get(i);
            String formatted = RedisScratchpadService.formatConversationTurn(m.getSenderType(), m.getBodyMasked());
            if (!formatted.isEmpty()) {
                chronological.add(formatted);
            }
        }
        if (redis != null && !chronological.isEmpty()) {
            redis.replaceConversationTurns(awb, conversationId, chronological);
        }
        return String.join("\n", chronological);
    }

    public boolean hasRecentTemplate(Long conversationId, String templateKey) {
        if (templateKey == null || templateKey.isBlank()) {
            return false;
        }
        List<Message> recent = messageRepo.findTop12ByConversationIdOrderByCreatedAtDesc(conversationId);
        return recent != null && recent.stream().anyMatch(m -> templateKey.equals(m.getTemplateKey()));
    }

    public ShipmentEvent recordEvent(
            Long shipmentId,
            Long convId,
            String awb,
            String type,
            String source,
            String summary
    ) {
        ShipmentEvent ev = new ShipmentEvent();
        ev.setShipmentId(shipmentId);
        ev.setConversationId(convId);
        ev.setAwb(awb);
        ev.setEventType(type);
        ev.setEventSource(source);
        ev.setSummary(summary);
        ev.setCreatedAt(Instant.now());
        eventRepo.save(ev);
        return ev;
    }

    public RescueOutcome recordOutcome(
            Shipment shipment,
            Conversation conv,
            String outcomeLabel,
            String actionTaken,
            String idempotencyKey
    ) {
        List<AiUsageLog> logs = aiUsageRepo.findByConversationIdOrderByCreatedAtAsc(conv.getId());
        if (logs == null) {
            logs = List.of();
        }
        BigDecimal totalUsd = logs.stream()
                .map(AiUsageLog::getCostUsd)
                .filter(c -> c != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        RescueOutcome outcome = new RescueOutcome();
        outcome.setShipmentId(shipment.getId());
        outcome.setConversationId(conv.getId());
        outcome.setAwb(shipment.getAwb());
        outcome.setBrandCode(shipment.getBrandCode());
        outcome.setReasonCode(shipment.getReasonCode());
        outcome.setLanguage(conv.getLanguage());
        outcome.setOutcome(outcomeLabel);
        outcome.setActionTaken(actionTaken);
        outcome.setIdempotencyKey(idempotencyKey);
        long resSeconds = conv.getCreatedAt() == null ? 0L
                : Math.max(0L, Duration.between(conv.getCreatedAt(), Instant.now()).getSeconds());
        outcome.setResolutionSeconds(resSeconds);
        outcome.setTotalAiCostUsd(totalUsd);
        outcome.setTotalAiCalls(logs.size());
        outcomeRepo.save(outcome);
        return outcome;
    }
}
