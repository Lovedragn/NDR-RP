package com.dellivery.ndr.api;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.LanguageSupport;
import com.dellivery.ndr.domain.NdrReasonCode;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.BrandConfigRepository;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.PiiProtectionService;
import com.dellivery.ndr.service.NdrIngestionService;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.SlaReminderScheduler;
import com.dellivery.ndr.tms.TmsClient;
import com.dellivery.ndr.tms.TmsModels.SandboxNdrRequest;
import com.dellivery.ndr.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.tms.TmsModels.TmsWebhookRegisterRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

@RestController
@RequestMapping("/v1/ops")
public class OpsController {

    private static final Logger log = LoggerFactory.getLogger(OpsController.class);

    private final AdminAuthService authService;
    private final ShipmentRepository shipmentRepo;
    private final ConversationRepository conversationRepo;
    private final MessageRepository messageRepo;
    private final ShipmentEventRepository eventRepo;
    private final RescueOutcomeRepository outcomeRepo;
    private final AiUsageLogRepository aiUsageRepo;
    private final BrandConfigRepository brandRepo;
    private final AiCostLedgerService costLedger;
    private final NdrIngestionService ingestionService;
    private final SlaReminderScheduler slaScheduler;
    private final TmsClient tmsClient;
    private final PiiProtectionService pii;
    private final AppProperties props;
    private final Environment env;
    private final RedisScratchpadService redis;

    public OpsController(
            AdminAuthService authService,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger,
            NdrIngestionService ingestionService,
            SlaReminderScheduler slaScheduler,
            TmsClient tmsClient,
            PiiProtectionService pii
    ) {
        this(authService, shipmentRepo, conversationRepo, messageRepo, eventRepo,
                outcomeRepo, aiUsageRepo, brandRepo, costLedger, ingestionService,
                slaScheduler, tmsClient, pii, new AppProperties(), null, null);
    }

    public OpsController(
            AdminAuthService authService,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger,
            NdrIngestionService ingestionService,
            SlaReminderScheduler slaScheduler,
            TmsClient tmsClient,
            PiiProtectionService pii,
            AppProperties props,
            Environment env
    ) {
        this(authService, shipmentRepo, conversationRepo, messageRepo, eventRepo,
                outcomeRepo, aiUsageRepo, brandRepo, costLedger, ingestionService,
                slaScheduler, tmsClient, pii, props, env, null);
    }

    @Autowired
    public OpsController(
            AdminAuthService authService,
            ShipmentRepository shipmentRepo,
            ConversationRepository conversationRepo,
            MessageRepository messageRepo,
            ShipmentEventRepository eventRepo,
            RescueOutcomeRepository outcomeRepo,
            AiUsageLogRepository aiUsageRepo,
            BrandConfigRepository brandRepo,
            AiCostLedgerService costLedger,
            NdrIngestionService ingestionService,
            SlaReminderScheduler slaScheduler,
            TmsClient tmsClient,
            PiiProtectionService pii,
            AppProperties props,
            Environment env,
            RedisScratchpadService redis
    ) {
        this.authService = authService;
        this.shipmentRepo = shipmentRepo;
        this.conversationRepo = conversationRepo;
        this.messageRepo = messageRepo;
        this.eventRepo = eventRepo;
        this.outcomeRepo = outcomeRepo;
        this.aiUsageRepo = aiUsageRepo;
        this.brandRepo = brandRepo;
        this.costLedger = costLedger;
        this.ingestionService = ingestionService;
        this.slaScheduler = slaScheduler;
        this.tmsClient = tmsClient;
        this.pii = pii;
        this.props = props;
        this.env = env;
        this.redis = redis;
    }

