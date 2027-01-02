package com.dellivery.ndr.controller;

import com.dellivery.ndr.controller.support.WebhookUrlNormalizer;
import com.dellivery.ndr.entity.domain.LanguageSupport;
import com.dellivery.ndr.entity.domain.NdrReasonCode;
import com.dellivery.ndr.service.NdrIngestionService;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.OpsAnalyticsService;
import com.dellivery.ndr.service.OpsShipmentService;
import com.dellivery.ndr.service.OpsShipmentService.ManualReplyResult;
import com.dellivery.ndr.service.OpsShipmentService.ShipmentFilter;
import com.dellivery.ndr.service.SlaReminderScheduler;
import com.dellivery.ndr.service.tms.TmsClient;
import com.dellivery.ndr.service.tms.TmsModels.SandboxNdrRequest;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.service.tms.TmsModels.TmsWebhookRegisterRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/v1/ops")
@RequiredArgsConstructor
@Tag(name = "Operations", description = "Operations dashboard, shipment management, analytics, and demo controls")
public class OpsController {

    private final OpsShipmentService shipmentService;
    private final OpsAnalyticsService analyticsService;
    private final NdrIngestionService ingestionService;
    private final SlaReminderScheduler slaScheduler;
    private final TmsClient tmsClient;
    private final Environment env;
    @Value("${app.tms.webhook-public-url}")
    private final String webhookPublicUrl;

    @GetMapping("/shipments/filters")
    @Operation(summary = "Get shipment filter options")
    public ResponseEntity<?> getShipmentFilters() {
        log.info("[OPS] GET /v1/ops/shipments/filters");
        return ResponseEntity.ok(shipmentService.getFilterOptions());
    }

    @GetMapping("/shipments")
    @Operation(summary = "List shipments with optional filters")
    public ResponseEntity<?> listShipments(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String reason,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) String date,
            @RequestParam(required = false, defaultValue = "updatedAt") String sortBy,
            @RequestParam(required = false, defaultValue = "desc") String sortDir
    ) {
        log.info("[OPS] GET /v1/ops/shipments q={} brand={} reason={} status={} lang={} date={} sort={}:{}",
                q, brand, reason, status, language, date, sortBy, sortDir);
        return ResponseEntity.ok(shipmentService.listShipments(
                new ShipmentFilter(q, brand, reason, status, language, date, sortBy, sortDir)));
    }

    @GetMapping("/shipments/{awb}")
    @Operation(summary = "Get shipment details by AWB")
    public ResponseEntity<?> getShipmentDetail(@PathVariable String awb) {
        log.info("[OPS] GET /v1/ops/shipments/{}", awb);
        return shipmentService.getShipmentDetail(awb)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/conversations/{id}/takeover")
    @Operation(summary = "Toggle human takeover for a conversation")
    public ResponseEntity<?> toggleHumanTakeover(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> req
    ) {
        boolean enabled = Boolean.TRUE.equals(req.get("enabled"));
        return shipmentService.setHumanTakeover(id, enabled)
                .<ResponseEntity<?>>map(conv -> {
                    log.info("[OPS] POST /v1/ops/conversations/{}/takeover awb={} enabled={}", id, conv.awb(), enabled);
                    return ResponseEntity.ok(conv);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/conversations/{id}/reply")
    @Operation(summary = "Send a manual operations reply")
    public ResponseEntity<?> sendManualReply(
            @PathVariable Long id,
            @RequestBody Map<String, String> req
    ) {
        ManualReplyResult result = shipmentService.sendManualReply(id, req.get("text"));
        return switch (result) {
            case ManualReplyResult.Sent sent -> {
                log.info("[OPS] POST /v1/ops/conversations/{}/reply awb={} msgId={}",
                        id, sent.message().awb(), sent.message().id());
                yield ResponseEntity.ok(sent.message());
            }
            case ManualReplyResult.NotFound ignored -> ResponseEntity.notFound().build();
            case ManualReplyResult.OptedOut optedOut -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", optedOut.error()));
            case ManualReplyResult.Invalid invalid -> ResponseEntity.badRequest()
                    .body(Map.of("error", invalid.error()));
        };
    }

    @PostMapping("/conversations/{id}/sla-step")
    @Operation(summary = "Advance conversation SLA step for demo")
    public ResponseEntity<?> stepSla(@PathVariable Long id) {
        log.info("[OPS] POST /v1/ops/conversations/{}/sla-step triggered", id);
        slaScheduler.stepConversationSlaForDemo(id);
        return ResponseEntity.ok(shipmentService.findConversation(id).orElse(null));
    }

    @PostMapping("/demo/sandbox-ndr")
    @Operation(summary = "Trigger a demo sandbox NDR event")
    public ResponseEntity<?> triggerDemoSandboxNdr(@Valid @RequestBody DemoNdrRequest req) {
        String awb = blank(req.awb()) ? "DLV" + (100000 + Math.abs(UUID.randomUUID().hashCode() % 899999)) : req.awb().trim();
        String brandName = blank(req.brandName()) ? (blank(req.brandCode()) ? "Wakefit" : req.brandCode().trim()) : req.brandName().trim();
        String reason = NdrReasonCode.normalize(req.reasonCode());
        int attempt = req.attemptNo() == null ? 1 : req.attemptNo();
        String lang = LanguageSupport.normalize(req.preferredLanguage());
        log.info("[OPS] POST /v1/ops/demo/sandbox-ndr awb={} brand={} reason={} attempt={} lang={}",
                awb, brandName, reason, attempt, lang);

        boolean tmsSandboxCalled = false;
        try {
            var res = tmsClient.triggerSandboxNdr(
                    new SandboxNdrRequest(awb, brandName, reason, req.courierRemark(), attempt, lang, req.pincode()),
                    "SANDBOX-" + awb + "-A" + attempt);
            tmsSandboxCalled = res.success();
        } catch (Exception ignored) {
            // Continue into local ingestion for live demo reliability
        }

        var ingested = ingestionService.ingestNdrCreated(new NdrWebhookPayload(
                "demo-" + awb + "-a" + attempt + "-" + System.currentTimeMillis(),
                awb,
                brandName,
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
    @Operation(summary = "Get operations analytics summary")
    public ResponseEntity<?> getAnalytics() {
        Map<String, Object> summary = analyticsService.computeSummary();
        log.info("[OPS] GET /v1/ops/analytics totalNdrs={} rescued={} rto={} optOut={} totalAiCalls={}",
                summary.get("totalNdrs"), summary.get("rescuedCount"),
                summary.get("rtoCount"), summary.get("optOutCount"), summary.get("totalAiCalls"));
        return ResponseEntity.ok(summary);
    }

    @PostMapping("/webhooks/register")
    @Operation(summary = "Register NDR webhook with TMS")
    public ResponseEntity<?> registerWebhook(@Valid @RequestBody(required = false) WebhookRegisterRequest req) {
        String rawUrl = (req != null && !blank(req.url()))
                ? req.url()
                : webhookPublicUrl;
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

        String digest = TmsClient.sha256(callbackUrl);
        String idempotencyKey = "WEBHOOK-REGISTER-" + digest.substring(0, Math.min(16, digest.length()));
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
