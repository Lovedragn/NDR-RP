package com.dellivery.ndr.ai;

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

    private AiCostLedgerService createLedger(AiUsageLogRepository repo, ApplicationEventPublisher publisher) {
        return new AiCostLedgerService(
                repo, null, publisher,
                "gemini-decision-2", "gemini-3.5-flash-lite",
                new BigDecimal("0.10"), new BigDecimal("0.30"),
                new BigDecimal("0.03"), new BigDecimal("2.50"),
                new BigDecimal("85.00")
        );
    }

    @Test
    void calculatesDecision2ExactUsdCost() {
        // Default: $0.10 / 1M input tokens
        AiCostLedgerService ledger = createLedger(Mockito.mock(AiUsageLogRepository.class), null);

        // (1200 + 300) * 0.10 / 1_000_000 = 0.00015000 USD
        BigDecimal cost = ledger.calculateDecisionCostUsd(1200, 300);
        assertEquals(new BigDecimal("0.00015000"), cost);
    }

    @Test
    void calculatesFlashLiteExactUsdCostWithCachedAndThinkingTokens() {
        // Defaults: in=0.30, cached=0.03, out+think=2.50 per 1M
        AiCostLedgerService ledger = createLedger(Mockito.mock(AiUsageLogRepository.class), null);

        // prompt=2000, cached=500 -> nonCached=1500
        // 1500*0.30 + 500*0.03 + (300+100)*2.50 = 450 + 15 + 1000 = 1465 / 1_000_000 = 0.00146500
        BigDecimal cost = ledger.calculateGenerativeCostUsd(2000, 500, 300, 100);
        assertEquals(new BigDecimal("0.00146500"), cost);
    }

    @Test
    void convertsUsdToInrUsingConfiguredRate() {
        AiCostLedgerService ledger = createLedger(Mockito.mock(AiUsageLogRepository.class), null);

        assertEquals(new BigDecimal("0.1245"), ledger.toInr(new BigDecimal("0.00146500")));
    }

    @Test
    void clampsCachedTokensToPromptTokens() {
        AiCostLedgerService ledger = createLedger(Mockito.mock(AiUsageLogRepository.class), null);

        // cached > prompt should not yield negative non-cached cost
        // 1000 * 0.03 / 1_000_000 = 0.00003000
        BigDecimal cost = ledger.calculateGenerativeCostUsd(1000, 5000, 0, 0);
        assertEquals(new BigDecimal("0.00003000"), cost);
    }

    @Test
    void publishesAnalyticsDirtyEventWhenUsageRecorded() {
        AiUsageLogRepository repo = Mockito.mock(AiUsageLogRepository.class);
        when(repo.save(any(AiUsageLog.class))).thenAnswer(inv -> inv.getArgument(0));
        ApplicationEventPublisher publisher = Mockito.mock(ApplicationEventPublisher.class);
        AiCostLedgerService ledger = createLedger(repo, publisher);

        ledger.recordDecisionUsage(1L, "AWB-1", "CLASSIFY_TURN", 100, 20, false, 45);
        ledger.recordGenerativeUsage(1L, "AWB-1", "GENERATE_REPLY", 200, 50, 40, 0, false, 90);

        ArgumentCaptor<AnalyticsDirtyEvent> captor = ArgumentCaptor.forClass(AnalyticsDirtyEvent.class);
        verify(publisher, Mockito.times(2)).publishEvent(captor.capture());
        assertEquals(AnalyticsDirtyEvent.Reason.AI_USAGE_LOGGED, captor.getAllValues().get(0).reason());
        assertEquals(AnalyticsDirtyEvent.Reason.AI_USAGE_LOGGED, captor.getAllValues().get(1).reason());
    }
}