    private static Conversation maskConversationPii(Conversation src) {
        String payload = src.getPendingActionPayload();
        if (!"ADDRESS_UPDATE".equals(src.getPendingAction()) || payload == null || payload.isBlank()) {
            return src;
        }
        Conversation copy = new Conversation();
        copy.setId(src.getId());
        copy.setShipmentId(src.getShipmentId());
        copy.setAwb(src.getAwb());
        copy.setAttemptNo(src.getAttemptNo());
        copy.setStatus(src.getStatus());
        copy.setLanguage(src.getLanguage());
        copy.setHumanTakeover(src.isHumanTakeover());
        copy.setSlaReminderSent(src.isSlaReminderSent());
        copy.setSlaReminderSentAt(src.getSlaReminderSentAt());
        copy.setLastCustomerMessageAt(src.getLastCustomerMessageAt());
        copy.setLastOutboundAt(src.getLastOutboundAt());
        copy.setPendingAction(src.getPendingAction());
        copy.setLastAiClassification(src.getLastAiClassification());
        copy.setLastAiConfidence(src.getLastAiConfidence());
        copy.setEscalationReason(src.getEscalationReason());
        copy.setResolvedAt(src.getResolvedAt());
        copy.setCreatedAt(src.getCreatedAt());
        copy.setUpdatedAt(src.getUpdatedAt());
        String masked = payload
                .replaceAll("\"line1\"\\s*:\\s*\"[^\"]*\"", "\"line1\":\"[REDACTED_ADDRESS]\"")
                .replaceAll("\"landmark\"\\s*:\\s*\"[^\"]*\"", "\"landmark\":\"[REDACTED_ADDRESS]\"");
        copy.setPendingActionPayload(masked);
        return copy;
    }

