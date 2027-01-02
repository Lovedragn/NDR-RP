package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.domain.ConversationStatus;
import com.dellivery.ndr.entity.domain.LanguageSupport;
import com.dellivery.ndr.entity.domain.NdrReasonCode;
import com.dellivery.ndr.entity.BrandConfig;
import com.dellivery.ndr.entity.City;
import com.dellivery.ndr.entity.Conversation;
import com.dellivery.ndr.entity.NdrReason;
import com.dellivery.ndr.entity.Shipment;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.CityRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.LanguageRepository;
import com.dellivery.ndr.repository.NdrReasonRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import com.dellivery.ndr.service.safety.PiiProtectionService;
import com.dellivery.ndr.service.safety.TemplateCatalogService;
import com.dellivery.ndr.service.tms.TmsClient;
import com.dellivery.ndr.service.tms.TmsModels.RtoRequest;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Slf4j
@Service
public class NdrIngestionService {

    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final BrandConfigRepository brandRepo;
    private final ConversationLedger ledger;
    private final RedisScratchpadService redis;
    private final PiiProtectionService pii;
    private final TemplateCatalogService templates;
    private final TmsClient tmsClient;
    private final AppProperties props;
    private final CityRepository cityRepo;
    private final NdrReasonRepository reasonRepo;
    private final LanguageRepository languageRepo;
    private final ApplicationEventPublisher eventPublisher;

