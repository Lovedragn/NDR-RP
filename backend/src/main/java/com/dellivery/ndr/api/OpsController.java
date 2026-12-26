package com.dellivery.ndr.api;

import com.dellivery.ndr.ai.AiCostLedgerService;
import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1/ops")
public class OpsController {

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
                slaScheduler, tmsClient, pii, new AppProperties(), null);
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
            Environment env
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

    @GetMapping("/shipments")
    public ResponseEntity<?> listShipments(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String date
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

        List<Shipment> filtered = shipmentRepo.findAllByOrderByUpdatedAtDesc().stream()
                .filter(s -> blank(brand) || s.getBrandCode().equalsIgnoreCase(brand) || s.getBrandName().toLowerCase(Locale.ROOT).contains(brand.toLowerCase(Locale.ROOT)))
                .filter(s -> blank(reason) || s.getReasonCode().equalsIgnoreCase(reason))
                .filter(s -> blank(status) || s.getStatus().equalsIgnoreCase(status))
                .filter(s -> blank(language) || s.getPreferredLanguage().equalsIgnoreCase(language))
                .filter(s -> blank(date) || s.getCreatedAt().toString().startsWith(date.trim()))
                .toList();
        return ResponseEntity.ok(filtered);
    }

    @GetMapping("/shipments/{awb}")
    public ResponseEntity<?> getShipmentDetail(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String awb
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;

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

        conv.setLastOutboundAt(Instant.now());
        conv.setUpdatedAt(Instant.now());
        conversationRepo.save(conv);
        return ResponseEntity.ok(msg);
    }

    @PostMapping("/conversations/{id}/sla-step")
    public ResponseEntity<?> stepSla(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable Long id
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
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
        String lang = blank(req.preferredLanguage()) ? "en" : req.preferredLanguage().trim();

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
            byBrand.merge(s.getBrandName(), 1L, Long::sum);
            byReason.merge(NdrReasonCode.normalize(s.getReasonCode()), 1L, Long::sum);
            byLanguage.merge(s.getPreferredLanguage(), 1L, Long::sum);
            awbToBrand.put(s.getAwb(), s.getBrandName());
        }

        Map<String, Long> rtoCountByBrand = new HashMap<>();
        for (RescueOutcome o : outcomes) {
            if (o.getOutcome().startsWith("RTO_")) {
                String brandLabel = awbToBrand.getOrDefault(o.getAwb(), o.getBrandCode());
                rtoCountByBrand.merge(brandLabel, 1L, Long::sum);
            }
        }
        Map<String, Map<String, Object>> rtoByBrand = new HashMap<>();
        for (Map.Entry<String, Long> e : byBrand.entrySet()) {
            long brandTotal = e.getValue();
            long brandRto = rtoCountByBrand.getOrDefault(e.getKey(), 0L);
            double rtoRate = brandTotal == 0 ? 0.0 : Math.round(((brandRto * 100.0) / brandTotal) * 10.0) / 10.0;
            rtoByBrand.put(e.getKey(), Map.of(
                    "total", brandTotal,
                    "rtoCount", brandRto,
                    "rtoRatePercent", rtoRate
            ));
        }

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
        resp.put("byBrand", byBrand);
        resp.put("rtoByBrand", rtoByBrand);
        resp.put("byModel", byModel);
        resp.put("byReason", byReason);
        resp.put("byLanguage", byLanguage);
        resp.put("brands", brandRepo.findAll());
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
        TmsActionResult result = tmsClient.registerWebhook(
                new TmsWebhookRegisterRequest(callbackUrl, events, metadata),
                idempotencyKey
        );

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
