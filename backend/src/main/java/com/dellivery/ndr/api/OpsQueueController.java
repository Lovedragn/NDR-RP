package com.dellivery.ndr.api;

import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.TmsPollingService;
import com.dellivery.ndr.tms.TmsClient.TmsRateLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpStatusCodeException;

import java.util.Map;

@RestController
@RequestMapping("/v1/ops/queue")
public class OpsQueueController {

    private final AdminAuthService authService;
    private final NdrQueueService queueService;
    private final TmsPollingService tmsPollingService;

    public OpsQueueController(
            AdminAuthService authService,
            NdrQueueService queueService,
            TmsPollingService tmsPollingService
    ) {
        this.authService = authService;
        this.queueService = queueService;
        this.tmsPollingService = tmsPollingService;
    }

    private ResponseEntity<?> checkAuth(String authHeader) {
        if (!authService.isValidToken(authHeader)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required"));
        }
        return null;
    }

    @GetMapping
    public ResponseEntity<?> getQueueSnapshot(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        return ResponseEntity.ok(queueService.getSnapshot());
    }

    @PostMapping("/pause")
    public ResponseEntity<?> togglePause(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody(required = false) Map<String, Boolean> req
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        Boolean requested = req == null ? null : req.get("paused");
        boolean paused = queueService.setPaused(requested);
        return ResponseEntity.ok(Map.of(
                "paused", paused,
                "snapshot", queueService.getSnapshot()
        ));
    }

    @PostMapping("/sync")
    public ResponseEntity<?> manualSync(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth
    ) {
        ResponseEntity<?> unauth = checkAuth(auth);
        if (unauth != null) return unauth;
        try {
            var res = tmsPollingService.syncFromTms("MANUAL_SYNC");
            return ResponseEntity.ok(res);
        } catch (TmsRateLimitException ex) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("error", ex.getMessage()));
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Map.of("error", "TMS API key is missing or invalid. Set TMS_API_KEY and restart the backend."));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", ex.getMessage() == null ? "TMS sync failed" : ex.getMessage()));
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", ex.getMessage() == null ? "TMS sync failed" : ex.getMessage()));
        }
    }
}
