package com.dellivery.ndr.api;

import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/v1/webhooks")
public class WebhookController {

    private final NdrQueueService queueService;

    public WebhookController(NdrQueueService queueService) {
        this.queueService = queueService;
    }

    @PostMapping("/ndr")
    public ResponseEntity<EnqueueResult> onNdrCreated(@RequestBody NdrWebhookRequest req) {
        if (req == null || req.awb() == null || req.awb().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        EnqueueResult result = queueService.enqueue(req.toPayload(), "WEBHOOK", req.ndrId());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
    }

    public ResponseEntity<EnqueueResult> onNdrCreated(NdrWebhookPayload payload) {
        if (payload == null || payload.awb() == null || payload.awb().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        EnqueueResult result = queueService.enqueue(payload, "WEBHOOK", null);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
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
