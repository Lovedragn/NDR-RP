package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.TemplateCatalogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Deterministic SLA timer: 1 reminder after reminderDelayMinutes (4h prod),
 * then ESCALATED after escalationDelayMinutes (12h prod). Zero AI calls.
 * Respects OPTED_OUT and humanTakeover pause.
 */
@Service
public class SlaReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(SlaReminderScheduler.class);

    private final ConversationRepository conversationRepo;
    private final ShipmentRepository shipmentRepo;
    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final TemplateCatalogService templates;
    private final AppProperties props;
    private final RedisScratchpadService redis;

    public SlaReminderScheduler(
            ConversationRepository conversationRepo,
            ShipmentRepository shipmentRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            TemplateCatalogService templates,
            AppProperties props
    ) {
        this(conversationRepo, shipmentRepo, messageRepo, eventRepo, templates, props, null);
    }

    @Autowired
    public SlaReminderScheduler(
            ConversationRepository conversationRepo,
            ShipmentRepository shipmentRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            TemplateCatalogService templates,
            AppProperties props,
            RedisScratchpadService redis
    ) {
        this.conversationRepo = conversationRepo;
        this.shipmentRepo = shipmentRepo;
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.templates = templates;
        this.props = props;
        this.redis = redis;
    }

    @Scheduled(fixedDelayString = "${app.ndr.sla.scan-interval-ms:30000}")
    public void scheduledTick() {
        if (!props.getNdr().getSla().isSchedulerEnabled()) {
            return;
        }
        int transitions = evaluateAll(Instant.now());
        if (transitions > 0) {
            log.info("[SLA] Scheduled tick completed with {} transition(s)", transitions);
        } else {
            log.debug("[SLA] Scheduled tick completed with 0 transitions");
        }
    }

    @Transactional
    public int evaluateAll(Instant now) {
        int reminderMin = props.getNdr().getSla().getReminderDelayMinutes();
        int escalationMin = props.getNdr().getSla().getEscalationDelayMinutes();
        List<Conversation> active = conversationRepo.findByStatusIn(List.of(
                ConversationStatus.WAITING_FOR_CUSTOMER,
                ConversationStatus.COLLECTING_DETAILS,
                ConversationStatus.WAITING_FOR_CONFIRMATION
        ));

        int transitions = 0;
        for (Conversation conv : active) {
            if (conv.isHumanTakeover()) {
                continue;
            }
            Shipment shipment = shipmentRepo.findById(conv.getShipmentId()).orElse(null);
            if (shipment == null || shipment.isOptedOut()) {
                continue;
            }
            if (!conv.isSlaReminderSent()) {
                Instant baseline = conv.getLastOutboundAt() != null ? conv.getLastOutboundAt() : conv.getCreatedAt();
                if (Duration.between(baseline, now).toMinutes() >= reminderMin) {
                    sendReminder(shipment, conv, now);
                    transitions++;
                }
            } else {
                Instant sentAt = conv.getSlaReminderSentAt() != null ? conv.getSlaReminderSentAt() : conv.getUpdatedAt();
                if (Duration.between(sentAt, now).toMinutes() >= escalationMin) {
                    escalateTimeout(shipment, conv, now);
                    transitions++;
                }
            }
        }
        return transitions;
    }

    @Transactional
    public void stepConversationSlaForDemo(Long conversationId) {
        log.info("[SLA] Manual demo SLA step triggered for convId={}", conversationId);
        Conversation conv = conversationRepo.findById(conversationId)
                .orElseThrow(() -> new IllegalArgumentException("Conversation not found: " + conversationId));
        if (conv.isHumanTakeover() || conv.getStatus() == ConversationStatus.OPTED_OUT
                || conv.getStatus() == ConversationStatus.RESOLVED || conv.getStatus() == ConversationStatus.ESCALATED) {
            return;
        }
        Shipment shipment = shipmentRepo.findById(conv.getShipmentId())
                .orElseThrow(() -> new IllegalArgumentException("Shipment not found"));
        if (shipment.isOptedOut()) {
            return;
        }
        if (!conv.isSlaReminderSent()) {
            sendReminder(shipment, conv, Instant.now());
        } else {
            escalateTimeout(shipment, conv, Instant.now());
        }
    }

    private void sendReminder(Shipment shipment, Conversation conv, Instant now) {
        String text = templates.slaReminder(shipment.getBrandName(), shipment.getAwb(), conv.getLanguage());
        Message msg = new Message();
        msg.setConversationId(conv.getId());
        msg.setAwb(conv.getAwb());
        msg.setDirection("OUTBOUND");
        msg.setSenderType("BOT");
        msg.setContentType("TEXT");
        msg.setBodyMasked(text);
        msg.setLanguage(conv.getLanguage());
        msg.setTemplateKey("TPL_SLA_REMINDER");
        msg.setCreatedAt(now);
        messageRepo.save(msg);
        if (redis != null) {
            redis.appendConversationTurn(conv.getAwb(), conv.getId(), "BOT", text);
        }

        conv.setSlaReminderSent(true);
        conv.setSlaReminderSentAt(now);
        conv.setLastOutboundAt(now);
        conv.setUpdatedAt(now);
        conversationRepo.save(conv);

        recordEvent(shipment.getId(), conv.getId(), conv.getAwb(), "SLA_REMINDER_SENT", "SLA_SCHEDULER",
                "Single SLA reminder sent (0 AI calls).");
        log.info("[SLA] Reminder sent awb={} convId={} lang={}", conv.getAwb(), conv.getId(), conv.getLanguage());
    }

    private void escalateTimeout(Shipment shipment, Conversation conv, Instant now) {
        conv.setStatus(ConversationStatus.ESCALATED);
        conv.setEscalationReason("SLA_NO_RESPONSE_TIMEOUT");
        conv.setUpdatedAt(now);
        conversationRepo.save(conv);

        shipment.setStatus("ESCALATED");
        shipment.setUpdatedAt(now);
        shipmentRepo.save(shipment);

        recordEvent(shipment.getId(), conv.getId(), conv.getAwb(), "SLA_TIMEOUT_ESCALATED", "SLA_SCHEDULER",
                "Escalated after second SLA wait with no customer response (0 AI calls).");
        log.info("[SLA] Escalated timeout awb={} convId={}", conv.getAwb(), conv.getId());
    }

    private void recordEvent(Long shipmentId, Long convId, String awb, String type, String source, String summary) {
        ShipmentEvent ev = new ShipmentEvent();
        ev.setShipmentId(shipmentId);
        ev.setConversationId(convId);
        ev.setAwb(awb);
        ev.setEventType(type);
        ev.setEventSource(source);
        ev.setSummary(summary);
        ev.setCreatedAt(Instant.now());
        eventRepo.save(ev);
    }
}
