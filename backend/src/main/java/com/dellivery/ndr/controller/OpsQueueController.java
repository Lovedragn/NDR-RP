package com.dellivery.ndr.controller;

import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.TmsPollingService;
import com.dellivery.ndr.service.tms.TmsClient.TmsRateLimitException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpStatusCodeException;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/v1/ops/queue")
@RequiredArgsConstructor
@Tag(name = "Operations Queue", description = "NDR ingestion queue status, pause control, and manual TMS sync")
public class OpsQueueController {

    private final NdrQueueService queueService;
    private final TmsPollingService tmsPollingService;

    @GetMapping
    @Operation(summary = "Get NDR queue snapshot")
    public ResponseEntity<?> getQueueSnapshot() {
        log.info("[QUEUE_API] GET /v1/ops/queue");
        return ResponseEntity.ok(queueService.getSnapshot());
    }

    @PostMapping("/pause")
    @Operation(summary = "Pause or resume NDR queue processing")
    public ResponseEntity<?> togglePause(@RequestBody(required = false) Map<String, Boolean> req) {
        Boolean requested = req == null ? null : req.get("paused");
        boolean paused = queueService.setPaused(requested);
        log.info("[QUEUE_API] POST /v1/ops/queue/pause requested={} result={}", requested, paused);
        return ResponseEntity.ok(Map.of(
                "paused", paused,
                "snapshot", queueService.getSnapshot()
        ));
    }

    @PostMapping("/sync")
    @Operation(summary = "Manually sync NDR events from TMS")
    public ResponseEntity<?> manualSync() {
        log.info("[QUEUE_API] POST /v1/ops/queue/sync triggered");
        try {
            var res = tmsPollingService.syncFromTms("MANUAL_SYNC");
            log.info("[QUEUE_API] Manual TMS sync complete fetched={} enqueued={} duplicates={}",
                    res.fetched(), res.enqueued(), res.duplicates());
            return ResponseEntity.ok(res);
        } catch (TmsRateLimitException ex) {
            log.warn("[QUEUE_API] Manual TMS sync rate-limited: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", ex.getMessage()));
        } catch (HttpStatusCodeException ex) {
            log.warn("[QUEUE_API] Manual TMS sync HTTP error status={}: {}", ex.getStatusCode(), ex.getMessage());
            if (ex.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("error", "TMS API key is missing or invalid. Set TMS_API_KEY and restart the backend."));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", ex.getMessage() == null ? "TMS sync failed" : ex.getMessage()));
        } catch (Exception ex) {
            log.warn("[QUEUE_API] Manual TMS sync failed: {}", ex.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", ex.getMessage() == null ? "TMS sync failed" : ex.getMessage()));
        }
    }
}
