package com.dellivery.ndr.service;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.domain.ConversationStatus;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import com.dellivery.ndr.domain.LanguageSupport;
import com.dellivery.ndr.domain.entity.AiModel;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.BrandConfig;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.MessageTemplate;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiModelRepository;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.MessageTemplateRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.PiiProtectionService;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

@Service
public class OpsShipmentService {

    private static final Map<String, String> SORT_FIELDS = Map.ofEntries(
            Map.entry("updatedAt", "updatedAt"),
            Map.entry("createdAt", "createdAt"),
            Map.entry("awb", "awb"),
            Map.entry("brandCode", "brandCode"),
            Map.entry("reasonCode", "reasonCode"),
            Map.entry("reason", "reasonCode"),
            Map.entry("preferredLanguage", "preferredLanguage"),
            Map.entry("language", "preferredLanguage"),
            Map.entry("attemptNo", "attemptNo"),
            Map.entry("status", "status")
    );

    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final AiUsageLogRepository aiUsageRepo;
    private final BrandConfigRepository brandRepo;
    public static final String CACHE_KEY_FILTERS = RedisScratchpadService.KEY_PREFIX + "filters:shipments";
    private static final Duration CACHE_TTL_FILTERS = Duration.ofSeconds(60);

    private final AiCostLedgerService costLedger;
    private final PiiProtectionService pii;
    private final ConversationLedger ledger;
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    private final RedisScratchpadService redis;
    private final ObjectMapper objectMapper;
    private final AiModelRepository aiModelRepo;
    private final MessageTemplateRepository templateRepo;

