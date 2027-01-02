package com.dellivery.ndr.ai;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.entity.AiUsageLog;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.sse.AnalyticsDirtyEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiCostLedgerServiceTest {

    @Test
    void calculatesDecision2ExactUsdCost() {
        AppProperties props = new AppProperties();
        // Default: $0.10 / 1M input tokens
        AiCostLedgerService ledger = new AiCostLedgerService(props, Mockito.mock(AiUsageLogRepository.class));

        // (1200 + 300) * 0.10 / 1_000_000 = 0.00015000 USD
        BigDecimal cost = ledger.calculateDecisionCostUsd(1200, 300);
        assertEquals(new BigDecimal("0.00015000"), cost);
    }

    @Test
    void calculatesFlashLiteExactUsdCostWithCachedAndThinkingTokens() {
        AppProperties props = new AppProperties();
        // Defaults: in=0.30, cached=0.03, out+think=2.50 per 1M
        AiCostLedgerService ledger = new AiCostLedgerService(props, Mockito.mock(AiUsageLogRepository.class));

        // prompt=2000, cached=500 -> nonCached=1500
        // 1500*0.30 + 500*0.03 + (300+100)*2.50 = 450 + 15 + 1000 = 1465 / 1_000_000 = 0.00146500
        BigDecimal cost = ledger.calculateGenerativeCostUsd(2000, 500, 300, 100);
        assertEquals(new BigDecimal("0.00146500"), cost);
    }

    @Test
    void convertsUsdToInrUsingConfiguredRate() {
        AppProperties props = new AppProperties();
        props.getPricing().setUsdToInr(new BigDecimal("85.00"));
        AiCostLedgerService ledger = new AiCostLedgerService(props, Mockito.mock(AiUsageLogRepository.class));

        assertEquals(new BigDecimal("0.1245"), ledger.toInr(new BigDecimal("0.00146500")));
    }

    @Test
    void clampsCachedTokensToPromptTokens() {
        AppProperties props = new AppProperties();
        AiCostLedgerService ledger = new AiCostLedgerService(props, Mockito.mock(AiUsageLogRepository.class));

        // cached > prompt should not yield negative non-cached cost
        // 1000 * 0.03 / 1_000_000 = 0.00003000
        BigDecimal cost = ledger.calculateGenerativeCostUsd(1000, 5000, 0, 0);
        assertEquals(new BigDecimal("0.00003000"), cost);
    }

    @Test
    void publishesAnalyticsDirtyEventWhenUsageRecorded() {
        AppProperties props = new AppProperties();
        AiUsageLogRepository repo = Mockito.mock(AiUsageLogRepository.class);
        when(repo.save(any(AiUsageLog.class))).thenAnswer(inv -> inv.getArgument(0));
        ApplicationEventPublisher publisher = Mockito.mock(ApplicationEventPublisher.class);
        AiCostLedgerService ledger = new AiCostLedgerService(props, repo, null, publisher);

        ledger.recordDecisionUsage(1L, "AWB-1", "CLASSIFY_TURN", 100, 20, false, 45);
        ledger.recordGenerativeUsage(1L, "AWB-1", "GENERATE_REPLY", 200, 50, 40, 0, false, 90);

        ArgumentCaptor<AnalyticsDirtyEvent> captor = ArgumentCaptor.forClass(AnalyticsDirtyEvent.class);
        verify(publisher, Mockito.times(2)).publishEvent(captor.capture());
        assertEquals(AnalyticsDirtyEvent.Reason.AI_USAGE_LOGGED, captor.getAllValues().get(0).reason());
        assertEquals(AnalyticsDirtyEvent.Reason.AI_USAGE_LOGGED, captor.getAllValues().get(1).reason());
    }
}