    private ResponseEntity<?> checkAuth(String authHeader) {
        if (!authService.isValidToken(authHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required"));
        }
        return null;
    }

    private static final Map<String, String> SORT_FIELDS = Map.ofEntries(
            Map.entry("updatedAt", "updatedAt"),
            Map.entry("createdAt", "createdAt"),
            Map.entry("awb", "awb"),
            Map.entry("brandName", "brandName"),
            Map.entry("brand", "brandName"),
            Map.entry("reasonCode", "reasonCode"),
            Map.entry("reason", "reasonCode"),
            Map.entry("preferredLanguage", "preferredLanguage"),
            Map.entry("language", "preferredLanguage"),
            Map.entry("attemptNo", "attemptNo"),
            Map.entry("status", "status")
    );

    @GetMapping("/shipments/filters")
    public ResponseEntity<?> getShipmentFilters(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        log.info("[OPS] GET /v1/ops/shipments/filters");

        Set<String> brands = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        shipmentRepo.findDistinctBrandNames().forEach(b -> {
            if (!blank(b)) brands.add(b.trim());
        });
        brandRepo.findAll().forEach(bc -> {
            if (bc.getBrandName() != null && !bc.getBrandName().isBlank() && !"DEFAULT".equalsIgnoreCase(bc.getBrandCode())) {
                brands.add(bc.getBrandName().trim());
            }
        });

        List<String> reasons = shipmentRepo.findDistinctReasonCodes().stream()
                .filter(r -> !blank(r))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();

        List<String> statuses = shipmentRepo.findDistinctStatuses().stream()
                .filter(st -> !blank(st))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();

        Map<String, LanguageSupport.LanguageOption> languagesMap = new LinkedHashMap<>();
        shipmentRepo.findDistinctPreferredLanguages().stream()
                .map(LanguageSupport::normalize)
                .distinct()
                .sorted()
                .forEach(code -> languagesMap.put(code, LanguageSupport.toOption(code)));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("brands", new ArrayList<>(brands));
        body.put("reasons", reasons);
        body.put("statuses", statuses);
        body.put("languages", new ArrayList<>(languagesMap.values()));
        return ResponseEntity.ok(body);
    }

    @GetMapping("/shipments")
    public ResponseEntity<?> listShipments(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String date,
            @RequestParam(required = false, defaultValue = "updatedAt") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String sortDir
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        log.info("[OPS] GET /v1/ops/shipments q={} brand={} reason={} status={} lang={} date={} sort={}:{}",
                q, brand, reason, status, language, date, sortBy, sortDir);

        Specification<Shipment> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            if (!blank(q)) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("awb")), pattern),
                        cb.like(cb.lower(root.get("brandName")), pattern),
                        cb.like(cb.lower(root.get("reasonCode")), pattern),
                        cb.like(cb.lower(root.get("status")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("customerPhoneMasked"), "")), pattern)
                ));
            }
            if (!blank(brand)) {
                String b = brand.trim().toLowerCase(Locale.ROOT);
                predicates.add(cb.or(
                        cb.equal(cb.lower(root.get("brandCode")), b),
                        cb.like(cb.lower(root.get("brandName")), "%" + b + "%")
                ));
            }
            if (!blank(reason)) {
                predicates.add(cb.equal(cb.lower(root.get("reasonCode")), reason.trim().toLowerCase(Locale.ROOT)));
            }
            if (!blank(status)) {
                predicates.add(cb.equal(cb.lower(root.get("status")), status.trim().toLowerCase(Locale.ROOT)));
            }
            if (!blank(language)) {
                String normalizedLang = LanguageSupport.normalize(language);
                predicates.add(cb.equal(cb.lower(root.get("preferredLanguage")), normalizedLang));
            }
            if (!blank(date)) {
                try {
                    LocalDate localDate = LocalDate.parse(date.trim());
                    Instant start = localDate.atStartOfDay(ZoneOffset.UTC).toInstant();
                    Instant end = localDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
                    predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), start));
                    predicates.add(cb.lessThan(root.get("createdAt"), end));
                } catch (Exception ignored) {
                    // ignore malformed date filter
                }
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };

        String sortColumn = SORT_FIELDS.getOrDefault(sortBy == null ? "updatedAt" : sortBy.trim(), "updatedAt");
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(direction, sortColumn);

        List<Shipment> filtered = shipmentRepo.findAll(spec, sort);
        return ResponseEntity.ok(filtered);
    }

    @GetMapping("/shipments/{awb}")
    public ResponseEntity<?> getShipmentDetail(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String awb
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        log.info("[OPS] GET /v1/ops/shipments/{}", awb);

        Shipment shipment = shipmentRepo.findByAwb(awb).orElse(null);
        if (shipment == null) return ResponseEntity.notFound().build();

        List<Conversation> convs = conversationRepo.findByAwbOrderByCreatedAtDesc(awb).stream()
                .map(OpsController::maskConversationPii)
                .toList();
        Conversation latest = convs.isEmpty() ? null : convs.get(0);
        List<Message> messages = latest == null ? List.of() : messageRepo.findByConversationIdOrderByCreatedAtAsc(latest.getId());
        List<ShipmentEvent> events = eventRepo.findByAwbOrderByCreatedAtAsc(awb);
        List<AiUsageLog> usage = aiUsageRepo.findByAwbOrderByCreatedAtAsc(awb);
        BigDecimal totalUsd = usage.stream().map(AiUsageLog::getCostUsd).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> body = new HashMap<>();
        body.put("shipment", shipment);
        body.put("conversations", convs);
        body.put("activeConversation", latest);
        body.put("messages", messages);
        body.put("events", events);
        body.put("aiUsage", usage);
        body.put("totalAiCostUsd", totalUsd);
        body.put("totalAiCostInr", costLedger.toInr(totalUsd));
        return ResponseEntity.ok(body);
    }

    @PostMapping("/conversations/{id}/takeover")
    public ResponseEntity<?> toggleHumanTakeover(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> req
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

        Conversation conv = conversationRepo.findById(id).orElse(null);
        if (conv == null) return ResponseEntity.notFound().build();
        boolean enabled = Boolean.TRUE.equals(req.get("enabled"));
        conv.setHumanTakeover(enabled);
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);
        log.info("[OPS] POST /v1/ops/conversations/{}/takeover awb={} enabled={}", id, conv.getAwb(), enabled);

        ShipmentEvent ev = new ShipmentEvent();
        ev.setShipmentId(conv.getShipmentId());
        ev.setConversationId(conv.getId());
        ev.setAwb(conv.getAwb());
        ev.setEventType(enabled ? "HUMAN_TAKEOVER_ON" : "HUMAN_TAKEOVER_OFF");
        ev.setEventSource("OPERATOR");
        ev.setSummary(enabled ? "Human operator paused automated replies." : "Human operator resumed automated replies.");
        eventRepo.save(ev);

        return ResponseEntity.ok(conv);
    }

    @PostMapping("/conversations/{id}/reply")
    public ResponseEntity<?> sendManualReply(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id,
            @RequestBody Map<String, String> req
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

        Conversation conv = conversationRepo.findById(id).orElse(null);
        if (conv == null) return ResponseEntity.notFound().build();
        Shipment shipment = shipmentRepo.findById(conv.getShipmentId()).orElse(null);
        if (shipment == null) return ResponseEntity.notFound().build();
        if (shipment.isOptedOut() || conv.getStatus() == ConversationStatus.OPTED_OUT) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Cannot send message: customer has permanently opted out."));
        }
        String text = req.getOrDefault("text", "").trim();
        if (text.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Message text required"));
        }

        Message msg = new Message();
        msg.setConversationId(conv.getId());
        msg.setAwb(conv.getAwb());
        msg.setDirection("OUTBOUND");
        msg.setSenderType("OPERATOR");
        msg.setContentType("TEXT");
        msg.setBodyMasked(pii.redactForAiAndLogs(text));
        msg.setLanguage(conv.getLanguage());
        msg.setCreatedAt(Instant.now());
        messageRepo.save(msg);
        if (redis != null) {
            redis.appendConversationTurn(conv.getAwb(), conv.getId(), "OPERATOR", msg.getBodyMasked());
        }

        conv.setLastOutboundAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);
        log.info("[OPS] POST /v1/ops/conversations/{}/reply awb={} msgId={} length={}", id, conv.getAwb(), msg.getId(), text.length());
        return ResponseEntity.ok(msg);
    }

    @PostMapping("/conversations/{id}/sla-step")
    public ResponseEntity<?> stepSla(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        log.info("[OPS] POST /v1/ops/conversations/{}/sla-step triggered", id);
        slaScheduler.stepConversationSlaForDemo(id);
        return ResponseEntity.ok(conversationRepo.findById(id).orElse(null));
    }

    @PostMapping("/demo/sandbox-ndr")
    public ResponseEntity<?> triggerDemoSandboxNdr(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody DemoNdrRequest req
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

        String awb = blank(req.awb()) ? "DLV" + (100000 + Math.abs(UUID.randomUUID().hashCode() % 899999)) : req.awb().trim();
        String brandCode = blank(req.brandCode()) ? "WAKEFIT" : req.brandCode().trim();
        String reason = NdrReasonCode.normalize(req.reasonCode());
        int attempt = req.attemptNo() == null ? 1 : req.attemptNo();
        String lang = LanguageSupport.normalize(req.preferredLanguage());
        log.info("[OPS] POST /v1/ops/demo/sandbox-ndr awb={} brand={} reason={} attempt={} lang={}",
                awb, brandCode, reason, attempt, lang);

        // Try TMS sandbox trigger when configured; never block local demo if sandbox returns non-2xx
        boolean tmsSandboxCalled = false;
        try {
            var res = tmsClient.triggerSandboxNdr(
                    new SandboxNdrRequest(awb, brandCode, reason, req.courierRemark(), attempt, lang, req.pincode()),
                    "SANDBOX-" + awb + "-A" + attempt);
            tmsSandboxCalled = res.success();
        } catch (Exception ignored) {
            // Continue into local ingestion for live demo reliability
        }

        var ingested = ingestionService.ingestNdrCreated(new NdrWebhookPayload(
                "demo-" + awb + "-a" + attempt + "-" + System.currentTimeMillis(),
                awb,
                brandCode,
                req.brandName(),
                req.customerName() == null ? "Demo Customer" : req.customerName(),
                req.customerPhone() == null ? "9876543210" : req.customerPhone(),
                lang,
                "COD",
                req.codAmount() == null ? new BigDecimal("1499.00") : req.codAmount(),
                attempt,
                req.reasonCode(),
                req.courierRemark() == null ? "Customer did not answer call" : req.courierRemark(),
                req.pincode() == null ? "560034" : req.pincode(),
                req.city() == null ? "Bengaluru" : req.city(),
                req.state() == null ? "Karnataka" : req.state()
        ));
        log.info("[OPS] Demo sandbox NDR completed awb={} tmsSandboxCalled={} status={}",
                awb, tmsSandboxCalled, ingested.status());

        return ResponseEntity.ok(Map.of(
                "tmsSandboxCalled", tmsSandboxCalled,
                "ingestion", ingested
        ));
    }

    @GetMapping("/analytics")
    public ResponseEntity<?> getAnalytics(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

        List<Shipment> shipments = shipmentRepo.findAll();
        List<RescueOutcome> outcomes = outcomeRepo.findAll();
        List<AiUsageLog> logs = aiUsageRepo.findAll();

        long totalNdrs = shipments.size();
        long reachedCount = messageRepo.findAll().stream()
                .filter(m -> "OUTBOUND".equalsIgnoreCase(m.getDirection()))
                .map(Message::getAwb)
                .distinct()
                .count();
        long rescuedCount = outcomes.stream().filter(o -> o.getOutcome().startsWith("RESCUED_")).count();
        long rtoCount = outcomes.stream().filter(o -> o.getOutcome().startsWith("RTO_")).count();
        long optOutCount = shipments.stream().filter(Shipment::isOptedOut).count();

        BigDecimal totalCostUsd = logs.stream().map(AiUsageLog::getCostUsd).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal costPerRescueUsd = rescuedCount == 0 ? BigDecimal.ZERO
                : totalCostUsd.divide(BigDecimal.valueOf(rescuedCount), 8, RoundingMode.HALF_UP);

        List<Long> resSecs = new ArrayList<>();
        long resSum = 0L;
        for (RescueOutcome o : outcomes) {
            if (o.getResolutionSeconds() != null) {
                resSecs.add(o.getResolutionSeconds());
                resSum += o.getResolutionSeconds();
            }
        }
        resSecs.sort(Long::compareTo);
        long medianResolutionSeconds = resSecs.isEmpty() ? 0 : resSecs.get(resSecs.size() / 2);
        double averageResolutionSeconds = resSecs.isEmpty() ? 0.0 : (resSum * 1.0) / resSecs.size();

        Map<String, Long> byBrand = new HashMap<>();
        Map<String, Long> byReason = new HashMap<>();
        Map<String, Long> byLanguage = new HashMap<>();
        Map<String, String> awbToBrand = new HashMap<>();
        for (Shipment s : shipments) {
            String brandLabel = !blank(s.getBrandName()) ? s.getBrandName().trim()
                    : (!blank(s.getBrandCode()) ? s.getBrandCode().trim() : "Unknown");
            byBrand.merge(brandLabel, 1L, Long::sum);
            byReason.merge(NdrReasonCode.normalize(s.getReasonCode()), 1L, Long::sum);
            byLanguage.merge(LanguageSupport.normalize(s.getPreferredLanguage()), 1L, Long::sum);
            awbToBrand.put(s.getAwb(), brandLabel);
        }

        Map<String, Long> rtoCountByBrand = new HashMap<>();
        Map<String, Long> rescuedCountByBrand = new HashMap<>();
        for (RescueOutcome o : outcomes) {
            String brandLabel = awbToBrand.getOrDefault(o.getAwb(),
                    !blank(o.getBrandCode()) ? o.getBrandCode().trim() : "Unknown");
            if (o.getOutcome() != null && o.getOutcome().startsWith("RTO_")) {
                rtoCountByBrand.merge(brandLabel, 1L, Long::sum);
            } else if (o.getOutcome() != null && o.getOutcome().startsWith("RESCUED_")) {
                rescuedCountByBrand.merge(brandLabel, 1L, Long::sum);
            }
        }
        Map<String, Map<String, Object>> rtoByBrand = new LinkedHashMap<>();
        List<Map<String, Object>> brandPerformance = new ArrayList<>();
        List<Map<String, Object>> rtoBrandBreakdown = new ArrayList<>();
        byBrand.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .forEach(e -> {
                    long brandTotal = e.getValue();
                    long brandRto = rtoCountByBrand.getOrDefault(e.getKey(), 0L);
                    long brandRescued = rescuedCountByBrand.getOrDefault(e.getKey(), 0L);
                    int brandRescueRate = brandTotal == 0 ? 0 : (int) Math.round((brandRescued * 100.0) / brandTotal);
                    double rtoRate = brandTotal == 0 ? 0.0 : Math.round(((brandRto * 100.0) / brandTotal) * 10.0) / 10.0;
                    rtoByBrand.put(e.getKey(), Map.of(
                            "total", brandTotal,
                            "rtoCount", brandRto,
                            "rtoRatePercent", rtoRate
                    ));
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("brand", e.getKey());
                    row.put("totalNdr", brandTotal);
                    row.put("rescued", brandRescued);
                    row.put("rtoConfirmed", brandRto);
                    row.put("rescueRate", brandRescueRate);
                    brandPerformance.add(row);
                });

        rtoByBrand.entrySet().stream()
                .sorted((a, b) -> Long.compare(
                        ((Number) b.getValue().get("rtoCount")).longValue(),
                        ((Number) a.getValue().get("rtoCount")).longValue()))
                .forEach(e -> {
                    long cnt = ((Number) e.getValue().get("rtoCount")).longValue();
                    double rate = ((Number) e.getValue().get("rtoRatePercent")).doubleValue();
                    int pct = totalNdrs == 0 ? 0 : (int) Math.round((cnt * 100.0) / totalNdrs);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", e.getKey());
                    item.put("count", cnt);
                    item.put("pct", pct);
                    item.put("displayLabel", cnt + " (" + rate + "%)");
                    rtoBrandBreakdown.add(item);
                });

        Map<String, Long> sortedByReason = new LinkedHashMap<>();
        List<Map<String, Object>> reasonBreakdown = new ArrayList<>();
        byReason.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .forEach(e -> {
                    sortedByReason.put(e.getKey(), e.getValue());
                    int pct = totalNdrs == 0 ? 0 : (int) Math.round((e.getValue() * 100.0) / totalNdrs);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("name", e.getKey());
                    item.put("count", e.getValue());
                    item.put("pct", pct);
                    item.put("displayLabel", e.getValue() + " (" + pct + "%)");
                    reasonBreakdown.add(item);
                });

        Map<String, Long> sortedByLanguage = new LinkedHashMap<>();
        List<Map<String, Object>> languageBreakdown = new ArrayList<>();
        byLanguage.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> {
                    sortedByLanguage.put(e.getKey(), e.getValue());
                    int pct = totalNdrs == 0 ? 0 : (int) Math.round((e.getValue() * 100.0) / totalNdrs);
                    String label = LanguageSupport.label(e.getKey());
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("lang", e.getKey());
                    item.put("name", label);
                    item.put("label", label);
                    item.put("count", e.getValue());
                    item.put("pct", pct);
                    item.put("displayLabel", e.getValue() + " (" + pct + "%)");
                    languageBreakdown.add(item);
                });

        Map<String, Long> sortedByBrand = new LinkedHashMap<>();
        byBrand.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER)))
                .forEach(e -> sortedByBrand.put(e.getKey(), e.getValue()));

        Map<String, long[]> modelTokens = new HashMap<>();
        Map<String, BigDecimal> modelCostUsd = new HashMap<>();
        for (AiUsageLog log : logs) {
            String model = log.getModelName() == null ? "unknown" : log.getModelName();
            long[] acc = modelTokens.computeIfAbsent(model, k -> new long[5]);
            acc[0] += 1L;
            acc[1] += log.getPromptTokens() + log.getQuestionTokens();
            acc[2] += log.getCachedInputTokens();
            acc[3] += log.getOutputTokens();
            acc[4] += log.getThoughtTokens();
            BigDecimal logCost = log.getCostUsd() == null ? BigDecimal.ZERO : log.getCostUsd();
            modelCostUsd.merge(model, logCost, BigDecimal::add);
        }
        Map<String, Map<String, Object>> byModel = new HashMap<>();
        for (Map.Entry<String, long[]> e : modelTokens.entrySet()) {
            long[] acc = e.getValue();
            BigDecimal usd = modelCostUsd.getOrDefault(e.getKey(), BigDecimal.ZERO);
            byModel.put(e.getKey(), Map.of(
                    "calls", acc[0],
                    "inputTokens", acc[1],
                    "cachedTokens", acc[2],
                    "outputTokens", acc[3],
                    "thinkingTokens", acc[4],
                    "costUsd", usd,
                    "costInr", costLedger.toInr(usd)
            ));
        }

        double rescueRatePct = totalNdrs == 0 ? 0.0 : (rescuedCount * 100.0) / totalNdrs;

        Map<String, Object> resp = new HashMap<>();
        resp.put("totalNdrs", totalNdrs);
        resp.put("reached", reachedCount);
        resp.put("contacted", reachedCount);
        resp.put("rescuedCount", rescuedCount);
        resp.put("rescuedRatePercent", Math.round(rescueRatePct * 10.0) / 10.0);
        resp.put("rtoCount", rtoCount);
        resp.put("optOutCount", optOutCount);
        resp.put("medianResolutionSeconds", medianResolutionSeconds);
        resp.put("averageResolutionSeconds", Math.round(averageResolutionSeconds * 10.0) / 10.0);
        resp.put("totalAiCalls", logs.size());
        resp.put("totalAiCostUsd", totalCostUsd);
        resp.put("totalAiCostInr", costLedger.toInr(totalCostUsd));
        resp.put("costPerRescueUsd", costPerRescueUsd);
        resp.put("costPerRescueInr", costLedger.toInr(costPerRescueUsd));
        resp.put("byBrand", sortedByBrand);
        resp.put("rtoByBrand", rtoByBrand);
        resp.put("byModel", byModel);
        resp.put("byReason", sortedByReason);
        resp.put("byLanguage", sortedByLanguage);
        resp.put("brandPerformance", brandPerformance);
        resp.put("rtoBrandBreakdown", rtoBrandBreakdown);
        resp.put("reasonBreakdown", reasonBreakdown);
        resp.put("languageBreakdown", languageBreakdown);
        resp.put("brands", brandRepo.findAll());
        log.info("[OPS] GET /v1/ops/analytics totalNdrs={} rescued={} rto={} optOut={} totalAiCalls={}",
                totalNdrs, rescuedCount, rtoCount, optOutCount, logs.size());
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/webhooks/register")
    public ResponseEntity<?> registerWebhook(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody(required = false) WebhookRegisterRequest req
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

        String rawUrl = (req != null && !blank(req.url()))
                ? req.url()
                : props.getTms().getWebhookPublicUrl();
        boolean isProd = env != null && Arrays.stream(env.getActiveProfiles())
                .anyMatch(p -> "prod".equalsIgnoreCase(p));

        String callbackUrl;
        try {
            callbackUrl = WebhookUrlNormalizer.normalize(rawUrl, isProd);
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
        }

        String[] events = (req != null && req.events() != null && req.events().length > 0)
                ? req.events()
                : new String[]{"ndr.created"};
        Map<String, String> metadata = (req != null && req.metadata() != null)
                ? req.metadata()
                : Map.of("source", "dellivery-ndr-rescue");

        String idempotencyKey = "WEBHOOK-REGISTER-" + shortSha256(callbackUrl);
        log.info("[OPS] POST /v1/ops/webhooks/register callbackUrl={} key={}", callbackUrl, idempotencyKey);
        TmsActionResult result = tmsClient.registerWebhook(
                new TmsWebhookRegisterRequest(callbackUrl, events, metadata),
                idempotencyKey
        );
        log.info("[OPS] Webhook registration result callbackUrl={} success={} statusCode={}",
                callbackUrl, result.success(), result.statusCode());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("callbackUrl", callbackUrl);
        body.put("success", result.success());
        body.put("statusCode", result.statusCode());
        body.put("idempotencyKey", result.idempotencyKey());
        body.put("replayedFromIdempotency", result.replayedFromIdempotency());
        body.put("errorMessage", result.errorMessage());
        if (result.body() != null) {
            body.put("tmsBody", result.body());
        }
        return ResponseEntity.status(result.success() ? HttpStatus.OK : HttpStatus.BAD_GATEWAY).body(body);
    }

    private static String shortSha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    public record WebhookRegisterRequest(
            String url,
            String[] events,
            Map<String, String> metadata
    ) {}

    public record DemoNdrRequest(
            String awb,
            String brandCode,
            String brandName,
            String customerName,
            String customerPhone,
            String preferredLanguage,
            BigDecimal codAmount,
            Integer attemptNo,
            String reasonCode,
            String courierRemark,
            String pincode,
            String city,
            String state
    ) {}
}
