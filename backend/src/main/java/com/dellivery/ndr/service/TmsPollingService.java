package com.dellivery.ndr.service;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.service.NdrPayloadParser.ParsedNdr;
import com.dellivery.ndr.service.NdrPayloadParser.ParsedPage;
import com.dellivery.ndr.service.NdrQueueService.BatchEnqueueResult;
import com.dellivery.ndr.service.NdrQueueService.EnqueueCandidate;
import com.dellivery.ndr.tms.TmsClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class TmsPollingService {

    private static final Logger log = LoggerFactory.getLogger(TmsPollingService.class);
    private static final int DEFAULT_PER_PAGE = 50;
    private static final int MAX_ENQUEUED_PER_SYNC = 50;
    private static final int MAX_PAGES_PER_SYNC = 20;

    private final TmsClient tmsClient;
    private final NdrQueueService queueService;
    private final NdrPayloadParser parser;
    private final AppProperties props;

    public TmsPollingService(
            TmsClient tmsClient,
            NdrQueueService queueService,
            ObjectMapper objectMapper,
            AppProperties props
    ) {
        this.tmsClient = tmsClient;
        this.queueService = queueService;
        this.parser = new NdrPayloadParser(objectMapper);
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

    public SyncResult syncFromTms(String source) {
        log.info("[TMS_POLL] Triggered syncFromTms source={}", source);
        int fetched = 0;
        int enqueued = 0;
        int duplicates = 0;
        Integer page = 1;
        int pagesRead = 0;

        while (page != null && pagesRead < MAX_PAGES_PER_SYNC && enqueued < MAX_ENQUEUED_PER_SYNC) {
            String raw = tmsClient.listNdr("open", page, DEFAULT_PER_PAGE);
            ParsedPage parsedPage = parser.parseFeedPage(raw);
            List<EnqueueCandidate> candidates = parsedPage.items().stream()
                    .map(item -> new EnqueueCandidate(item.payload(), item.ndrId()))
                    .toList();
            BatchEnqueueResult batch = queueService.enqueueBatch(candidates, source, MAX_ENQUEUED_PER_SYNC - enqueued);
            fetched += batch.fetched();
            enqueued += batch.enqueued();
            duplicates += batch.duplicates();
            page = parsedPage.nextPage();
            pagesRead++;
        }
        SyncResult result = new SyncResult(fetched, enqueued, duplicates, source, Instant.now());
        log.info("[TMS_POLL] Finished syncFromTms source={} pages={} fetched={} enqueued={} duplicates={}",
                source, pagesRead, fetched, enqueued, duplicates);
        return result;
    }

    public record SyncResult(
            int fetched,
            int enqueued,
            int duplicates,
            String source,
            Instant syncedAt
    ) {}
}
