package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.ConversationStatus;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.repository.ConversationRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import com.dellivery.ndr.repository.ShipmentRepository;
import com.dellivery.ndr.safety.TemplateCatalogService;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@SpringBootTest
@ActiveProfiles("test")
class SlaReminderSchedulerTest {

    @Autowired private NdrIngestionService ingestionService;
    @Autowired private ConversationRepository conversationRepo;
    @Autowired private ShipmentRepository shipmentRepo;
    @Autowired private MessageRepository messageRepo;
    @Autowired private ShipmentEventRepository eventRepo;
    @Autowired private TemplateCatalogService templates;

    private String uniqueAwb() {
        return "SLA-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private void ingestActiveNdr(String awb) {
        ingestionService.ingestNdrCreated(new NdrWebhookPayload(
                "evt-" + awb, awb, "WAKEFIT", "Wakefit",
                "Test User", "9876543210", "en", "COD", new BigDecimal("1299.00"),
                1, "CUSTOMER_UNAVAILABLE", "Door locked", "560034", "Bengaluru", "Karnataka"
        ));
    }

    private AppProperties loadDevProfileSlaProps() throws IOException {
        Properties raw = new Properties();
        try (InputStream in = new ClassPathResource("application-dev.properties").getInputStream()) {
            raw.load(in);
        }
        AppProperties devProps = new AppProperties();
        String reminder = raw.getProperty("app.ndr.sla.reminder-delay-minutes");
        String escalation = raw.getProperty("app.ndr.sla.escalation-delay-minutes");
        if (reminder != null) {
            devProps.getNdr().getSla().setReminderDelayMinutes(Integer.parseInt(reminder.trim()));
        }
        if (escalation != null) {
            devProps.getNdr().getSla().setEscalationDelayMinutes(Integer.parseInt(escalation.trim()));
        }
        return devProps;
    }

    @Test
    void devProfileDoesNotMassEscalateActiveShipmentsAfterTenMinutesIdle() throws IOException {
        String awb1 = uniqueAwb();
        String awb2 = uniqueAwb();
        ingestActiveNdr(awb1);
        ingestActiveNdr(awb2);

        AppProperties devProps = loadDevProfileSlaProps();
        SlaReminderScheduler scheduler = new SlaReminderScheduler(
                conversationRepo, shipmentRepo, messageRepo, eventRepo, templates, devProps);

        Instant tenMinutesLater = Instant.now().plus(Duration.ofMinutes(10));
        // Two passes mirror the 30s tick: first pass could send reminder, second could escalate
        scheduler.evaluateAll(tenMinutesLater);
        scheduler.evaluateAll(tenMinutesLater.plus(Duration.ofMinutes(10)));

        Conversation conv1 = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb1).orElseThrow();
        Conversation conv2 = conversationRepo.findFirstByAwbOrderByCreatedAtDesc(awb2).orElseThrow();
        Shipment ship1 = shipmentRepo.findByAwb(awb1).orElseThrow();
        Shipment ship2 = shipmentRepo.findByAwb(awb2).orElseThrow();

        assertFalse(conv1.isSlaReminderSent(), "dev profile should not fire SLA reminder after 10 min");
        assertFalse(conv2.isSlaReminderSent(), "dev profile should not fire SLA reminder after 10 min");
        assertEquals(ConversationStatus.WAITING_FOR_CUSTOMER, conv1.getStatus());
        assertEquals(ConversationStatus.WAITING_FOR_CUSTOMER, conv2.getStatus());
        assertEquals("NDR_OPEN", ship1.getStatus());
        assertEquals("NDR_OPEN", ship2.getStatus());
    }
}
