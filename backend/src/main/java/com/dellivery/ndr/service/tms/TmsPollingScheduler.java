package com.dellivery.ndr.service.tms;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Disabled by default and forced off in production (Render is strictly webhook-only).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.tms.polling.enabled", havingValue = "true")
public class TmsPollingScheduler {

    private final TmsClient tmsClient;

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
