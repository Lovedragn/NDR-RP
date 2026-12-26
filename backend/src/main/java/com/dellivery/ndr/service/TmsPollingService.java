package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.dellivery.ndr.service.NdrQueueService.EnqueueResult;
import com.dellivery.ndr.tms.TmsClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class TmsPollingService {

    private static final Logger log = LoggerFactory.getLogger(TmsPollingService.class);

    private final TmsClient tmsClient;
    private final NdrQueueService queueService;
    private final ObjectMapper objectMapper;
    private final AppProperties props;

    public TmsPollingService(
            TmsClient tmsClient,
            NdrQueueService queueService,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this.tmsClient = tmsClient;
        this.queueService = queueService;
        this.objectMapper = objectMapper;
        this.props = props;
    }

    @Scheduled(fixedDelayString = "${app.tms.polling.interval-ms:60000}")
    public void scheduledPoll() {
        if (!props.getTms().getPolling().isEnabled()) {
            return;
        }
        if (queueService.isPaused()) {
            log.debug("Skipping automatic TMS poll because NDR Intake Pause is active");
            return;
        }
        try {
            SyncResult res = syncFromTms("POLL");
            if (res.enqueued() > 0) {
                log.info("Automatic TMS poll enqueued {} new NDR(s) ({} duplicates, {} fetched)",
                        res.enqueued(), res.duplicates(), res.fetched());
            }
        } catch (Exception ex) {
            log.warn("Automatic TMS poll failed: {}", ex.getMessage());
        }
    }

    private static final int DEFAULT_PER_PAGE = 50;
    private static final int MAX_ENQUEUED_PER_SYNC = 50;
    private static final int MAX_PAGES_PER_SYNC = 20;

    public SyncResult syncFromTms(String source) {
        int fetched = 0;
        int enqueued = 0;
        int duplicates = 0;
        Integer page = 1;
        int pagesRead = 0;

        while (page != null && pagesRead < MAX_PAGES_PER_SYNC && enqueued < MAX_ENQUEUED_PER_SYNC) {
            String raw = tmsClient.listNdr("open", page, DEFAULT_PER_PAGE);
            ParsedPage parsedPage = parseNdrPage(raw);
            for (ParsedNdr item : parsedPage.items()) {
                fetched++;
                EnqueueResult r = queueService.enqueue(item.payload(), source, item.ndrId());
                if (r.queued()) {
                    enqueued++;
                    if (enqueued >= MAX_ENQUEUED_PER_SYNC) {
                        break;
                    }
                } else {
                    duplicates++;
                }
            }
            page = parsedPage.nextPage();
            pagesRead++;
        }
        return new SyncResult(fetched, enqueued, duplicates, source, Instant.now());
    }

    private ParsedPage parseNdrPage(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ParsedPage(List.of(), null);
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode arr = null;
            if (root.isArray()) {
                arr = root;
            } else if (root.has("items") && root.get("items").isArray()) {
                arr = root.get("items");
            } else if (root.has("data") && root.get("data").isArray()) {
                arr = root.get("data");
            } else if (root.has("ndrs") && root.get("ndrs").isArray()) {
                arr = root.get("ndrs");
            } else if (root.has("results") && root.get("results").isArray()) {
                arr = root.get("results");
            }
            if (arr == null) {
                return new ParsedPage(List.of(), null);
            }

            List<ParsedNdr> parsed = new ArrayList<>();
            for (JsonNode n : arr) {
                String awb = text(n, "awb", "shipment_awb", "tracking_number");
                if (awb == null || awb.isBlank()) {
                    continue;
                }
                String eventId = text(n, "event_id", "eventId");
                String ndrId = text(n, "ndr_id", "ndrId", "id");
                String brandCode = text(n, "brand_code", "brandCode", "brand");
                String brandName = text(n, "brand_name", "brandName");
                String customerName = text(n, "customer_name", "customerName");
                String customerPhone = text(n, "customer_phone", "customerPhone", "phone");
                String preferredLanguage = text(n, "preferred_language", "preferredLanguage", "language");
                String paymentMode = text(n, "payment_mode", "paymentMode");
                BigDecimal codAmount = decimal(n, "cod_amount", "codAmount");
                Integer attemptNo = integer(n, "attempt_no", "attemptNo", "attempt");
                String reasonCode = text(n, "reason_code", "reasonCode", "reason");
                String courierRemark = text(n, "courier_remark", "courierRemark", "remark");
                String pincode = text(n, "pincode", "postal_code", "zip");
                String city = text(n, "city");
                String state = text(n, "state");

                NdrWebhookPayload payload = new NdrWebhookPayload(
                        eventId,
                        awb,
                        brandCode,
                        brandName,
                        customerName,
                        customerPhone,
                        preferredLanguage,
                        paymentMode,
                        codAmount,
                        attemptNo == null ? 1 : attemptNo,
                        reasonCode,
                        courierRemark,
                        pincode,
                        city,
                        state
                );
                parsed.add(new ParsedNdr(payload, ndrId));
            }

            Integer nextPage = null;
            if (root.isObject() && root.has("next_page") && !root.get("next_page").isNull()) {
                JsonNode np = root.get("next_page");
                if (np.isNumber()) {
                    nextPage = np.asInt();
                } else {
                    try {
                        nextPage = Integer.parseInt(np.asText().trim());
                    } catch (NumberFormatException ignored) {
                        nextPage = null;
                    }
                }
            }
            return new ParsedPage(parsed, nextPage);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse TMS NDR feed response", ex);
        }
    }

    private static String text(JsonNode node, String... fields) {
        for (String f : fields) {
            JsonNode v = node.get(f);
            if (v != null && !v.isNull()) {
                String s = v.asText();
                if (s != null && !s.isBlank()) {
                    return s.trim();
                }
            }
        }
        return null;
    }

    private static Integer integer(JsonNode node, String... fields) {
        for (String f : fields) {
            JsonNode v = node.get(f);
            if (v != null && !v.isNull()) {
                if (v.isNumber()) return v.asInt();
                try {
                    return Integer.parseInt(v.asText().trim());
                } catch (NumberFormatException ignored) {
                    // try next
                }
            }
        }
        return null;
    }

    private static BigDecimal decimal(JsonNode node, String... fields) {
        for (String f : fields) {
            JsonNode v = node.get(f);
            if (v != null && !v.isNull()) {
                if (v.isNumber()) return v.decimalValue();
                try {
                    return new BigDecimal(v.asText().trim());
                } catch (NumberFormatException ignored) {
                    // try next
                }
            }
        }
        return null;
    }

    private record ParsedNdr(NdrWebhookPayload payload, String ndrId) {}
    private record ParsedPage(List<ParsedNdr> items, Integer nextPage) {}

    public record SyncResult(
            int fetched,
            int enqueued,
            int duplicates,
            String source,
            Instant syncedAt
    ) {}
}
