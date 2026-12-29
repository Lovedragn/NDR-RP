package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.LanguageSupport;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.domain.entity.City;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.NdrReason;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.CityRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.LanguageRepository;
import com.dellivery.ndr.repository.NdrReasonRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import org.springframework.beans.factory.annotation.Autowired;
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
        this(shipmentRepo, conversationRepo, brandRepo, ledger, redis, pii, templates, tmsClient, props, null, null, null);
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
        this(shipmentRepo, conversationRepo, brandRepo, ledger, redis, pii, templates, tmsClient, props, cityRepo, reasonRepo, null);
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
            LanguageRepository languageRepo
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
    }

    private Short resolveCityId(String cityName) {
        if (cityRepo == null || cityName == null || cityName.isBlank()) {
            return null;
        }
        String trimmed = cityName.trim();
        return cityRepo.findByNameIgnoreCase(trimmed)
                .orElseGet(() -> cityRepo.save(new City(trimmed)))
                .getId();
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
                awb, eventId, payload.brandCode(), payload.attemptNo(), payload.reasonCode(), payload.preferredLanguage());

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

        BrandConfig brand = ensureBrandConfig(payload.brandCode(), payload.brandName());
        String preferredLang = LanguageSupport.normalize(payload.preferredLanguage());
        ensureLanguageExists(preferredLang);
        int attemptNo = payload.attemptNo() == null ? 1 : payload.attemptNo();

        Shipment shipment = existingOpt.orElseGet(Shipment::new);
        shipment.setAwb(awb);
        shipment.setBrandCode(brand.getBrandCode());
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
        shipment.setCityId(resolveCityId(payload.city()));
        shipment.setLastNdrEventId(eventId);
        shipment.setStatus("NDR_OPEN");
        shipment.setUpdatedAt(Instant.now());
        shipment = shipmentRepo.save(shipment);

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

            shipment.setStatus("RTO_INITIATED");
            shipment.setUpdatedAt(Instant.now());
            shipmentRepo.save(shipment);

            ledger.recordOutcome(shipment, conv, "RTO_AUTO_MAX_ATTEMPTS", "RTO", key);

            ledger.recordEvent(shipment.getId(), conv.getId(), awb, "AUTO_RTO_MAX_ATTEMPTS", "POLICY_GATE",
                    "Auto-RTO executed (key=" + key + ", success=" + rtoResult.success() + ", zero AI calls)");

            // Zero outbound messages if already opted out
            if (!shipment.isOptedOut()) {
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

    private BrandConfig ensureBrandConfig(String rawBrandCode, String rawBrandName) {
        String brandCode = normalizeBrandCode(rawBrandCode);
        Optional<BrandConfig> existing = brandRepo.findById(brandCode);
        if (existing.isPresent()) {
            return existing.get();
        }
        String displayName = (rawBrandName != null && !rawBrandName.isBlank())
                ? rawBrandName.trim()
                : defaultBrandName(brandCode);
        BrandConfig created = new BrandConfig(brandCode, displayName);
        BrandConfig saved = brandRepo.save(created);
        return saved != null ? saved : created;
    }

    private static String normalizeBrandCode(String raw) {
        if (raw == null || raw.isBlank()) return "DEFAULT";
        String candidate = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        candidate = candidate.replaceAll("^_+|_+$", "");
        return candidate.isEmpty() ? "DEFAULT" : candidate;
    }

    private static String defaultBrandName(String brandCode) {
        if ("DEFAULT".equals(brandCode)) {
            return "Dellivery Partner Brand";
        }
        String[] parts = brandCode.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(part.charAt(0));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.isEmpty() ? brandCode : sb.toString();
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
