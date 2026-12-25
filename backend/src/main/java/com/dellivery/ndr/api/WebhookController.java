package com.dellivery.ndr.api;

import com.dellivery.ndr.service.NdrIngestionService;
import com.dellivery.ndr.service.NdrIngestionService.IngestionResult;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/webhooks")
public class WebhookController {

    private final NdrIngestionService ingestionService;

    public WebhookController(NdrIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @PostMapping("/ndr")
    public ResponseEntity<IngestionResult> onNdrCreated(@RequestBody NdrWebhookPayload payload) {
        if (payload == null || payload.awb() == null || payload.awb().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(ingestionService.ingestNdrCreated(payload));
    }
}
