package com.dellivery.ndr.api;

import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/webhooks")
public class WebhookController {

    private final NdrQueueService queueService;

    public WebhookController(NdrQueueService queueService) {
        this.queueService = queueService;
    }

    @PostMapping("/ndr")
    public ResponseEntity<EnqueueResult> onNdrCreated(@RequestBody NdrWebhookPayload payload) {
        if (payload == null || payload.awb() == null || payload.awb().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        EnqueueResult result = queueService.enqueue(payload, "WEBHOOK", null);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result);
    }
}
