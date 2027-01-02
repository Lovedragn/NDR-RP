package com.dellivery.ndr.service.tms;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.entity.IdempotencyRecord;
import com.dellivery.ndr.repository.IdempotencyRecordRepository;
import com.dellivery.ndr.service.CodeLookupService;
import com.dellivery.ndr.service.tms.TmsModels.AddressUpdateRequest;
import com.dellivery.ndr.service.tms.TmsModels.OptOutRequest;
import com.dellivery.ndr.service.tms.TmsModels.PaymentModeRequest;
import com.dellivery.ndr.service.tms.TmsModels.PincodeServiceability;
import com.dellivery.ndr.service.tms.TmsModels.ReattemptRequest;
import com.dellivery.ndr.service.tms.TmsModels.RtoRequest;
import com.dellivery.ndr.service.tms.TmsModels.SandboxNdrRequest;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.service.tms.TmsModels.TmsShipment;
import com.dellivery.ndr.service.tms.TmsModels.TmsWebhookRegisterRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

@Slf4j
@Service
public class TmsClient {

    private final RestClient restClient;
    private final String apiKey;
    private final int rateLimitPerMinute;
    private final int max5xxRetries;
    private final long retryInitialBackoffMs;
    private final RedisScratchpadService redis;
    private final IdempotencyRecordRepository idempotencyRepo;
    private final ObjectMapper objectMapper;
    private final CodeLookupService codeLookup;

