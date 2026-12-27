package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.LanguageSupport;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.safety.TemplateCatalogService;
import com.dellivery.ndr.tms.TmsClient;
import com.dellivery.ndr.tms.TmsModels.RtoRequest;
import com.dellivery.ndr.tms.TmsModels.TmsActionResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
public class NdrIngestionService {

    private static final Logger log = LoggerFactory.getLogger(NdrIngestionService.class);

    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final RescueOutcomeRepository outcomeRepo;
    private final BrandConfigRepository brandRepo;
    private final RedisScratchpadService redis;
    private final PiiProtectionService pii;
    private final TemplateCatalogService templates;
    private final TmsClient tmsClient;
    private final AppProperties props;

    public NdrIngestionService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            BrandConfigRepository brandRepo,
            RedisScratchpadService redis,
            PiiProtectionService pii,
            TemplateCatalogService templates,
            TmsClient tmsClient,
            AppProperties props
    ) {
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.outcomeRepo = outcomeRepo;
        this.brandRepo = brandRepo;
        this.redis = redis;
        this.pii = pii;
        this.templates = templates;
        this.tmsClient = tmsClient;
        this.props = props;
    }

    @Transactional
    public IngestionResult ingestNdrCreated(NdrWebhookPayload payload) {
        String awb = payload.awb().trim();
        String eventId = (payload.eventId() == null || payload.eventId().isBlank())
                ? "ndr-" + awb + "-a" + (payload.attemptNo() == null ? 1 : payload.attemptNo())
                : payload.eventId().trim();
        log.info("[INGEST] Triggered ingestNdrCreated awb={} eventId={} brand={} attempt={} reason={} lang={}",
                awb, eventId, payload.brandCode(), payload.attemptNo(), payload.reasonCode(), payload.preferredLanguage());

        // Redis dedup lock + DB check
        if (!redis.acquireDedupLock(awb, eventId)) {
            Optional<Conversation> latest = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb);
            log.info("[INGEST] Deduplicated by Redis lock awb={} eventId={}", awb, eventId);
            return new IngestionResult(true, awb, latest.map(Conversation::getId).orElse(null),
                    "DEDUPLICATED", "Duplicate NDR event ignored by dedup lock.");
        }

        Optional<Shipment> existingOpt = shipmentRepo.findByAwb(awb);
        if (existingOpt.isPresent() && eventId.equals(existingOpt.get().getLastNdrEventId())) {
            Optional<Conversation> latest = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb);
            log.info("[INGEST] Deduplicated by DB check awb={} eventId={}", awb, eventId);
            return new IngestionResult(true, awb, latest.map(Conversation::getId).orElse(null),
                    "DEDUPLICATED", "Duplicate NDR event ignored by DB check.");
        }

        String brandCode = resolveBrandCode(payload.brandCode());
        BrandConfig brand = brandRepo.findById(brandCode)
                .orElseGet(() -> brandRepo.findById("DEFAULT")
                        .orElse(new BrandConfig("DEFAULT", "Dellivery Partner Brand", "en", "Delivery Support")));
        String preferredLang = LanguageSupport.normalize(payload.preferredLanguage());
        int attemptNo = payload.attemptNo() == null ? 1 : payload.attemptNo();

        Shipment shipment = existingOpt.orElseGet(Shipment::new);
        shipment.setAwb(awb);
        shipment.setBrandCode(brand.getBrandCode());
        shipment.setBrandName(payload.brandName() != null && !payload.brandName().isBlank()
                ? payload.brandName() : brand.getBrandName());
        if (payload.customerName() != null) shipment.setCustomerName(payload.customerName());
        if (payload.customerPhone() != null) {
            shipment.setCustomerPhoneHash(pii.hashPhone(payload.customerPhone()));
            shipment.setCustomerPhoneMasked(pii.maskPhone(payload.customerPhone()));
        }
        shipment.setPreferredLanguage(preferredLang);
        shipment.setPaymentMode(payload.paymentMode() == null ? "COD" : payload.paymentMode().toUpperCase(Locale.ROOT));
        shipment.setCodAmount(payload.codAmount() == null ? BigDecimal.ZERO : payload.codAmount());
        shipment.setAttemptNo(attemptNo);
        String rawReason = payload.reasonCode();
        NdrReasonCode canonicalReason = NdrReasonCode.fromRaw(rawReason);
        shipment.setReasonCode(canonicalReason.name());
        shipment.setCourierRemark(payload.courierRemark());
        shipment.setPincode(payload.pincode());
        shipment.setCity(payload.city());
        shipment.setState(payload.state());
        shipment.setLastNdrEventId(eventId);
        shipment.setStatus("NDR_OPEN");
        shipment.setUpdatedAt(Instant.now());
        shipment = shipmentRepo.save(shipment);

        // Always open a new conversation linked to the same Shipment on later NDR attempt
        Conversation conv = new Conversation();
        conv.setShipmentId(shipment.getId());
        conv.setAwb(awb);
        conv.setAttemptNo(attemptNo);
        conv.setLanguage(preferredLang);
        conv.setStatus(ConversationStatus.CREATED);
        conv.setCreatedAt(Instant.now());
        conv.setUpdatedAt(conv.getCreatedAt());
        conv = conversationRepo.save(conv);

        String ndrSummary = "NDR received (attempt " + attemptNo + ", reason=" + shipment.getReasonCode();
        if (NdrReasonCode.needsRawAudit(rawReason)) {
            String rawLabel = (rawReason == null || rawReason.isBlank()) ? "<missing>" : rawReason.trim();
            ndrSummary += ", raw_reason=" + rawLabel;
        }
        ndrSummary += ")";
        recordEvent(shipment.getId(), conv.getId(), awb, "NDR_CREATED", "WEBHOOK", ndrSummary);

        // Deterministic max-attempts auto-RTO (attempt_no > 5, 0 AI calls)
        if (attemptNo > props.getNdr().getMaxAttempts()) {
            String key = "AUTO-RTO-MAX-ATTEMPTS-" + awb;
            TmsActionResult rtoResult = tmsClient.triggerRto(awb,
                    new RtoRequest("MAX_ATTEMPTS_EXCEEDED", "Auto RTO after attempt " + attemptNo), key);
            conv.setStatus(ConversationStatus.RESOLVED);
            conv.setResolvedAt(Instant.now());
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);

            shipment.setStatus("RTO_INITIATED");
            shipment.setUpdatedAt(Instant.now());
            shipmentRepo.save(shipment);

            RescueOutcome outcome = new RescueOutcome();
            outcome.setShipmentId(shipment.getId());
            outcome.setConversationId(conv.getId());
            outcome.setAwb(awb);
            outcome.setBrandCode(shipment.getBrandCode());
            outcome.setReasonCode(shipment.getReasonCode());
            outcome.setLanguage(preferredLang);
            outcome.setOutcome("RTO_AUTO_MAX_ATTEMPTS");
            outcome.setActionTaken("RTO");
            outcome.setIdempotencyKey(key);
            outcome.setResolutionSeconds(0L);
            outcome.setTotalAiCostUsd(BigDecimal.ZERO);
            outcome.setTotalAiCalls(0);
            outcomeRepo.save(outcome);

            recordEvent(shipment.getId(), conv.getId(), awb, "AUTO_RTO_MAX_ATTEMPTS", "POLICY_GATE",
                    "Auto-RTO executed (key=" + key + ", success=" + rtoResult.success() + ", zero AI calls)");

            // Zero outbound messages if already opted out
            if (!shipment.isOptedOut()) {
                saveOutboundMessage(conv, "TPL_AUTO_RTO",
                        "Your shipment (" + awb + ") has exceeded maximum delivery attempts and is being returned to origin (RTO).");
            }
            log.info("[INGEST] Auto-RTO completed awb={} convId={} key={} tmsSuccess={}",
                    awb, conv.getId(), key, rtoResult.success());
            return new IngestionResult(false, awb, conv.getId(), "RTO_AUTO_MAX_ATTEMPTS",
                    "Auto-RTO executed deterministically with key " + key);
        }

        // If already opted out, do not send starter outreach
        if (shipment.isOptedOut()) {
            conv.setStatus(ConversationStatus.OPTED_OUT);
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);
            recordEvent(shipment.getId(), conv.getId(), awb, "OUTREACH_BLOCKED_OPT_OUT", "POLICY_GATE",
                    "Starter outreach blocked because shipment is already opted out.");
            log.info("[INGEST] Starter outreach blocked (opted out) awb={} convId={}", awb, conv.getId());
            return new IngestionResult(false, awb, conv.getId(), "OPTED_OUT",
                    "Shipment already opted out; zero outbound messages sent.");
        }

        String tplKey = templates.starterTemplateKey(shipment.getReasonCode(), shipment.getCourierRemark());
        String starterText = templates.renderStarter(tplKey, shipment.getBrandName(), awb, preferredLang);
        saveOutboundMessage(conv, tplKey, starterText);
        conv.setStatus(ConversationStatus.WAITING_FOR_CUSTOMER);
        conv.setLastOutboundAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);
        log.info("[INGEST] Starter outreach sent awb={} convId={} tplKey={} lang={}",
                awb, conv.getId(), tplKey, preferredLang);
        return new IngestionResult(false, awb, conv.getId(), "WAITING_FOR_CUSTOMER", starterText);
    }

    private void saveOutboundMessage(Conversation conv, String tplKey, String body) {
        Message msg = new Message();
        msg.setConversationId(conv.getId());
        msg.setAwb(conv.getAwb());
        msg.setDirection("OUTBOUND");
        msg.setSenderType("BOT");
        msg.setContentType("TEXT");
        msg.setBodyMasked(body);
        msg.setLanguage(conv.getLanguage());
        msg.setTemplateKey(tplKey);
        msg.setCreatedAt(Instant.now());
        messageRepo.save(msg);
        redis.appendConversationTurn(conv.getAwb(), conv.getId(), "BOT", body);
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

    private String resolveBrandCode(String raw) {
        if (raw == null || raw.isBlank()) return "DEFAULT";
        String candidate = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        return brandRepo.existsById(candidate) ? candidate : "DEFAULT";
    }

    public record NdrWebhookPayload(
            String eventId,
            String awb,
            String brandCode,
            String brandName,
            String customerName,
            String customerPhone,
            String preferredLanguage,
            String paymentMode,
            BigDecimal codAmount,
            Integer attemptNo,
            String reasonCode,
            String courierRemark,
            String pincode,
            String city,
            String state
    ) {}

    public record IngestionResult(
            boolean deduplicated,
            String awb,
            Long conversationId,
            String status,
            String message
    ) {}
}
