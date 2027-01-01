package com.dellivery.ndr.controller;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.service.NdrIngestionService;
import com.dellivery.ndr.service.OpsAnalyticsService;
import com.dellivery.ndr.service.OpsShipmentService;
import com.dellivery.ndr.service.OpsShipmentService.ManualReplyResult;
import com.dellivery.ndr.service.SlaReminderScheduler;
import com.dellivery.ndr.service.tms.TmsClient;
import com.dellivery.ndr.service.tms.TmsModels.SandboxNdrRequest;
import com.dellivery.ndr.service.tms.TmsModels.TmsActionResult;
import com.dellivery.ndr.service.tms.TmsModels.TmsWebhookRegisterRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpsControllerTest {

    @Test
    void triggerDemoSandboxNdrSendsCanonicalReasonToTmsAndPreservesRawReasonForIngestionAudit() {
        NdrIngestionService ingestionService = mock(NdrIngestionService.class);
        TmsClient tmsClient = mock(TmsClient.class);
        OpsController controller = new OpsController(
                mock(OpsShipmentService.class),
                mock(OpsAnalyticsService.class),
                ingestionService,
                mock(SlaReminderScheduler.class),
                tmsClient,
                new AppProperties(),
                null
        );
        when(ingestionService.ingestNdrCreated(any()))
                .thenReturn(new NdrIngestionService.IngestionResult(false, "AWB-DEMO-1", 1L, "WAITING_FOR_CUSTOMER", "ok"));

        controller.triggerDemoSandboxNdr(new OpsController.DemoNdrRequest(
                "AWB-DEMO-1", "WAKEFIT", "Wakefit", "Dev", "9876543210", "en",
                new BigDecimal("999.00"), 1, "DOOR_LOCKED", "Door locked", "560034", "Bengaluru", "Karnataka"
        ));

        ArgumentCaptor<SandboxNdrRequest> tmsCaptor = ArgumentCaptor.forClass(SandboxNdrRequest.class);
        verify(tmsClient).triggerSandboxNdr(tmsCaptor.capture(), eq("SANDBOX-AWB-DEMO-1-A1"));
        assertEquals("OTHERS_REASON", tmsCaptor.getValue().reasonCode());

        ArgumentCaptor<NdrIngestionService.NdrWebhookPayload> captor =
                ArgumentCaptor.forClass(NdrIngestionService.NdrWebhookPayload.class);
        verify(ingestionService).ingestNdrCreated(captor.capture());
        assertEquals("DOOR_LOCKED", captor.getValue().reasonCode());
    }

    @Test
    @SuppressWarnings("unchecked")
    void registerWebhookNormalizesBareHostAndFullUrlAndUsesDeterministicIdempotencyKey() {
        TmsClient tmsClient = mock(TmsClient.class);
        AppProperties props = new AppProperties();
        props.getTms().setWebhookPublicUrl("https://my-app.onrender.com/");
        Environment env = mock(Environment.class);
        when(env.getActiveProfiles()).thenReturn(new String[]{"prod"});
        when(tmsClient.registerWebhook(any(), any()))
                .thenReturn(new TmsActionResult(true, 200, "WEBHOOK-REGISTER-test", "{\"ok\":true}", false, null));

        OpsController controller = new OpsController(
                mock(OpsShipmentService.class),
                mock(OpsAnalyticsService.class),
                mock(NdrIngestionService.class),
                mock(SlaReminderScheduler.class),
                tmsClient,
                props,
                env
        );

        ResponseEntity<?> r1 = controller.registerWebhook(null);
        assertEquals(200, r1.getStatusCode().value());
        Map<String, Object> body1 = (Map<String, Object>) r1.getBody();
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", body1.get("callbackUrl"));
        assertEquals(true, body1.get("success"));

        ResponseEntity<?> r2 = controller.registerWebhook(
                new OpsController.WebhookRegisterRequest("https://my-app.onrender.com/v1/webhooks/ndr/", null, null));
        assertEquals(200, r2.getStatusCode().value());
        Map<String, Object> body2 = (Map<String, Object>) r2.getBody();
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", body2.get("callbackUrl"));

        ArgumentCaptor<TmsWebhookRegisterRequest> reqCaptor = ArgumentCaptor.forClass(TmsWebhookRegisterRequest.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(tmsClient, times(2)).registerWebhook(reqCaptor.capture(), keyCaptor.capture());
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", reqCaptor.getAllValues().get(0).url());
        assertEquals("https://my-app.onrender.com/v1/webhooks/ndr", reqCaptor.getAllValues().get(1).url());
        assertEquals(keyCaptor.getAllValues().get(0), keyCaptor.getAllValues().get(1));
    }

    @Test
    void registerWebhookRejectsNonHttpsInProd() {
        Environment env = mock(Environment.class);
        when(env.getActiveProfiles()).thenReturn(new String[]{"prod"});
        OpsController controller = new OpsController(
                mock(OpsShipmentService.class),
                mock(OpsAnalyticsService.class),
                mock(NdrIngestionService.class),
                mock(SlaReminderScheduler.class),
                mock(TmsClient.class),
                new AppProperties(),
                env
        );

        ResponseEntity<?> httpInProd = controller.registerWebhook(
                new OpsController.WebhookRegisterRequest("http://localhost:8080", null, null));
        assertEquals(400, httpInProd.getStatusCode().value());
    }

    @Test
    void sendManualReplyMapsSealedResultsToHttpStatusCodes() {
        OpsShipmentService shipmentService = mock(OpsShipmentService.class);
        OpsController controller = new OpsController(
                shipmentService,
                mock(OpsAnalyticsService.class),
                mock(NdrIngestionService.class),
                mock(SlaReminderScheduler.class),
                mock(TmsClient.class),
                new AppProperties(),
                null
        );

        when(shipmentService.sendManualReply(1L, "hi")).thenReturn(new ManualReplyResult.NotFound());
        when(shipmentService.sendManualReply(2L, "hi")).thenReturn(new ManualReplyResult.OptedOut("opted out"));
        when(shipmentService.sendManualReply(3L, "")).thenReturn(new ManualReplyResult.Invalid("text required"));

        assertEquals(404, controller.sendManualReply(1L, Map.of("text", "hi")).getStatusCode().value());
        assertEquals(409, controller.sendManualReply(2L, Map.of("text", "hi")).getStatusCode().value());
        assertEquals(400, controller.sendManualReply(3L, Map.of("text", "")).getStatusCode().value());
    }
}