    @Autowired
    public TmsClient(
            RestClient.Builder restClientBuilder,
            @Value("${app.tms.base-url}") String baseUrl,
            @Value("${app.tms.api-key}") String apiKey,
            @Value("${app.tms.rate-limit-per-minute}") int rateLimitPerMinute,
            @Value("${app.tms.max-5xx-retries}") int max5xxRetries,
            @Value("${app.tms.retry-initial-backoff-ms}") long retryInitialBackoffMs,
            RedisScratchpadService redis,
            IdempotencyRecordRepository idempotencyRepo,
            ObjectMapper objectMapper,
            CodeLookupService codeLookup
    ) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
        this.apiKey = apiKey;
        this.rateLimitPerMinute = rateLimitPerMinute;
        this.max5xxRetries = max5xxRetries;
        this.retryInitialBackoffMs = retryInitialBackoffMs;
        this.redis = redis;
        this.idempotencyRepo = idempotencyRepo;
        this.objectMapper = objectMapper;
        this.codeLookup = codeLookup;
    }

    public Optional<TmsShipment> getShipment(String awb) {
        log.info("[TMS] GET /v1/shipments/{}", awb);
        enforceRateAndCooldown();
        try {
            ResponseEntity<TmsShipment> resp = restClient.get()
                    .uri("/v1/shipments/{awb}", awb)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .toEntity(TmsShipment.class);
            return Optional.ofNullable(resp.getBody());
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                log.info("TMS shipment lookup returned 404 for awb={}", awb);
                return Optional.empty();
            }
            if (ex.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
                recordRetryAfter(ex.getResponseHeaders());
            }
            throw ex;
        }
    }

    public String listNdr() {
        return listNdr("open", 1, 50);
    }

    public String listNdr(String status, int page, int perPage) {
        String safeStatus = (status == null || status.isBlank()) ? "open" : status.trim();
        int safePage = Math.max(1, page);
        int safePerPage = Math.min(100, Math.max(1, perPage));
        log.info("[TMS] GET /v1/ndr status={} page={} perPage={}", safeStatus, safePage, safePerPage);

        int maxRetries = Math.max(0, max5xxRetries);
        long backoffMs = Math.max(10L, retryInitialBackoffMs);
        RuntimeException lastError = null;

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                enforceRateAndCooldown();
                return restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/v1/ndr")
                                .queryParam("status", safeStatus)
                                .queryParam("page", safePage)
                                .queryParam("per_page", safePerPage)
                                .build())
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .retrieve()
                        .body(String.class);
            } catch (HttpStatusCodeException ex) {
                lastError = ex;
                int code = ex.getStatusCode().value();
                if (code == 429) {
                    recordRetryAfter(ex.getResponseHeaders());
                    if (attempt < maxRetries) {
                        sleepMs(Math.min(2000L, redis.getRemainingTmsCooldownMs()));
                        continue;
                    }
                } else if (code >= 500 && attempt < maxRetries) {
                    sleepMs(backoffMs * (1L << attempt));
                    continue;
                }
                throw ex;
            }
        }
        throw lastError != null ? lastError : new IllegalStateException("TMS GET /v1/ndr failed after retries");
    }

    public PincodeServiceability checkPincode(String pincode) {
        log.info("[TMS] GET /v1/pincodes/{}", pincode);
        enforceRateAndCooldown();
        try {
            PincodeServiceability result = restClient.get()
                    .uri("/v1/pincodes/{pincode}", pincode)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .retrieve()
                    .body(PincodeServiceability.class);
            return result != null ? result : new PincodeServiceability(pincode, false, null, null, false, "No response");
        } catch (HttpStatusCodeException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                return new PincodeServiceability(pincode, false, null, null, false, "Pincode not serviceable");
            }
            if (ex.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS) {
                recordRetryAfter(ex.getResponseHeaders());
            }
            throw ex;
        }
    }

    public TmsActionResult reattempt(String awb, ReattemptRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/shipments/" + awb + "/reattempt", "REATTEMPT", awb, req, idempotencyKey);
    }

    public TmsActionResult updateAddress(String awb, AddressUpdateRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/shipments/" + awb + "/address", "ADDRESS_UPDATE", awb, req, idempotencyKey);
    }

    public TmsActionResult changePaymentMode(String awb, PaymentModeRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/shipments/" + awb + "/payment-mode", "PREPAID_SWITCH", awb, req, idempotencyKey);
    }

    private static final ObjectMapper PAYMENT_URL_MAPPER = new ObjectMapper();

    public static String extractPaymentUrl(String jsonBody) {
        if (jsonBody == null || jsonBody.isBlank()) {
            return null;
        }
        try {
            JsonNode root = PAYMENT_URL_MAPPER.readTree(jsonBody);
            String[] keys = {"payment_url", "paymentUrl", "url", "payment_link"};
            for (String k : keys) {
                JsonNode val = root.path(k);
                if (val.isTextual() && !val.asText().isBlank()) {
                    return val.asText().trim();
                }
            }
            JsonNode data = root.path("data");
            if (data.isObject()) {
                for (String k : keys) {
                    JsonNode val = data.path(k);
                    if (val.isTextual() && !val.asText().isBlank()) {
                        return val.asText().trim();
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Could not parse payment URL from TMS response: {}", ex.getMessage());
        }
        return null;
    }

    public TmsActionResult triggerRto(String awb, RtoRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/shipments/" + awb + "/rto", "RTO", awb, req, idempotencyKey);
    }

    public TmsActionResult optOut(String awb, OptOutRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/shipments/" + awb + "/opt-out", "OPT_OUT", awb, req, idempotencyKey);
    }

    public TmsActionResult registerWebhook(TmsWebhookRegisterRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/webhooks", "WEBHOOK_REGISTER", "GLOBAL", req, idempotencyKey);
    }

    public TmsActionResult triggerSandboxNdr(SandboxNdrRequest req, String idempotencyKey) {
        return executeIdempotentPost("/v1/sandbox/ndr", "SANDBOX_NDR", req.awb() == null ? "SANDBOX" : req.awb(), req, idempotencyKey);
    }

    private TmsActionResult executeIdempotentPost(
            String path,
            String operationType,
            String awb,
            Object payload,
            String idempotencyKey
    ) {
        String key = (idempotencyKey == null || idempotencyKey.isBlank())
                ? operationType + "-" + awb + "-" + System.currentTimeMillis()
                : idempotencyKey;

        Optional<IdempotencyRecord> existing = idempotencyRepo.findByIdempotencyKey(key);
        if (existing.isPresent() && "COMPLETED".equals(existing.get().getState())) {
            IdempotencyRecord rec = existing.get();
            log.info("[TMS] Idempotent replay op={} awb={} key={} status={}",
                    operationType, awb, key, rec.getResponseStatus());
            return new TmsActionResult(true, rec.getResponseStatus() == null ? 200 : rec.getResponseStatus(),
                    key, rec.getResponseBody(), true, null);
        }
        log.info("[TMS] POST {} op={} awb={} key={}", path, operationType, awb, key);

        String jsonPayload = serialize(payload);
        IdempotencyRecord record = existing.orElseGet(() -> {
            if (codeLookup != null) {
                codeLookup.ensureOperationType(operationType);
            }
            IdempotencyRecord r = new IdempotencyRecord();
            r.setIdempotencyKey(key);
            r.setOperationType(operationType);
            r.setAwb(awb);
            r.setRequestHash(sha256(jsonPayload));
            r.setState("PENDING");
            return idempotencyRepo.save(r);
        });

        int maxRetries = Math.max(0, max5xxRetries);
        long backoffMs = Math.max(10L, retryInitialBackoffMs);
        Exception lastError = null;

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                enforceRateAndCooldown();
                ResponseEntity<String> resp = restClient.post()
                        .uri(path)
                        .header(HttpHeaders.AUTHORIZATION, bearer())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(jsonPayload)
                        .retrieve()
                        .toEntity(String.class);

                int code = resp.getStatusCode().value();
                record.setResponseStatus(code);
                record.setResponseBody(resp.getBody());
                record.setState("COMPLETED");
                record.setUpdatedAt(Instant.now());
                idempotencyRepo.save(record);
                log.info("[TMS] POST succeeded op={} awb={} key={} status={}", operationType, awb, key, code);
                return new TmsActionResult(true, code, key, resp.getBody(), false, null);
            } catch (HttpStatusCodeException ex) {
                lastError = ex;
                int code = ex.getStatusCode().value();
                if (code == 429) {
                    recordRetryAfter(ex.getResponseHeaders());
                    if (attempt < maxRetries) {
                        sleepMs(Math.min(2000L, redis.getRemainingTmsCooldownMs()));
                        continue;
                    }
                } else if (code >= 500 && attempt < maxRetries) {
                    sleepMs(backoffMs * (1L << attempt));
                    continue;
                }
                record.setResponseStatus(code);
                record.setResponseBody(ex.getResponseBodyAsString());
                record.setState("FAILED");
                record.setUpdatedAt(Instant.now());
                idempotencyRepo.save(record);
                log.warn("[TMS] POST failed op={} awb={} key={} status={} error={}",
                        operationType, awb, key, code, ex.getMessage());
                return new TmsActionResult(false, code, key, ex.getResponseBodyAsString(), false, ex.getMessage());
            } catch (TmsRateLimitException ex) {
                record.setResponseStatus(429);
                record.setState("FAILED");
                record.setUpdatedAt(Instant.now());
                idempotencyRepo.save(record);
                return new TmsActionResult(false, 429, key, null, false, ex.getMessage());
            } catch (Exception ex) {
                lastError = ex;
                if (attempt < maxRetries) {
                    sleepMs(backoffMs * (1L << attempt));
                    continue;
                }
                record.setResponseStatus(503);
                record.setState("FAILED");
                record.setUpdatedAt(Instant.now());
                idempotencyRepo.save(record);
                return new TmsActionResult(false, 503, key, null, false, ex.getMessage());
            }
        }

        return new TmsActionResult(false, 503, key, null, false,
                lastError == null ? "TMS request failed" : lastError.getMessage());
    }

    private void enforceRateAndCooldown() {
        long cooldownMs = redis.getRemainingTmsCooldownMs();
        if (cooldownMs > 0) {
            throw new TmsRateLimitException("TMS cooldown active for " + cooldownMs + "ms (Retry-After)");
        }
        if (!redis.tryConsumeTmsRateLimit(rateLimitPerMinute)) {
            throw new TmsRateLimitException("TMS 30 req/min rate limit exceeded");
        }
    }

    private void recordRetryAfter(HttpHeaders headers) {
        if (headers == null) {
            redis.setTmsCooldownSeconds(1);
            return;
        }
        String retryAfter = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (retryAfter != null) {
            try {
                redis.setTmsCooldownSeconds(Long.parseLong(retryAfter.trim()));
                return;
            } catch (NumberFormatException ignored) {
                // default below
            }
        }
        redis.setTmsCooldownSeconds(1);
    }

    private String bearer() {
        String key = apiKey;
        return "Bearer " + (key == null ? "" : key.trim());
    }

    private String serialize(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize TMS payload", ex);
        }
    }

    public static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return Integer.toHexString(input.hashCode());
        }
    }

    private static void sleepMs(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    public static class TmsRateLimitException extends RuntimeException {
        public TmsRateLimitException(String message) {
            super(message);
        }
    }
}
