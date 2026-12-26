package com.dellivery.ndr.api;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WebhookControllerTest {

    private NdrQueueService queueService;
    private AppProperties props;
    private WebhookController controller;

    @BeforeEach
    void setUp() {
        queueService = mock(NdrQueueService.class);
        props = new AppProperties();
        controller = new WebhookController(queueService, props, new ObjectMapper());
        when(queueService.enqueue(any(), any(), any()))
                .thenReturn(new EnqueueResult(true, "queued", "evt-1", "AWB-1", "QUEUED"));
    }

    @Test
    void acceptsFlatJsonPayloadWhenSecretIsBlank() {
        String json = """
                {
                  "event_id": "evt-flat-1",
                  "ndr_id": "ndr-1",
                  "awb": "AWB-FLAT-1",
                  "brand_code": "WAKEFIT",
                  "customer_name": "Aarav",
                  "customer_phone": "9876543210",
                  "cod_amount": 1499.00,
                  "attempt_no": 1,
                  "reason_code": "ADDRESS_ISSUE",
                  "pincode": "560034"
                }
                """;

        ResponseEntity<EnqueueResult> resp = controller.onNdrCreatedRaw(
                json.getBytes(StandardCharsets.UTF_8), null, null, null);

        assertEquals(202, resp.getStatusCode().value());
        assertNotNull(resp.getBody());

        ArgumentCaptor<NdrWebhookPayload> captor = ArgumentCaptor.forClass(NdrWebhookPayload.class);
        verify(queueService).enqueue(captor.capture(), eq("WEBHOOK"), eq("ndr-1"));
        NdrWebhookPayload p = captor.getValue();
        assertEquals("evt-flat-1", p.eventId());
        assertEquals("AWB-FLAT-1", p.awb());
        assertEquals("WAKEFIT", p.brandCode());
        assertEquals("Aarav", p.customerName());
        assertEquals(0, new BigDecimal("1499.00").compareTo(p.codAmount()));
        assertEquals(1, p.attemptNo());
        assertEquals("ADDRESS_ISSUE", p.reasonCode());
        assertEquals("560034", p.pincode());
    }

    @Test
    void unwrapsNestedTmsEnvelopePayload() {
        String json = """
                {
                  "event": "ndr.created",
                  "event_id": "evt-nested-1",
                  "data": {
                    "ndr_id": "ndr-nested-9",
                    "attempt_no": 2,
                    "reason_code": "COD_NOT_READY",
                    "courier_remark": "Cash not ready",
                    "shipment": {
                      "awb": "AWB-NEST-9",
                      "brand_code": "BOAT",
                      "brand_name": "boAt",
                      "payment_mode": "COD",
                      "cod_amount": 999.50
                    },
                    "customer": {
                      "name": "Riya",
                      "phone": "9988776655",
                      "preferred_language": "hi",
                      "address": {
                        "pincode": "110001",
                        "city": "New Delhi",
                        "state": "Delhi"
                      }
                    }
                  }
                }
                """;

        ResponseEntity<EnqueueResult> resp = controller.onNdrCreatedRaw(
                json.getBytes(StandardCharsets.UTF_8), null, null, null);

        assertEquals(202, resp.getStatusCode().value());

        ArgumentCaptor<NdrWebhookPayload> captor = ArgumentCaptor.forClass(NdrWebhookPayload.class);
        verify(queueService).enqueue(captor.capture(), eq("WEBHOOK"), eq("ndr-nested-9"));
        NdrWebhookPayload p = captor.getValue();
        assertEquals("evt-nested-1", p.eventId());
        assertEquals("AWB-NEST-9", p.awb());
        assertEquals("BOAT", p.brandCode());
        assertEquals("boAt", p.brandName());
        assertEquals("Riya", p.customerName());
        assertEquals("9988776655", p.customerPhone());
        assertEquals("hi", p.preferredLanguage());
        assertEquals("COD", p.paymentMode());
        assertEquals(0, new BigDecimal("999.50").compareTo(p.codAmount()));
        assertEquals(2, p.attemptNo());
        assertEquals("COD_NOT_READY", p.reasonCode());
        assertEquals("110001", p.pincode());
        assertEquals("New Delhi", p.city());
        assertEquals("Delhi", p.state());
    }

    @Test
    void returns400ForMalformedJsonOrMissingAwb() {
        ResponseEntity<EnqueueResult> emptyBody = controller.onNdrCreatedRaw(
                new byte[0], null, null, null);
        assertEquals(400, emptyBody.getStatusCode().value());

        ResponseEntity<EnqueueResult> badJson = controller.onNdrCreatedRaw(
                "{not-json".getBytes(StandardCharsets.UTF_8), null, null, null);
        assertEquals(400, badJson.getStatusCode().value());

        ResponseEntity<EnqueueResult> missingAwb = controller.onNdrCreatedRaw(
                "{\"event_id\":\"evt-no-awb\"}".getBytes(StandardCharsets.UTF_8), null, null, null);
        assertEquals(400, missingAwb.getStatusCode().value());

        ResponseEntity<EnqueueResult> blankAwb = controller.onNdrCreatedRaw(
                "{\"awb\":\"   \"}".getBytes(StandardCharsets.UTF_8), null, null, null);
        assertEquals(400, blankAwb.getStatusCode().value());

        verify(queueService, never()).enqueue(any(), any(), any());
    }

    @Test
    void prefersNestedNdrIdOverGenericRootId() {
        String json = """
                {
                  "id": "evt-wrapper-id",
                  "data": {
                    "ndr_id": "ndr-real-456",
                    "awb": "AWB-PREC-1"
                  }
                }
                """;

        ResponseEntity<EnqueueResult> resp = controller.onNdrCreatedRaw(
                json.getBytes(StandardCharsets.UTF_8), null, null, null);
        assertEquals(202, resp.getStatusCode().value());
        verify(queueService).enqueue(any(NdrWebhookPayload.class), eq("WEBHOOK"), eq("ndr-real-456"));
    }

    @Test
    void enforcesHmacSignatureAndSharedSecretWhenConfigured() throws Exception {
        props.getTms().setWebhookSecret("super-secret");
        byte[] raw = "{\"awb\":\"AWB-SEC-1\",\"attempt_no\":1}".getBytes(StandardCharsets.UTF_8);
        String hmac = computeHmac("super-secret", raw);

        // Missing auth -> 401 and no enqueue
        assertEquals(401, controller.onNdrCreatedRaw(raw, null, null, null).getStatusCode().value());
        // Wrong secret -> 401 and no enqueue
        assertEquals(401, controller.onNdrCreatedRaw(raw, null, null, "wrong").getStatusCode().value());
        // Wrong HMAC -> 401 and no enqueue
        assertEquals(401, controller.onNdrCreatedRaw(raw, "deadbeef", null, null).getStatusCode().value());
        verify(queueService, never()).enqueue(any(), any(), any());

        // Valid raw hex X-TMS-Signature -> 202
        assertEquals(202, controller.onNdrCreatedRaw(raw, hmac, null, null).getStatusCode().value());
        // Valid sha256= prefixed X-TMS-Signature -> 202
        assertEquals(202, controller.onNdrCreatedRaw(raw, "sha256=" + hmac, null, null).getStatusCode().value());
        // Valid X-Webhook-Signature -> 202
        assertEquals(202, controller.onNdrCreatedRaw(raw, null, hmac, null).getStatusCode().value());
        // Valid X-Webhook-Signature even when X-TMS-Signature is stale/invalid -> 202
        assertEquals(202, controller.onNdrCreatedRaw(raw, "bad-sig", hmac, null).getStatusCode().value());
        // Valid X-Webhook-Secret -> 202
        assertEquals(202, controller.onNdrCreatedRaw(raw, null, null, "super-secret").getStatusCode().value());
    }

    private static String computeHmac(String secret, byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data));
    }
}
