package com.dellivery.ndr.api;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/v1/webhooks")
public class WebhookController {

    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final NdrQueueService queueService;
    private final AppProperties props;
    private final ObjectMapper objectMapper;

    public WebhookController(NdrQueueService queueService) {
        this(queueService, new AppProperties(), new ObjectMapper());
    }

    @Autowired
    public WebhookController(NdrQueueService queueService, AppProperties props, ObjectMapper objectMapper) {
        this.queueService = queueService;
        this.props = props;
        this.objectMapper = objectMapper;
    }

    @PostMapping(value = "/ndr", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<EnqueueResult> onNdrCreatedRaw(
            @RequestBody(required = false) byte[] rawBody,
            @RequestHeader(value = "X-TMS-Signature", required = false) String tmsSignature,
            @RequestHeader(value = "X-Webhook-Signature", required = false) String webhookSignature,
            @RequestHeader(value = "X-Webhook-Secret", required = false) String webhookSecret
    ) {
        byte[] body = rawBody == null ? new byte[0] : rawBody;
        log.info("[WEBHOOK] POST /v1/webhooks/ndr received bytes={} hasTmsSig={} hasWebhookSig={} hasSecret={}",
                body.length,
                tmsSignature != null && !tmsSignature.isBlank(),
                webhookSignature != null && !webhookSignature.isBlank(),
                webhookSecret != null && !webhookSecret.isBlank());

        if (!isAuthorized(body, tmsSignature, webhookSignature, webhookSecret)) {
            log.warn("[WEBHOOK] Unauthorized webhook request rejected");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        if (body.length == 0) {
            log.warn("[WEBHOOK] Empty webhook body rejected");
            return ResponseEntity.badRequest().build();
        }

        NdrWebhookRequest req;
        try {
            req = parseFlexibleRequest(body);
        } catch (Exception ex) {
            log.warn("[WEBHOOK] Failed to parse webhook body: {}", ex.getMessage());
            return ResponseEntity.badRequest().build();
        }

        return onNdrCreated(req);
    }

    public ResponseEntity<EnqueueResult> onNdrCreated(NdrWebhookRequest req) {
        if (req == null || req.awb() == null || req.awb().isBlank()) {
            log.warn("[WEBHOOK] Rejected webhook payload with missing AWB");
            return ResponseEntity.badRequest().build();
        }
        EnqueueResult result = queueService.enqueue(req.toPayload(), "WEBHOOK", req.ndrId());
        log.info("[WEBHOOK] Enqueued awb={} ndrId={} eventId={} attempt={} reason={} queued={} status={}",
                req.awb(), req.ndrId(), req.eventId(), req.attemptNo(), req.reasonCode(), result.queued(), result.status());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
    }

    public ResponseEntity<EnqueueResult> onNdrCreated(NdrWebhookPayload payload) {
        if (payload == null || payload.awb() == null || payload.awb().isBlank()) {
            log.warn("[WEBHOOK] Rejected webhook payload with missing AWB");
            return ResponseEntity.badRequest().build();
        }
        EnqueueResult result = queueService.enqueue(payload, "WEBHOOK", null);
        log.info("[WEBHOOK] Enqueued awb={} eventId={} attempt={} reason={} queued={} status={}",
                payload.awb(), payload.eventId(), payload.attemptNo(), payload.reasonCode(), result.queued(), result.status());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
    }

    private boolean isAuthorized(byte[] rawBody, String tmsSignature, String webhookSignature, String webhookSecret) {
        String configuredSecret = props.getTms().getWebhookSecret();
        if (configuredSecret == null || configuredSecret.isBlank()) {
            return true;
        }
        byte[] secretBytes = configuredSecret.getBytes(StandardCharsets.UTF_8);

        if (webhookSecret != null && !webhookSecret.isBlank()) {
            byte[] provided = webhookSecret.trim().getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(secretBytes, provided)) {
                return true;
            }
        }

        String expectedHex = hmacSha256Hex(secretBytes, rawBody);
        if (expectedHex == null) {
            return false;
        }
        return matchesSignature(expectedHex, tmsSignature) || matchesSignature(expectedHex, webhookSignature);
    }

    private static boolean matchesSignature(String expectedHex, String headerValue) {
        if (headerValue == null || headerValue.isBlank()) {
            return false;
        }
        String normalizedSig = headerValue.trim().toLowerCase(Locale.ROOT);
        if (normalizedSig.startsWith("sha256=")) {
            normalizedSig = normalizedSig.substring("sha256=".length()).trim();
        }
        return MessageDigest.isEqual(
                expectedHex.getBytes(StandardCharsets.UTF_8),
                normalizedSig.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String hmacSha256Hex(byte[] secretBytes, byte[] rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(rawBody));
        } catch (Exception ex) {
            return null;
        }
    }

    private NdrWebhookRequest parseFlexibleRequest(byte[] rawBody) throws Exception {
        JsonNode root = objectMapper.readTree(rawBody);
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Webhook body must be a JSON object");
        }

        List<JsonNode> scopes = new ArrayList<>();
        scopes.add(root);
        JsonNode data = root.get("data");
        if (data != null && data.isObject()) {
            scopes.add(data);
            collectSubScopes(scopes, data);
        }
        collectSubScopes(scopes, root);

        String eventId = firstText(scopes, "event_id", "eventId");
        String ndrId = firstText(scopes, "ndr_id", "ndrId");
        if (ndrId == null) {
            ndrId = firstText(scopes, "id");
        }
        String awb = firstText(scopes, "awb");
        String brandCode = firstText(scopes, "brand_code", "brandCode");
        String brandName = firstText(scopes, "brand_name", "brandName");
        String customerName = firstText(scopes, "customer_name", "customerName", "name");
        String customerPhone = firstText(scopes, "customer_phone", "customerPhone", "phone");
        String preferredLanguage = firstText(scopes, "preferred_language", "preferredLanguage", "language");
        String paymentMode = firstText(scopes, "payment_mode", "paymentMode");
        BigDecimal codAmount = firstDecimal(scopes, "cod_amount", "codAmount");
        Integer attemptNo = firstInt(scopes, "attempt_no", "attemptNo");
        String reasonCode = firstText(scopes, "reason_code", "reasonCode");
        String courierRemark = firstText(scopes, "courier_remark", "courierRemark", "remark");
        String pincode = firstText(scopes, "pincode", "postal_code", "postalCode");
        String city = firstText(scopes, "city");
        String state = firstText(scopes, "state");

        return new NdrWebhookRequest(
                eventId, ndrId, awb, brandCode, brandName, customerName, customerPhone,
                preferredLanguage, paymentMode, codAmount, attemptNo, reasonCode,
                courierRemark, pincode, city, state
        );
    }