    public OpsShipmentService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            AiUsageLogRepository aiUsageRepo,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger,
            PiiProtectionService pii,
            ConversationLedger ledger,
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
            RedisScratchpadService redis,
            ObjectMapper objectMapper
    ) {
        this(shipmentRepo, conversationRepo, messageRepo, eventRepo, aiUsageRepo, brandRepo,
                costLedger, pii, ledger, jdbcTemplate, redis, objectMapper, null, null);
    }

    @Autowired
    public OpsShipmentService(
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            AiUsageLogRepository aiUsageRepo,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger,
            PiiProtectionService pii,
            ConversationLedger ledger,
            org.springframework.jdbc.core.JdbcTemplate jdbcTemplate,
            RedisScratchpadService redis,
            ObjectMapper objectMapper,
            AiModelRepository aiModelRepo,
            MessageTemplateRepository templateRepo
    ) {
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.aiUsageRepo = aiUsageRepo;
        this.brandRepo = brandRepo;
        this.costLedger = costLedger;
        this.pii = pii;
        this.ledger = ledger;
        this.jdbcTemplate = jdbcTemplate;
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.aiModelRepo = aiModelRepo;
        this.templateRepo = templateRepo;
    }

    public Map<String, Object> getFilterOptions() {
        if (redis != null && objectMapper != null) {
            var cached = redis.getCachedJson(CACHE_KEY_FILTERS);
            if (cached.isPresent()) {
                try {
                    return objectMapper.readValue(cached.get(), new TypeReference<>() {});
                } catch (Exception ignored) {
                    // Fall through and recompute from PostgreSQL
                }
            }
        }
        Map<String, Object> options = loadFilterOptionsFromDb();
        if (redis != null && objectMapper != null) {
            try {
                redis.putCachedJson(CACHE_KEY_FILTERS, objectMapper.writeValueAsString(options), CACHE_TTL_FILTERS);
            } catch (Exception ignored) {
                // Non-fatal cache write failure
            }
        }
        return options;
    }

    private Map<String, Object> loadFilterOptionsFromDb() {
        Set<String> brands = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> reasonsSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> statusesSet = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> rawLanguages = new TreeSet<>();

        // Single round-trip UNION ALL instead of 5 separate sequential DB queries
        jdbcTemplate.query(
                """
                SELECT 'brand' AS kind, TRIM(b.brand_name) AS val FROM shipments s JOIN brand_configs b ON b.brand_code = s.brand_code WHERE b.brand_name IS NOT NULL AND TRIM(b.brand_name) <> ''
                UNION
                SELECT 'brand' AS kind, TRIM(brand_name) AS val FROM brand_configs WHERE brand_name IS NOT NULL AND TRIM(brand_name) <> '' AND UPPER(brand_code) <> 'DEFAULT'
                UNION
                SELECT 'reason' AS kind, TRIM(reason_code) AS val FROM shipments WHERE reason_code IS NOT NULL AND TRIM(reason_code) <> ''
                UNION
                SELECT 'status' AS kind, TRIM(status) AS val FROM shipments WHERE status IS NOT NULL AND TRIM(status) <> ''
                UNION
                SELECT 'language' AS kind, TRIM(preferred_language) AS val FROM shipments WHERE preferred_language IS NOT NULL AND TRIM(preferred_language) <> ''
                """,
                rs -> {
                    String kind = rs.getString("kind");
                    String val = rs.getString("val");
                    if (blank(val)) return;
                    switch (kind) {
                        case "brand" -> brands.add(val);
                        case "reason" -> reasonsSet.add(val);
                        case "status" -> statusesSet.add(val);
                        case "language" -> rawLanguages.add(LanguageSupport.normalize(val));
                        default -> {}
                    }
                }
        );

        Map<String, LanguageSupport.LanguageOption> languagesMap = new LinkedHashMap<>();
        rawLanguages.forEach(code -> languagesMap.put(code, LanguageSupport.toOption(code)));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("brands", new ArrayList<>(brands));
        body.put("reasons", new ArrayList<>(reasonsSet));
        body.put("statuses", new ArrayList<>(statusesSet));
        body.put("languages", new ArrayList<>(languagesMap.values()));
        return body;
    }

    public List<EnrichedShipment> listShipments(ShipmentFilter filter) {
        Map<String, String> brandNamesByCode = loadBrandNames(brandRepo);
        Specification<Shipment> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!blank(filter.q())) {
                String qLower = filter.q().trim().toLowerCase(Locale.ROOT);
                String pattern = "%" + qLower + "%";
                List<String> matchingBrandCodes = matchingBrandCodes(brandNamesByCode, qLower);
                List<Predicate> qPredicates = new ArrayList<>(List.of(
                        cb.like(cb.lower(root.get("awb")), pattern),
                        cb.like(cb.lower(root.get("brandCode")), pattern),
                        cb.like(cb.lower(root.get("reasonCode")), pattern),
                        cb.like(cb.lower(root.get("status")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("customerPhoneMasked"), "")), pattern)
                ));
                if (!matchingBrandCodes.isEmpty()) {
                    qPredicates.add(root.get("brandCode").in(matchingBrandCodes));
                }
                predicates.add(cb.or(qPredicates.toArray(Predicate[]::new)));
            }
            if (!blank(filter.brand())) {
                String b = filter.brand().trim().toLowerCase(Locale.ROOT);
                List<String> matchingBrandCodes = matchingBrandCodes(brandNamesByCode, b);
                if (matchingBrandCodes.isEmpty()) {
                    predicates.add(cb.equal(cb.lower(root.get("brandCode")), b));
                } else {
                    predicates.add(cb.or(
                            cb.equal(cb.lower(root.get("brandCode")), b),
                            root.get("brandCode").in(matchingBrandCodes)
                    ));
                }
            }
            if (!blank(filter.reason())) {
                predicates.add(cb.equal(cb.lower(root.get("reasonCode")), filter.reason().trim().toLowerCase(Locale.ROOT)));
            }
            if (!blank(filter.status())) {
                predicates.add(cb.equal(cb.lower(root.get("status")), filter.status().trim().toLowerCase(Locale.ROOT)));
            }
            if (!blank(filter.language())) {
                String normalizedLang = LanguageSupport.normalize(filter.language());
                predicates.add(cb.equal(cb.lower(root.get("preferredLanguage")), normalizedLang));
            }
            if (!blank(filter.date())) {
                try {
                    LocalDate localDate = LocalDate.parse(filter.date().trim());
                    Instant start = localDate.atStartOfDay(ZoneOffset.UTC).toInstant();
                    Instant end = localDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
                    predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), start));
                    predicates.add(cb.lessThan(root.get("createdAt"), end));
                } catch (Exception ignored) {
                    // ignore malformed date filter
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        String requestedSort = filter.sortBy() == null ? "updatedAt" : filter.sortBy().trim();
        boolean sortByBrandName = "brandName".equals(requestedSort) || "brand".equals(requestedSort);
        boolean ascending = "asc".equalsIgnoreCase(filter.sortDir());
        Sort.Direction direction = ascending ? Sort.Direction.ASC : Sort.Direction.DESC;
        String sortColumn = sortByBrandName ? "updatedAt" : SORT_FIELDS.getOrDefault(requestedSort, "updatedAt");

        List<EnrichedShipment> results = shipmentRepo.findAll(spec, Sort.by(direction, sortColumn)).stream()
                .map(s -> toEnrichedShipment(s, brandNamesByCode))
                .toList();

        if (sortByBrandName) {
            Comparator<EnrichedShipment> cmp = Comparator.comparing(
                    s -> s.brandName() == null ? "" : s.brandName(),
                    String.CASE_INSENSITIVE_ORDER
            );
            results = results.stream()
                    .sorted(ascending ? cmp : cmp.reversed())
                    .toList();
        }
        return results;
    }

    public Optional<Map<String, Object>> getShipmentDetail(String awb) {
        Shipment shipment = shipmentRepo.findByAwb(awb).orElse(null);
        if (shipment == null) {
            return Optional.empty();
        }
        List<MaskedConversation> convs = conversationRepo.findByShipmentIdOrderByCreatedAtDesc(shipment.getId()).stream()
                .map(c -> toMaskedConversation(c, shipment.getAwb()))
                .toList();
        MaskedConversation latest = convs.isEmpty() ? null : convs.get(0);
        List<Message> messages = latest == null ? List.of() : messageRepo.findByConversationIdOrderByCreatedAtAsc(latest.id());
        List<ShipmentEvent> events = eventRepo.findByShipmentIdOrderByCreatedAtAsc(shipment.getId());
        List<AiUsageLog> usage = aiUsageRepo.findByAwbOrderByCreatedAtAsc(awb);
        BigDecimal totalUsd = usage.stream().map(AiUsageLog::getCostUsd).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<EnrichedMessage> enrichedMessages = enrichMessages(messages, shipment.getAwb(), templateRepo);
        List<EnrichedShipmentEvent> enrichedEvents = enrichEvents(events, shipment.getAwb());
        List<EnrichedAiUsage> enrichedUsage = enrichAiUsage(usage, aiModelRepo);

        Map<String, Object> body = new HashMap<>();
        body.put("shipment", enrichShipment(shipment, brandRepo));
        body.put("conversations", convs);
        body.put("activeConversation", latest);
        body.put("messages", enrichedMessages);
        body.put("events", enrichedEvents);
        body.put("aiUsage", enrichedUsage);
        body.put("totalAiCostUsd", totalUsd);
        body.put("totalAiCostInr", costLedger.toInr(totalUsd));
        return Optional.of(body);
    }

    public Optional<Conversation> findConversation(Long conversationId) {
        return conversationRepo.findById(conversationId);
    }

    public Optional<MaskedConversation> setHumanTakeover(Long conversationId, boolean enabled) {
        Conversation conv = conversationRepo.findById(conversationId).orElse(null);
        if (conv == null) {
            return Optional.empty();
        }
        String awb = shipmentRepo.findById(conv.getShipmentId()).map(Shipment::getAwb).orElse(null);
        conv.setHumanTakeover(enabled);
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);

        ledger.recordEvent(conv.getShipmentId(), conv.getId(), awb,
                enabled ? "HUMAN_TAKEOVER_ON" : "HUMAN_TAKEOVER_OFF",
                "OPERATOR",
                enabled ? "Human operator paused automated replies." : "Human operator resumed automated replies.");
        return Optional.of(toMaskedConversation(conv, awb));
    }

    public ManualReplyResult sendManualReply(Long conversationId, String rawText) {
        Conversation conv = conversationRepo.findById(conversationId).orElse(null);
        if (conv == null) {
            return new ManualReplyResult.NotFound();
        }
        Shipment shipment = shipmentRepo.findById(conv.getShipmentId()).orElse(null);
        if (shipment == null) {
            return new ManualReplyResult.NotFound();
        }
        if (shipment.isOptedOut() || conv.getStatus() == ConversationStatus.OPTED_OUT) {
            return new ManualReplyResult.OptedOut("Cannot send message: customer has permanently opted out.");
        }
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) {
            return new ManualReplyResult.Invalid("Message text required");
        }

        Message msg = ledger.appendMessage(
                conv, shipment.getAwb(), "OUTBOUND", "OPERATOR", "TEXT",
                pii.redactForAiAndLogs(text), null, null, null);

        conv.setLastOutboundAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);
        return new ManualReplyResult.Sent(enrichMessages(List.of(msg), shipment.getAwb(), templateRepo).get(0));
    }

    static MaskedConversation toMaskedConversation(Conversation src, String awb) {
        String payload = src.getPendingActionPayload();
        if ("ADDRESS_UPDATE".equals(src.getPendingAction()) && payload != null && !payload.isBlank()) {
            payload = payload
                    .replaceAll("\"line1\"\\s*:\\s*\"[^\"]*\"", "\"line1\":\"[REDACTED_ADDRESS]\"")
                    .replaceAll("\"landmark\"\\s*:\\s*\"[^\"]*\"", "\"landmark\":\"[REDACTED_ADDRESS]\"");
        }
        return new MaskedConversation(
                src.getId(),
                src.getShipmentId(),
                awb,
                src.getAttemptNo(),
                src.getStatus(),
                src.getLanguage(),
                src.isHumanTakeover(),
                src.isSlaReminderSent(),
                src.getSlaReminderSentAt(),
                src.getLastCustomerMessageAt(),
                src.getLastOutboundAt(),
                src.getPendingAction(),
                payload,
                src.getLastAiClassification(),
                src.getLastAiConfidence(),
                src.getEscalationReason(),
                src.getResolvedAt(),
                src.getCreatedAt(),
                src.getUpdatedAt()
        );
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    public record ShipmentFilter(
            String q,
            String brand,
            String reason,
            String status,
            String language,
            String date,
            String sortBy,
            String sortDir
    ) {}

    public record MaskedConversation(
            Long id,
            Long shipmentId,
            String awb,
            int attemptNo,
            ConversationStatus status,
            String language,
            boolean humanTakeover,
            boolean slaReminderSent,
            Instant slaReminderSentAt,
            Instant lastCustomerMessageAt,
            Instant lastOutboundAt,
            String pendingAction,
            String pendingActionPayload,
            String lastAiClassification,
            BigDecimal lastAiConfidence,
            String escalationReason,
            Instant resolvedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public static Map<String, String> loadBrandNames(BrandConfigRepository brandRepo) {
        Map<String, String> map = new HashMap<>();
        if (brandRepo != null) {
            for (BrandConfig cfg : brandRepo.findAll()) {
                if (cfg.getBrandCode() != null && cfg.getBrandName() != null) {
                    map.put(cfg.getBrandCode(), cfg.getBrandName());
                }
            }
        }
        return map;
    }

    public static String resolveBrandName(String brandCode, BrandConfigRepository brandRepo) {
        if (brandCode == null || brandCode.isBlank()) {
            return null;
        }
        if (brandRepo != null) {
            return brandRepo.findById(brandCode)
                    .map(BrandConfig::getBrandName)
                    .filter(name -> !name.isBlank())
                    .orElse(brandCode);
        }
        return brandCode;
    }

    public static EnrichedShipment enrichShipment(Shipment s, BrandConfigRepository brandRepo) {
        return new EnrichedShipment(
                s.getId(),
                s.getAwb(),
                s.getBrandCode(),
                resolveBrandName(s.getBrandCode(), brandRepo),
                s.getCustomerName(),
                s.getCustomerPhoneMasked(),
                s.getPreferredLanguage(),
                s.getPreferredLanguageLabel(),
                s.getPaymentMode(),
                s.getCodAmount(),
                s.getAttemptNo(),
                s.getReasonCode(),
                s.getCourierRemark(),
                s.getPincode(),
                s.getCityId(),
                s.isOptedOut(),
                s.getStatus(),
                s.getLastNdrEventId(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }

    public static List<EnrichedShipment> enrichShipments(List<Shipment> shipments, BrandConfigRepository brandRepo) {
        if (shipments == null || shipments.isEmpty()) {
            return List.of();
        }
        Map<String, String> brandNamesByCode = loadBrandNames(brandRepo);
        return shipments.stream()
                .map(s -> toEnrichedShipment(s, brandNamesByCode))
                .toList();
    }

    private static EnrichedShipment toEnrichedShipment(Shipment s, Map<String, String> brandNamesByCode) {
        String brandName = s.getBrandCode() == null ? null : brandNamesByCode.getOrDefault(s.getBrandCode(), s.getBrandCode());
        return new EnrichedShipment(
                s.getId(),
                s.getAwb(),
                s.getBrandCode(),
                brandName,
                s.getCustomerName(),
                s.getCustomerPhoneMasked(),
                s.getPreferredLanguage(),
                s.getPreferredLanguageLabel(),
                s.getPaymentMode(),
                s.getCodAmount(),
                s.getAttemptNo(),
                s.getReasonCode(),
                s.getCourierRemark(),
                s.getPincode(),
                s.getCityId(),
                s.isOptedOut(),
                s.getStatus(),
                s.getLastNdrEventId(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }

    private static List<String> matchingBrandCodes(Map<String, String> brandNamesByCode, String needleLower) {
        List<String> matches = new ArrayList<>();
        for (Map.Entry<String, String> entry : brandNamesByCode.entrySet()) {
            String code = entry.getKey();
            String name = entry.getValue();
            if ((code != null && code.toLowerCase(Locale.ROOT).contains(needleLower))
                    || (name != null && name.toLowerCase(Locale.ROOT).contains(needleLower))) {
                matches.add(code);
            }
        }
        return matches;
    }

    public record EnrichedShipment(
            Long id,
            String awb,
            String brandCode,
            String brandName,
            String customerName,
            String customerPhoneMasked,
            String preferredLanguage,
            String preferredLanguageLabel,
            String paymentMode,
            BigDecimal codAmount,
            int attemptNo,
            String reasonCode,
            String courierRemark,
            String pincode,
            Short cityId,
            boolean optedOut,
            String status,
            String lastNdrEventId,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public static List<EnrichedMessage> enrichMessages(List<Message> messages, String awb, MessageTemplateRepository templateRepo) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        Map<Short, String> templateKeys = new HashMap<>();
        if (templateRepo != null) {
            for (MessageTemplate tpl : templateRepo.findAll()) {
                templateKeys.put(tpl.getId(), tpl.getTemplateKey());
            }
        }
        return messages.stream()
                .map(m -> new EnrichedMessage(
                        m.getId(),
                        m.getConversationId(),
                        awb,
                        m.getDirection(),
                        m.getSenderType(),
                        m.getContentType(),
                        m.getBodyMasked(),
                        m.getLanguage(),
                        m.getTemplateId(),
                        m.getTemplateId() == null ? null : templateKeys.get(m.getTemplateId()),
                        m.getAiModelId(),
                        m.getAiConfidence(),
                        m.getCreatedAt()
                ))
                .toList();
    }

    public static List<EnrichedShipmentEvent> enrichEvents(List<ShipmentEvent> events, String awb) {
        if (events == null || events.isEmpty()) {
            return List.of();
        }
        return events.stream()
                .map(e -> new EnrichedShipmentEvent(
                        e.getId(),
                        e.getShipmentId(),
                        e.getConversationId(),
                        awb,
                        e.getEventType(),
                        e.getEventSource(),
                        e.getSummary(),
                        e.getCreatedAt()
                ))
                .toList();
    }

    public static List<EnrichedAiUsage> enrichAiUsage(List<AiUsageLog> usage, AiModelRepository aiModelRepo) {
        if (usage == null || usage.isEmpty()) {
            return List.of();
        }
        Map<Short, String> modelNames = new HashMap<>();
        if (aiModelRepo != null) {
            for (AiModel model : aiModelRepo.findAll()) {
                modelNames.put(model.getId(), model.getModelName());
            }
        }
        return usage.stream()
                .map(u -> new EnrichedAiUsage(
                        u.getId(),
                        u.getConversationId(),
                        u.getAwb(),
                        u.getAiModelId(),
                        u.getAiModelId() == null ? null : modelNames.get(u.getAiModelId()),
                        u.getPromptTokens(),
                        u.getCachedInputTokens(),
                        u.getQuestionTokens(),
                        u.getOutputTokens(),
                        u.getTotalTokens(),
                        u.getCostUsd(),
                        u.isFallbackMode(),
                        u.getLatencyMs(),
                        u.getCreatedAt()
                ))
                .toList();
    }

    public record EnrichedMessage(
            Long id,
            Long conversationId,
            String awb,
            String direction,
            String senderType,
            String contentType,
            String bodyMasked,
            String language,
            Short templateId,
            String templateKey,
            Short aiModelId,
            BigDecimal aiConfidence,
            Instant createdAt
    ) {}

    public record EnrichedAiUsage(
            Long id,
            Long conversationId,
            String awb,
            Short aiModelId,
            String modelName,
            int promptTokens,
            int cachedInputTokens,
            int questionTokens,
            int outputTokens,
            int totalTokens,
            BigDecimal costUsd,
            boolean fallbackMode,
            int latencyMs,
            Instant createdAt
    ) {}

    public record EnrichedShipmentEvent(
            Long id,
            Long shipmentId,
            Long conversationId,
            String awb,
            String eventType,
            String eventSource,
            String summary,
            Instant createdAt
    ) {}

    public sealed interface ManualReplyResult {
        record Sent(EnrichedMessage message) implements ManualReplyResult {}
        record NotFound() implements ManualReplyResult {}
        record OptedOut(String error) implements ManualReplyResult {}
        record Invalid(String error) implements ManualReplyResult {}
    }
}
