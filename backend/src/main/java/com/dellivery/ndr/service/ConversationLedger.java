package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.entity.domain.LanguageSupport;
import com.dellivery.ndr.entity.AiModel;
import com.dellivery.ndr.entity.AiUsageLog;
import com.dellivery.ndr.entity.Conversation;
import com.dellivery.ndr.entity.Message;
import com.dellivery.ndr.entity.MessageTemplate;
import com.dellivery.ndr.entity.RescueOutcome;
import com.dellivery.ndr.entity.Shipment;
import com.dellivery.ndr.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiModelRepository;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.LanguageRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.MessageTemplateRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Deep persistence + cache module owning the invariants:
 * - Every saved Message appends to the bounded 12-turn Redis window.
 * - Redacted history reads cache-aside from Redis and hydrate from the last 12 DB messages on miss.
 * - Every RescueOutcome computes AI cost/call rollups consistently from ai_usage_logs.
 */
@Slf4j
@Service
public class ConversationLedger {

    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final RescueOutcomeRepository outcomeRepo;
    private final AiUsageLogRepository aiUsageRepo;
    private final RedisScratchpadService redis;
    private final AiModelRepository aiModelRepo;
    private final MessageTemplateRepository templateRepo;
    private final LanguageRepository languageRepo;
    private final CodeLookupService codeLookup;
    private final ApplicationEventPublisher eventPublisher;
    private final Map<String, Short> templateIdCache = new ConcurrentHashMap<>();
    private final Set<String> registeredModels = ConcurrentHashMap.newKeySet();

    public ConversationLedger(
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            RedisScratchpadService redis
    ) {
        this(messageRepo, eventRepo, outcomeRepo, aiUsageRepo, redis, null, null, null, null, null);
    }

    public ConversationLedger(
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            RedisScratchpadService redis,
            AiModelRepository aiModelRepo,
            MessageTemplateRepository templateRepo
    ) {
        this(messageRepo, eventRepo, outcomeRepo, aiUsageRepo, redis, aiModelRepo, templateRepo, null, null, null);
    }

    public ConversationLedger(
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            RedisScratchpadService redis,
            AiModelRepository aiModelRepo,
            MessageTemplateRepository templateRepo,
            LanguageRepository languageRepo,
            CodeLookupService codeLookup
    ) {
        this(messageRepo, eventRepo, outcomeRepo, aiUsageRepo, redis, aiModelRepo, templateRepo, languageRepo, codeLookup, null);
    }

    @Autowired
    public ConversationLedger(
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            RedisScratchpadService redis,
            AiModelRepository aiModelRepo,
            MessageTemplateRepository templateRepo,
            LanguageRepository languageRepo,
            CodeLookupService codeLookup,
            ApplicationEventPublisher eventPublisher
    ) {
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.outcomeRepo = outcomeRepo;
        this.aiUsageRepo = aiUsageRepo;
        this.redis = redis;
        this.aiModelRepo = aiModelRepo;
        this.templateRepo = templateRepo;
        this.languageRepo = languageRepo;
        this.codeLookup = codeLookup;
        this.eventPublisher = eventPublisher;
    }

    private void ensureLanguageExists(String code) {
        if (languageRepo != null) {
            languageRepo.ensureLanguage(code, LanguageSupport.label(code));
        }
    }

    private Short resolveTemplateId(String templateKey) {
        if (templateRepo == null || templateKey == null || templateKey.isBlank()) {
            return null;
        }
        return templateIdCache.computeIfAbsent(templateKey, key ->
                templateRepo.findByTemplateKey(key)
                        .orElseGet(() -> templateRepo.save(new MessageTemplate(key)))
                        .getId()
        );
    }

    private String ensureModel(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            return null;
        }
        String trimmed = modelName.trim();
        if (aiModelRepo != null && registeredModels.add(trimmed)) {
            if (!aiModelRepo.existsById(trimmed)) {
                aiModelRepo.save(new AiModel(trimmed));
            }
        }
        return trimmed;
    }

    public Message appendMessage(
            Conversation conv,
            String awb,
            String direction,
            String senderType,
            String contentType,
            String bodyMasked,
            String templateKey,
            String aiModel,
            BigDecimal aiConfidence
    ) {
        return appendMessage(conv, awb, direction, senderType, contentType, bodyMasked, templateKey, aiModel, aiConfidence, Instant.now());
    }

    public Message appendMessage(
            Conversation conv,
            String awb,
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
        msg.setDirection(direction);
        msg.setSenderType(senderType);
        msg.setContentType(contentType);
        msg.setBodyMasked(bodyMasked);
        ensureLanguageExists(conv.getLanguage());
        msg.setLanguage(conv.getLanguage());
        msg.setTemplateId(resolveTemplateId(templateKey));
        msg.setModelName(ensureModel(aiModel));
        msg.setAiConfidence(aiConfidence);
        msg.setCreatedAt(createdAt == null ? Instant.now() : createdAt);
        messageRepo.save(msg);
        if (redis != null && awb != null && !awb.isBlank()) {
            redis.appendConversationTurn(awb, conv.getId(), senderType, bodyMasked);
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
        Short tplId = templateRepo == null ? null : templateRepo.findByTemplateKey(templateKey).map(MessageTemplate::getId).orElse(null);
        if (tplId == null) {
            return false;
        }
        List<Message> recent = messageRepo.findTop12ByConversationIdOrderByCreatedAtDesc(conversationId);
        return recent != null && recent.stream().anyMatch(m -> tplId.equals(m.getTemplateId()));
    }

    public ShipmentEvent recordEvent(
            Long shipmentId,
            Long convId,
            String awb,
            String type,
            String source,
            String summary
    ) {
        if (codeLookup != null) {
            codeLookup.ensureEventType(type);
        }
        ShipmentEvent ev = new ShipmentEvent();
        ev.setShipmentId(shipmentId);
        ev.setConversationId(convId);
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
        if (codeLookup != null) {
            codeLookup.ensureBrandName(shipment.getBrandName());
            codeLookup.ensureNdrReason(shipment.getReasonCode());
            codeLookup.ensureOutcomeType(outcomeLabel);
            codeLookup.ensureActionType(actionTaken);
        }
        RescueOutcome outcome = new RescueOutcome();
        outcome.setShipmentId(shipment.getId());
        outcome.setConversationId(conv.getId());
        outcome.setBrandName(shipment.getBrandName());
        outcome.setReasonCode(shipment.getReasonCode());
        ensureLanguageExists(conv.getLanguage());
        outcome.setLanguage(conv.getLanguage());
        outcome.setOutcome(outcomeLabel);
        outcome.setActionTaken(actionTaken);
        outcome.setIdempotencyKey(idempotencyKey);
        long resSeconds = conv.getCreatedAt() == null ? 0L
                : Math.max(0L, Duration.between(conv.getCreatedAt(), Instant.now()).getSeconds());
        outcome.setResolutionSeconds(resSeconds);
        outcomeRepo.save(outcome);
        if (eventPublisher != null) {
            try {
                eventPublisher.publishEvent(new AnalyticsDirtyEvent(AnalyticsDirtyEvent.Reason.OUTCOME_RECORDED));
            } catch (Exception ex) {
                log.warn("[ANALYTICS] Non-blocking analytics dirty notification failed: {}", ex.getMessage());
            }
        }
        return outcome;
    }
}
