package com.dellivery.ndr.tms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Disabled by default and forced off in production (Render is strictly webhook-only).
 */
@Component
@ConditionalOnProperty(name = "app.tms.polling.enabled", havingValue = "true")
public class TmsPollingScheduler {

    private static final Logger log = LoggerFactory.getLogger(TmsPollingScheduler.class);
    private final TmsClient tmsClient;

    public TmsPollingScheduler(TmsClient tmsClient) {
        this.tmsClient = tmsClient;
    }

    @Scheduled(fixedDelayString = "${app.tms.polling.interval-ms:60000}")
    public void pollNdr() {
        try {
            String resp = tmsClient.listNdr();
            log.debug("Local dev TMS NDR poll succeeded ({} chars)", resp == null ? 0 : resp.length());
        } catch (Exception ex) {
            log.warn("Local dev TMS NDR poll skipped: {}", ex.getMessage());
        }
    }
}