    private static void collectSubScopes(List<JsonNode> scopes, JsonNode container) {
        JsonNode shipment = container.get("shipment");
        JsonNode customer = container.get("customer");
        addIfObject(scopes, shipment);
        addIfObject(scopes, customer);
        addIfObject(scopes, container.get("address"));
        if (shipment != null && shipment.isObject()) {
            addIfObject(scopes, shipment.get("customer"));
            addIfObject(scopes, shipment.get("address"));
        }
        if (customer != null && customer.isObject()) {
            addIfObject(scopes, customer.get("address"));
        }
    }

    private static void addIfObject(List<JsonNode> scopes, JsonNode node) {
        if (node != null && node.isObject()) {
            scopes.add(node);
        }
    }

    private static String firstText(List<JsonNode> scopes, String... keys) {
        for (JsonNode scope : scopes) {
            for (String key : keys) {
                JsonNode val = scope.get(key);
                if (val != null && !val.isNull() && val.isValueNode()) {
                    String text = val.asText();
                    if (text != null && !text.isBlank()) {
                        return text.trim();
                    }
                }
            }
        }
        return null;
    }

    private static BigDecimal firstDecimal(List<JsonNode> scopes, String... keys) {
        for (JsonNode scope : scopes) {
            for (String key : keys) {
                JsonNode val = scope.get(key);
                if (val != null && !val.isNull()) {
                    if (val.isNumber()) {
                        return val.decimalValue();
                    }
                    if (val.isTextual() && !val.asText().isBlank()) {
                        try {
                            return new BigDecimal(val.asText().trim());
                        } catch (NumberFormatException ignored) {
                            // continue searching
                        }
                    }
                }
            }
        }
        return null;
    }

    private static Integer firstInt(List<JsonNode> scopes, String... keys) {
        for (JsonNode scope : scopes) {
            for (String key : keys) {
                JsonNode val = scope.get(key);
                if (val != null && !val.isNull()) {
                    if (val.isIntegralNumber()) {
                        return val.intValue();
                    }
                    if (val.isTextual() && !val.asText().isBlank()) {
                        try {
                            return Integer.parseInt(val.asText().trim());
                        } catch (NumberFormatException ignored) {
                            // continue searching
                        }
                    }
                }
            }
        }
        return null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NdrWebhookRequest(
            @JsonAlias({"event_id", "eventId"}) String eventId,
            @JsonAlias({"ndr_id", "ndrId"}) String ndrId,
            String awb,
            @JsonAlias({"brand_code", "brandCode"}) String brandCode,
            @JsonAlias({"brand_name", "brandName"}) String brandName,
            @JsonAlias({"customer_name", "customerName"}) String customerName,
            @JsonAlias({"customer_phone", "customerPhone"}) String customerPhone,
            @JsonAlias({"preferred_language", "preferredLanguage"}) String preferredLanguage,
            @JsonAlias({"payment_mode", "paymentMode"}) String paymentMode,
            @JsonAlias({"cod_amount", "codAmount"}) BigDecimal codAmount,
            @JsonAlias({"attempt_no", "attemptNo"}) Integer attemptNo,
            @JsonAlias({"reason_code", "reasonCode"}) String reasonCode,
            @JsonAlias({"courier_remark", "courierRemark"}) String courierRemark,
            String pincode,
            String city,
            String state
    ) {
        public NdrWebhookPayload toPayload() {
            return new NdrWebhookPayload(
                    eventId, awb, brandCode, brandName, customerName, customerPhone,
                    preferredLanguage, paymentMode, codAmount, attemptNo, reasonCode,
                    courierRemark, pincode, city, state
            );
        }
    }
}
