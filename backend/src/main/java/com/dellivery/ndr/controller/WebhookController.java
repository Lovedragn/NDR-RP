package com.dellivery.ndr.controller;

import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrPayloadParser;
import com.dellivery.ndr.service.NdrPayloadParser.ParsedNdr;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import java.util.HexFormat;
import java.util.Locale;

@Slf4j
@RestController
@RequestMapping("/v1/webhooks")
@Tag(name = "Webhooks", description = "Inbound TMS webhook ingestion endpoints")
public class WebhookController {

    private final NdrQueueService queueService;
    private final String webhookSecret;
    private final NdrPayloadParser parser;

    public WebhookController(NdrQueueService queueService) {
        this(queueService, "", new ObjectMapper());
    }

    @Autowired
    public WebhookController(
            NdrQueueService queueService,
            @Value("${app.tms.webhook-secret}") String webhookSecret,
            ObjectMapper objectMapper
    ) {
        this.queueService = queueService;
        this.webhookSecret = webhookSecret;
        this.parser = new NdrPayloadParser(objectMapper);
    }

    @PostMapping(value = "/ndr", consumes = MediaType.ALL_VALUE)
    @Operation(summary = "Receive inbound NDR created webhook")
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

        ParsedNdr parsed;
        try {
            parsed = parser.parseWebhook(body);
        } catch (Exception ex) {
            log.warn("[WEBHOOK] Failed to parse webhook body: {}", ex.getMessage());
            return ResponseEntity.badRequest().build();
        }

        return enqueuePayload(parsed.payload(), parsed.ndrId());
    }

    public ResponseEntity<EnqueueResult> onNdrCreated(NdrWebhookRequest req) {
        if (req == null) {
            return ResponseEntity.badRequest().build();
        }
        return enqueuePayload(req.toPayload(), req.ndrId());
    }

    public ResponseEntity<EnqueueResult> onNdrCreated(NdrWebhookPayload payload) {
        return enqueuePayload(payload, null);
    }

    private ResponseEntity<EnqueueResult> enqueuePayload(NdrWebhookPayload payload, String ndrId) {
        if (payload == null || payload.awb() == null || payload.awb().isBlank()) {
            log.warn("[WEBHOOK] Rejected webhook payload with missing AWB");
            return ResponseEntity.badRequest().build();
        }
        EnqueueResult result = queueService.enqueue(payload, "WEBHOOK", ndrId);
        log.info("[WEBHOOK] Enqueued awb={} ndrId={} eventId={} attempt={} reason={} queued={} status={}",
                payload.awb(), ndrId, payload.eventId(), payload.attemptNo(), payload.reasonCode(), result.queued(), result.status());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
    }

    private boolean isAuthorized(byte[] rawBody, String tmsSignature, String webhookSignature, String webhookSecret) {
        String configuredSecret = this.webhookSecret;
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

    public record NdrWebhookRequest(
            String eventId,
            String ndrId,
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
    ) {
        public NdrWebhookPayload toPayload() {
            String resolvedBrandName = (brandName != null && !brandName.isBlank()) ? brandName : brandCode;
            return new NdrWebhookPayload(
                    eventId, awb, resolvedBrandName, customerName, customerPhone,
                    preferredLanguage, paymentMode, codAmount, attemptNo, reasonCode,
                    courierRemark, pincode, city, state
            );
        }
    }
}
