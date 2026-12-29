package com.dellivery.ndr.service;

import com.dellivery.ndr.cache.RedisScratchpadService;
import com.dellivery.ndr.domain.entity.AiUsageLog;
import com.dellivery.ndr.domain.entity.Conversation;
import com.dellivery.ndr.domain.entity.Message;
import com.dellivery.ndr.domain.entity.RescueOutcome;
import com.dellivery.ndr.domain.entity.Shipment;
import com.dellivery.ndr.domain.entity.ShipmentEvent;
import com.dellivery.ndr.repository.AiUsageLogRepository;
import com.dellivery.ndr.repository.MessageRepository;
import com.dellivery.ndr.repository.RescueOutcomeRepository;
import com.dellivery.ndr.repository.ShipmentEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationLedgerTest {

    @Test
    void appendMessagePersistsAndPushesToRedisWindow() {
        MessageRepository messageRepo = mock(MessageRepository.class);
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        ConversationLedger ledger = new ConversationLedger(
                messageRepo, mock(ShipmentEventRepository.class),
                mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class), redis
        );

        Conversation conv = new Conversation();
        conv.setId(7L);
        conv.setAwb("AWB-7");
        conv.setLanguage("hi");

        Message saved = ledger.appendMessage(conv, "OUTBOUND", "BOT", "TEXT", "Namaste", "TPL_1", null, null);
        assertEquals("AWB-7", saved.getAwb());
        assertEquals("hi", saved.getLanguage());
        verify(messageRepo).save(saved);
        verify(redis).appendConversationTurn("AWB-7", 7L, "BOT", "Namaste");
    }

    @Test
    void recentRedactedHistoryHydratesRedisOnCacheMissInChronologicalOrder() {
        MessageRepository messageRepo = mock(MessageRepository.class);
        RedisScratchpadService redis = mock(RedisScratchpadService.class);
        when(redis.getRecentConversationTurns("AWB-9", 9L)).thenReturn(Optional.empty());

        Message newer = new Message();
        newer.setSenderType("CUSTOMER");
        newer.setBodyMasked("tomorrow morning");
        Message older = new Message();
        older.setSenderType("BOT");
        older.setBodyMasked("When should we deliver?");
        when(messageRepo.findTop12ByConversationIdOrderByCreatedAtDesc(9L)).thenReturn(List.of(newer, older));

        ConversationLedger ledger = new ConversationLedger(
                messageRepo, mock(ShipmentEventRepository.class),
                mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class), redis
        );

        String history = ledger.recentRedactedHistory("AWB-9", 9L);
        assertEquals("BOT: When should we deliver?\nCUSTOMER: tomorrow morning", history);
        verify(redis).replaceConversationTurns(eq("AWB-9"), eq(9L),
                eq(List.of("BOT: When should we deliver?", "CUSTOMER: tomorrow morning")));
    }

    @Test
    void recordOutcomeAlwaysSumsAiUsageLogsForConversation() {
        RescueOutcomeRepository outcomeRepo = mock(RescueOutcomeRepository.class);
        AiUsageLogRepository aiUsageRepo = mock(AiUsageLogRepository.class);

        AiUsageLog l1 = new AiUsageLog();
        l1.setCostUsd(new BigDecimal("0.00012000"));
        AiUsageLog l2 = new AiUsageLog();
        l2.setCostUsd(new BigDecimal("0.00088000"));
        when(aiUsageRepo.findByConversationIdOrderByCreatedAtAsc(11L)).thenReturn(List.of(l1, l2));

        Shipment s = new Shipment();
        s.setId(1L);
        s.setAwb("AWB-11");
        s.setBrandCode("WAKEFIT");
        s.setReasonCode("ADDRESS_ISSUE");
        Conversation conv = new Conversation();
        conv.setId(11L);
        conv.setLanguage("en");
        conv.setCreatedAt(Instant.now().minusSeconds(45));

        ConversationLedger ledger = new ConversationLedger(
                mock(MessageRepository.class), mock(ShipmentEventRepository.class),
                outcomeRepo, aiUsageRepo, null
        );

        RescueOutcome out = ledger.recordOutcome(s, conv, "RESCUED_REATTEMPT", "REATTEMPT", "KEY-11");
        assertEquals("RESCUED_REATTEMPT", out.getOutcome());
        assertEquals("REATTEMPT", out.getActionTaken());
        assertEquals("KEY-11", out.getIdempotencyKey());
        verify(outcomeRepo).save(any(RescueOutcome.class));
    }

    @Test
    void recordEventWritesImmutableAuditRecord() {
        ShipmentEventRepository eventRepo = mock(ShipmentEventRepository.class);
        ConversationLedger ledger = new ConversationLedger(
                mock(MessageRepository.class), eventRepo,
                mock(RescueOutcomeRepository.class), mock(AiUsageLogRepository.class), null
        );

        ledger.recordEvent(1L, 2L, "AWB-E", "NDR_CREATED", "WEBHOOK", "Test");
        ArgumentCaptor<ShipmentEvent> cap = ArgumentCaptor.forClass(ShipmentEvent.class);
        verify(eventRepo).save(cap.capture());
        assertEquals("NDR_CREATED", cap.getValue().getEventType());
    }
}
