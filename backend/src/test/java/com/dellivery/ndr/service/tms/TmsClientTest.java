package com.dellivery.ndr.service.tms;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.IdempotencyRecord;
import com.dellivery.ndr.repository.IdempotencyRecordRepository;
import com.dellivery.ndr.service.tms.TmsModels.PaymentModeRequest;
import com.dellivery.ndr.service.tms.TmsModels.ReattemptRequest;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.service.tms.TmsModels.TmsWebhookRegisterRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TmsClientTest {

    private AppProperties props;
    private MockRestServiceServer mockServer;
    private TmsClient tmsClient;
    private Map<String, IdempotencyRecord> store;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        props = new AppProperties();
        props.getTms().setBaseUrl("https://tms.test");
        props.getTms().setApiKey("secret-bearer-token");
        props.getTms().setMax5xxRetries(2);
        props.getTms().setRetryInitialBackoffMs(10);
        props.getRedis().setEnabled(false);

        ObjectProvider<StringRedisTemplate> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);
        RedisScratchpadService redis = new RedisScratchpadService(props, emptyProvider);

        store = new ConcurrentHashMap<>();
        IdempotencyRecordRepository repo = mock(IdempotencyRecordRepository.class);
        when(repo.findByIdempotencyKey(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
        when(repo.save(any(IdempotencyRecord.class))).thenAnswer(inv -> {
            IdempotencyRecord r = inv.getArgument(0);
            store.put(r.getIdempotencyKey(), r);
            return r;
        });

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        tmsClient = new TmsClient(builder, props, redis, repo, new ObjectMapper());
    }

    @Test
    void sendsBearerAuthAndHandles404Safely() {
        mockServer.expect(requestTo("https://tms.test/v1/shipments/AWB404"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer secret-bearer-token"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertTrue(tmsClient.getShipment("AWB404").isEmpty());
        mockServer.verify();
    }

    @Test
    void reusesIdempotencyKeyAndReplaysCompletedWrite() {
        mockServer.expect(requestTo("https://tms.test/v1/shipments/AWB1/reattempt"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer secret-bearer-token"))
                .andExpect(header("Idempotency-Key", "KEY-REATTEMPT-1"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.date").value("2026-12-26"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.slot").value("morning"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.note").value("ok"))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        TmsActionResult first = tmsClient.reattempt("AWB1", new ReattemptRequest("2026-12-26", "morning", "ok"), "KEY-REATTEMPT-1");
        assertTrue(first.success());
        assertFalse(first.replayedFromIdempotency());

        // Second call replays from DB without hitting TMS again
        TmsActionResult second = tmsClient.reattempt("AWB1", new ReattemptRequest("2026-12-26", "morning", "ok"), "KEY-REATTEMPT-1");
        assertTrue(second.success());
        assertTrue(second.replayedFromIdempotency());
        assertEquals("KEY-REATTEMPT-1", second.idempotencyKey());
        mockServer.verify();
    }

    @Test
    void retriesTransient5xxWithSameIdempotencyKey() {
        mockServer.expect(requestTo("https://tms.test/v1/shipments/AWB5/reattempt"))
                .andExpect(header("Idempotency-Key", "KEY-RETRY-5XX"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        mockServer.expect(requestTo("https://tms.test/v1/shipments/AWB5/reattempt"))
                .andExpect(header("Idempotency-Key", "KEY-RETRY-5XX"))
                .andRespond(withSuccess("{\"retried\":true}", MediaType.APPLICATION_JSON));

        TmsActionResult res = tmsClient.reattempt("AWB5", new ReattemptRequest("2026-12-26", "evening", ""), "KEY-RETRY-5XX");
        assertTrue(res.success());
        mockServer.verify();
    }

    @Test
    void honors429RetryAfterCooldownAnd30PerMinLimit() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "5");
        mockServer.expect(requestTo("https://tms.test/v1/ndr?status=open&page=1&per_page=50"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));

        assertThrows(Exception.class, () -> tmsClient.listNdr());
        assertThrows(TmsClient.TmsRateLimitException.class, () -> tmsClient.listNdr());
        mockServer.verify();
    }

    @Test
    void failsFastOnActiveCooldownDuringIdempotentPostWithoutRetrying() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "5");
        mockServer.expect(requestTo("https://tms.test/v1/ndr?status=open&page=1&per_page=50"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).headers(headers));
        assertThrows(Exception.class, () -> tmsClient.listNdr());

        long start = System.currentTimeMillis();
        TmsActionResult res = tmsClient.reattempt("AWB9", new ReattemptRequest("2026-12-26", "morning", "ok"), "KEY-COOLDOWN-1");
        long elapsed = System.currentTimeMillis() - start;

        assertFalse(res.success());
        assertEquals(429, res.statusCode());
        assertTrue(res.errorMessage().contains("cooldown"));
        assertTrue(elapsed < 500, "Expected fail-fast without retry backoff, took " + elapsed + "ms");
        mockServer.verify();
    }

    @Test
    void paymentModeRequestSerializesModeFieldInsteadOfPaymentMode() {
        mockServer.expect(requestTo("https://tms.test/v1/shipments/AWB77/payment-mode"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer secret-bearer-token"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .json("{\"mode\":\"prepaid\"}", true))
                .andRespond(withSuccess("{\"data\":{\"payment_url\":\"https://pay.test/AWB77\"}}", MediaType.APPLICATION_JSON));

        TmsActionResult res = tmsClient.changePaymentMode("AWB77", new PaymentModeRequest("prepaid"), "KEY-PREPAID-77");
        assertTrue(res.success());
        assertEquals("https://pay.test/AWB77", tmsClient.extractPaymentUrl(res.body()));
        mockServer.verify();
    }

    @Test
    void extractsPaymentUrlFromSupportedResponseShapes() {
        assertEquals("https://pay.test/1", tmsClient.extractPaymentUrl("{\"payment_url\":\"https://pay.test/1\"}"));
        assertEquals("https://pay.test/2", tmsClient.extractPaymentUrl("{\"paymentUrl\":\"https://pay.test/2\"}"));
        assertEquals("https://pay.test/3", tmsClient.extractPaymentUrl("{\"url\":\"https://pay.test/3\"}"));
        assertEquals("https://pay.test/4", tmsClient.extractPaymentUrl("{\"payment_link\":\"https://pay.test/4\"}"));
        assertEquals("https://pay.test/5", tmsClient.extractPaymentUrl("{\"data\":{\"payment_url\":\"https://pay.test/5\"}}"));
        assertEquals(null, tmsClient.extractPaymentUrl("{\"status\":\"ok\"}"));
    }

    @Test
    void registerWebhookSendsBearerAuthAndIdempotencyKey() {
        mockServer.expect(requestTo("https://tms.test/v1/webhooks"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer secret-bearer-token"))
                .andExpect(header("Idempotency-Key", "WEBHOOK-REGISTER-abc"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .json("{\"url\":\"https://my-app.onrender.com/v1/webhooks/ndr\",\"events\":[\"ndr.created\"],\"metadata\":{\"source\":\"dellivery-ndr-rescue\"}}", true))
                .andRespond(withSuccess("{\"id\":\"wh_1\"}", MediaType.APPLICATION_JSON));

        TmsActionResult res = tmsClient.registerWebhook(
                new TmsWebhookRegisterRequest(
                        "https://my-app.onrender.com/v1/webhooks/ndr",
                        new String[]{"ndr.created"},
                        Map.of("source", "dellivery-ndr-rescue")
                ),
                "WEBHOOK-REGISTER-abc"
        );
        assertTrue(res.success());
        assertEquals(200, res.statusCode());
        mockServer.verify();
    }
}