    public NdrIngestionService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            BrandConfigRepository brandRepo,
            ConversationLedger ledger,
            RedisScratchpadService redis,
            PiiProtectionService pii,
            TemplateCatalogService templates,
            TmsClient tmsClient,
            AppProperties props
    ) {
        this(shipmentRepo, conversationRepo, brandRepo, ledger, redis, pii, templates, tmsClient, props, null, null, null, null);
    }

    public NdrIngestionService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            BrandConfigRepository brandRepo,
            ConversationLedger ledger,
            RedisScratchpadService redis,
            PiiProtectionService pii,
            TemplateCatalogService templates,
            TmsClient tmsClient,
            AppProperties props,
            CityRepository cityRepo,
            NdrReasonRepository reasonRepo
    ) {
        this(shipmentRepo, conversationRepo, brandRepo, ledger, redis, pii, templates, tmsClient, props, cityRepo, reasonRepo, null, null);
    }

    public NdrIngestionService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            BrandConfigRepository brandRepo,
            ConversationLedger ledger,
            RedisScratchpadService redis,
            PiiProtectionService pii,
            TemplateCatalogService templates,
            TmsClient tmsClient,
            AppProperties props,
            CityRepository cityRepo,
            NdrReasonRepository reasonRepo,
            LanguageRepository languageRepo
    ) {
        this(shipmentRepo, conversationRepo, brandRepo, ledger, redis, pii, templates, tmsClient, props, cityRepo, reasonRepo, languageRepo, null);
    }

    @Autowired
    public NdrIngestionService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            BrandConfigRepository brandRepo,
            ConversationLedger ledger,
            RedisScratchpadService redis,
            PiiProtectionService pii,
            TemplateCatalogService templates,
            TmsClient tmsClient,
            AppProperties props,
            CityRepository cityRepo,
            NdrReasonRepository reasonRepo,
            LanguageRepository languageRepo,
            ApplicationEventPublisher eventPublisher
    ) {
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.brandRepo = brandRepo;
        this.ledger = ledger;
        this.redis = redis;
        this.pii = pii;
        this.templates = templates;
        this.tmsClient = tmsClient;
        this.props = props;
        this.cityRepo = cityRepo;
        this.reasonRepo = reasonRepo;
        this.languageRepo = languageRepo;
        this.eventPublisher = eventPublisher;
    }

    private String ensureCity(String cityName) {
        if (cityName == null || cityName.isBlank()) {
            return null;
        }
        String trimmed = cityName.trim();
        if (cityRepo != null && !cityRepo.existsById(trimmed)) {
            cityRepo.save(new City(trimmed));
        }
        return trimmed;
    }

    private void ensureReasonExists(NdrReasonCode code) {
        if (reasonRepo != null && !reasonRepo.existsById(code.name())) {
            reasonRepo.save(new NdrReason(code.name(), code.name().replace('_', ' ')));
        }
    }

    private void ensureLanguageExists(String code) {
        if (languageRepo != null) {
            languageRepo.ensureLanguage(code, LanguageSupport.label(code));
        }
    }

    @Transactional
    public IngestionResult ingestNdrCreated(NdrWebhookPayload payload) {
        String awb = payload.awb().trim();
        String eventId = (payload.eventId() == null || payload.eventId().isBlank())
                ? "ndr-" + awb + "-a" + (payload.attemptNo() == null ? 1 : payload.attemptNo())
                : payload.eventId().trim();
        log.info("[INGEST] Triggered ingestNdrCreated awb={} eventId={} brand={} attempt={} reason={} lang={}",
                awb, eventId, payload.brandName(), payload.attemptNo(), payload.reasonCode(), payload.preferredLanguage());

        // Redis dedup lock + DB check
        if (!redis.acquireDedupLock(awb, eventId)) {
            Optional<Conversation> latest = shipmentRepo.findByAwb(awb)
                    .flatMap(s -> conversationRepo.findFirstByShipmentIdOrderByCreatedAtDesc(s.getId()));
            log.info("[INGEST] Deduplicated by Redis lock awb={} eventId={}", awb, eventId);
            return new IngestionResult(true, awb, latest.map(Conversation::getId).orElse(null),
                    "DEDUPLICATED", "Duplicate NDR event ignored by dedup lock.");
        }

        Optional<Shipment> existingOpt = shipmentRepo.findByAwb(awb);
        if (existingOpt.isPresent() && eventId.equals(existingOpt.get().getLastNdrEventId())) {
            Optional<Conversation> latest = conversationRepo.findFirstByShipmentIdOrderByCreatedAtDesc(existingOpt.get().getId());
            log.info("[INGEST] Deduplicated by DB check awb={} eventId={}", awb, eventId);
            return new IngestionResult(true, awb, latest.map(Conversation::getId).orElse(null),
                    "DEDUPLICATED", "Duplicate NDR event ignored by DB check.");
        }

        BrandConfig brand = ensureBrandConfig(payload.brandName());
        String preferredLang = LanguageSupport.normalize(payload.preferredLanguage());
        ensureLanguageExists(preferredLang);
        int attemptNo = payload.attemptNo() == null ? 1 : payload.attemptNo();

        Shipment shipment = existingOpt.orElseGet(Shipment::new);
        boolean alreadyOptedOut = shipment.isOptedOut();
        shipment.setAwb(awb);
        shipment.setBrandName(brand.getBrandName());
        if (payload.customerName() != null) shipment.setCustomerName(payload.customerName());
        if (payload.customerPhone() != null) {
            shipment.setCustomerPhoneMasked(pii.maskPhone(payload.customerPhone()));
        }
        shipment.setPreferredLanguage(preferredLang);
        shipment.setPaymentMode(payload.paymentMode() == null ? "COD" : payload.paymentMode().toUpperCase(Locale.ROOT));
        shipment.setCodAmount(payload.codAmount() == null ? BigDecimal.ZERO : payload.codAmount());
        shipment.setAttemptNo(attemptNo);
        String rawReason = payload.reasonCode();
        NdrReasonCode canonicalReason = NdrReasonCode.fromRaw(rawReason);
        ensureReasonExists(canonicalReason);
        shipment.setReasonCode(canonicalReason.name());
        shipment.setCourierRemark(payload.courierRemark());
        shipment.setPincode(payload.pincode());
        shipment.setCity(ensureCity(payload.city()));
        shipment.setLastNdrEventId(eventId);
        if (!alreadyOptedOut) {
            shipment.setStatus("NDR_OPEN");
        }
        shipment.setUpdatedAt(Instant.now());
        shipment = shipmentRepo.save(shipment);
        notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason.NDR_INGESTED);

        // Always open a new conversation linked to the same Shipment on later NDR attempt
        Conversation conv = new Conversation();
        conv.setShipmentId(shipment.getId());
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
        ledger.recordEvent(shipment.getId(), conv.getId(), awb, "NDR_CREATED", "WEBHOOK", ndrSummary);

        // Deterministic max-attempts auto-RTO (attempt_no > 5, 0 AI calls)
        if (attemptNo > props.getNdr().getMaxAttempts()) {
            String key = "AUTO-RTO-MAX-ATTEMPTS-" + awb;
            TmsActionResult rtoResult = tmsClient.triggerRto(awb,
                    new RtoRequest("MAX_ATTEMPTS_EXCEEDED", "Auto RTO after attempt " + attemptNo), key);
            conv.setStatus(ConversationStatus.RESOLVED);
            conv.setResolvedAt(Instant.now());
            conv.setUpdatedAt(Instant.now());
            conversationRepo.save(conv);

            if (!alreadyOptedOut) {
                shipment.setStatus("RTO_INITIATED");
            }
            shipment.setUpdatedAt(Instant.now());
            shipmentRepo.save(shipment);
            notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason.SHIPMENT_STATUS_UPDATED);

            ledger.recordOutcome(shipment, conv, "RTO_AUTO_MAX_ATTEMPTS", "RTO", key);

            ledger.recordEvent(shipment.getId(), conv.getId(), awb, "AUTO_RTO_MAX_ATTEMPTS", "POLICY_GATE",
                    "Auto-RTO executed (key=" + key + ", success=" + rtoResult.success() + ", zero AI calls)");

            // Zero outbound messages if already opted out
            if (!alreadyOptedOut) {
                saveOutboundMessage(conv, awb, "TPL_AUTO_RTO",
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
            ledger.recordEvent(shipment.getId(), conv.getId(), awb, "OUTREACH_BLOCKED_OPT_OUT", "POLICY_GATE",
                    "Starter outreach blocked because shipment is already opted out.");
            log.info("[INGEST] Starter outreach blocked (opted out) awb={} convId={}", awb, conv.getId());
            return new IngestionResult(false, awb, conv.getId(), "OPTED_OUT",
                    "Shipment already opted out; zero outbound messages sent.");
        }

        String tplKey = templates.starterTemplateKey(shipment.getReasonCode(), shipment.getCourierRemark());
        String starterText = templates.renderStarter(tplKey, brand.getBrandName(), awb, preferredLang);
        saveOutboundMessage(conv, awb, tplKey, starterText);
        conv.setStatus(ConversationStatus.WAITING_FOR_CUSTOMER);
        conv.setLastOutboundAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);
        log.info("[INGEST] Starter outreach sent awb={} convId={} tplKey={} lang={}",
                awb, conv.getId(), tplKey, preferredLang);
        return new IngestionResult(false, awb, conv.getId(), "WAITING_FOR_CUSTOMER", starterText);
    }

    private void saveOutboundMessage(Conversation conv, String awb, String tplKey, String body) {
        ledger.appendMessage(conv, awb, "OUTBOUND", "BOT", "TEXT", body, tplKey, null, null);
    }

    private void notifyAnalyticsDirty(AnalyticsDirtyEvent.Reason reason) {
        if (eventPublisher == null) {
            return;
        }
        try {
            eventPublisher.publishEvent(new AnalyticsDirtyEvent(reason));
        } catch (Exception ex) {
            log.warn("[ANALYTICS] Non-blocking analytics dirty notification failed for reason={}: {}", reason, ex.getMessage());
        }
    }

    private BrandConfig ensureBrandConfig(String rawBrandName) {
        String brandName = normalizeBrandName(rawBrandName);
        Optional<BrandConfig> existing = brandRepo.findById(brandName);
        if (existing.isPresent()) {
            return existing.get();
        }
        BrandConfig created = new BrandConfig(brandName);
        BrandConfig saved = brandRepo.save(created);
        return saved != null ? saved : created;
    }

    public static String normalizeBrandName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Dellivery Partner Brand";
        }
        return raw.trim();
    }

    public record NdrWebhookPayload(
            String eventId,
            String awb,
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
