package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.domain.ConversationStatus;
import com.dellivery.ndr.entity.BrandConfig;
import com.dellivery.ndr.entity.Conversation;
import com.dellivery.ndr.entity.Shipment;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.service.safety.TemplateCatalogService;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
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
@Slf4j
@Service
public class SlaReminderScheduler {

    private final ConversationRepository conversationRepo;
    private final ShipmentRepository shipmentRepo;
    private final ConversationLedger ledger;
    private final TemplateCatalogService templates;
    private final AppProperties props;
    private final BrandConfigRepository brandRepo;
    private final CodeLookupService codeLookup;
    private final ApplicationEventPublisher eventPublisher;

    public SlaReminderScheduler(
            ConversationRepository conversationRepo,
            ShipmentRepository shipmentRepo,
            ConversationLedger ledger,
            TemplateCatalogService templates,
            AppProperties props
    ) {
        this(conversationRepo, shipmentRepo, ledger, templates, props, null, null, null);
    }

    public SlaReminderScheduler(
            ConversationRepository conversationRepo,
            ShipmentRepository shipmentRepo,
            ConversationLedger ledger,
            TemplateCatalogService templates,
            AppProperties props,
            BrandConfigRepository brandRepo,
            CodeLookupService codeLookup
    ) {
        this(conversationRepo, shipmentRepo, ledger, templates, props, brandRepo, codeLookup, null);
    }

    @Autowired
    public SlaReminderScheduler(
            ConversationRepository conversationRepo,
            ShipmentRepository shipmentRepo,
            ConversationLedger ledger,
            TemplateCatalogService templates,
            AppProperties props,
            BrandConfigRepository brandRepo,
            CodeLookupService codeLookup,
            ApplicationEventPublisher eventPublisher
    ) {
        this.conversationRepo = conversationRepo;
        this.shipmentRepo = shipmentRepo;
        this.ledger = ledger;
        this.templates = templates;
        this.props = props;
        this.brandRepo = brandRepo;
        this.codeLookup = codeLookup;
        this.eventPublisher = eventPublisher;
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
        String brandName = shipment.getBrandName();
        String text = templates.slaReminder(brandName, shipment.getAwb(), conv.getLanguage());
        ledger.appendMessage(conv, shipment.getAwb(), "OUTBOUND", "BOT", "TEXT", text, "TPL_SLA_REMINDER", null, null, now);

        conv.setSlaReminderSent(true);
        conv.setSlaReminderSentAt(now);
        conv.setLastOutboundAt(now);
        conv.setUpdatedAt(now);
        conversationRepo.save(conv);

        ledger.recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "SLA_REMINDER_SENT", "SLA_SCHEDULER",
                "Single SLA reminder sent (0 AI calls).");
        log.info("[SLA] Reminder sent awb={} convId={} lang={}", shipment.getAwb(), conv.getId(), conv.getLanguage());
    }

    private void escalateTimeout(Shipment shipment, Conversation conv, Instant now) {
        conv.setStatus(ConversationStatus.ESCALATED);
        if (codeLookup != null) {
            codeLookup.ensureEscalationReason("SLA_NO_RESPONSE_TIMEOUT");
        }
        conv.setEscalationReason("SLA_NO_RESPONSE_TIMEOUT");
        conv.setUpdatedAt(now);
        conversationRepo.save(conv);

        shipment.setStatus("ESCALATED");
        shipment.setUpdatedAt(now);
        shipmentRepo.save(shipment);
        if (eventPublisher != null) {
            try {
                eventPublisher.publishEvent(new AnalyticsDirtyEvent(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED));
            } catch (Exception ex) {
                log.warn("[ANALYTICS] Non-blocking analytics dirty notification failed: {}", ex.getMessage());
            }
        }

        ledger.recordEvent(shipment.getId(), conv.getId(), shipment.getAwb(), "SLA_TIMEOUT_ESCALATED", "SLA_SCHEDULER",
                "Escalated after second SLA wait with no customer response (0 AI calls).");
        log.info("[SLA] Escalated timeout awb={} convId={}", shipment.getAwb(), conv.getId());
    }
}
