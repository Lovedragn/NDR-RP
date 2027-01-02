package com.dellivery.ndr.cache;

import com.dellivery.ndr.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RedisScratchpadServiceTest {

    @SuppressWarnings("unchecked")
    private static ObjectProvider<StringRedisTemplate> emptyProvider() {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<StringRedisTemplate> providerOf(StringRedisTemplate template) {
        ObjectProvider<StringRedisTemplate> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(template);
        return provider;
    }

    @Test
    void localFallbackAppendsInOrderAndBoundsToTwelveTurns() {
        AppProperties props = new AppProperties();
        props.getRedis().setEnabled(false);
        RedisScratchpadService service = new RedisScratchpadService(props, emptyProvider());

        for (int i = 1; i <= 15; i++) {
            service.appendConversationTurn("AWB-1", 10L, i % 2 == 0 ? "BOT" : "CUSTOMER", "msg " + i);
        }

        Optional<List<String>> turns = service.getRecentConversationTurns("AWB-1", 10L);
        assertTrue(turns.isPresent());
        assertEquals(RedisScratchpadService.CONVERSATION_HISTORY_LIMIT, turns.get().size());
        assertEquals("BOT: msg 4", turns.get().get(0));
        assertEquals("CUSTOMER: msg 15", turns.get().get(11));
    }

    @Test
    void isolatesConversationContextAcrossAttemptsOnSameAwb() {
        AppProperties props = new AppProperties();
        props.getRedis().setEnabled(false);
        RedisScratchpadService service = new RedisScratchpadService(props, emptyProvider());

        service.appendConversationTurn("AWB-SAME", 1L, "CUSTOMER", "attempt one message");
        service.appendConversationTurn("AWB-SAME", 2L, "CUSTOMER", "attempt two message");

        assertEquals(List.of("CUSTOMER: attempt one message"),
                service.getRecentConversationTurns("AWB-SAME", 1L).orElseThrow());
        assertEquals(List.of("CUSTOMER: attempt two message"),
                service.getRecentConversationTurns("AWB-SAME", 2L).orElseThrow());
    }

    @Test
    void replaceConversationTurnsHydratesAndCapsAtTwelve() {
        AppProperties props = new AppProperties();
        props.getRedis().setEnabled(false);
        RedisScratchpadService service = new RedisScratchpadService(props, emptyProvider());

        List<String> incoming = new ArrayList<>();
        for (int i = 1; i <= 14; i++) {
            incoming.add("CUSTOMER: old " + i);
        }
        service.replaceConversationTurns("AWB-HYD", 7L, incoming);

        List<String> stored = service.getRecentConversationTurns("AWB-HYD", 7L).orElseThrow();
        assertEquals(12, stored.size());
        assertEquals("CUSTOMER: old 3", stored.get(0));
        assertEquals("CUSTOMER: old 14", stored.get(11));
    }

    @Test
    @SuppressWarnings("unchecked")
    void usesRedisListCommandsWithTtlAndConversationScopedKey() {
        AppProperties props = new AppProperties();
        props.getRedis().setEnabled(true);
        props.getRedis().setConversationTtlMinutes(30);

        StringRedisTemplate template = mock(StringRedisTemplate.class);
        ListOperations<String, String> listOps = mock(ListOperations.class);
        when(template.opsForList()).thenReturn(listOps);
        when(listOps.range("ndr:conv:AWB-99:42", 0, -1))
                .thenReturn(List.of("BOT: Hello", "CUSTOMER: deliver tomorrow\nplease".replace('\n', ' ')));

        RedisScratchpadService service = new RedisScratchpadService(props, providerOf(template));
        service.appendConversationTurn("AWB-99", 42L, "CUSTOMER", "deliver tomorrow\nplease");

        verify(listOps).rightPush("ndr:conv:AWB-99:42", "CUSTOMER: deliver tomorrow please");
        verify(listOps).trim("ndr:conv:AWB-99:42", -12, -1);
        verify(template).expire("ndr:conv:AWB-99:42", Duration.ofMinutes(30));

        List<String> fetched = service.getRecentConversationTurns("AWB-99", 42L).orElseThrow();
        assertEquals(2, fetched.size());
        assertTrue(service.activeKeysHint().contains("ndr:conv:<awb>:<conversationId>"));
    }

    @Test
    void collapsesNewlinesAndSkipsBlankMessages() {
        AppProperties props = new AppProperties();
        props.getRedis().setEnabled(false);
        RedisScratchpadService service = new RedisScratchpadService(props, emptyProvider());

        service.appendConversationTurn("AWB-2", 5L, "CUSTOMER", "   \n  ");
        service.appendConversationTurn("AWB-2", 5L, "CUSTOMER", "line 1\r\nline 2");

        assertEquals(List.of("CUSTOMER: line 1  line 2"),
                service.getRecentConversationTurns("AWB-2", 5L).orElseThrow());
    }

    @Test
    void evictKeyDeletesSingleKeyFromRedis() {
        AppProperties props = new AppProperties();
        props.getRedis().setEnabled(true);
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        RedisScratchpadService service = new RedisScratchpadService(props, providerOf(template));

        service.evictKey("ndr:analytics:summary");

        verify(template).delete("ndr:analytics:summary");
    }

    @Test
    void evictKeyIgnoresNullBlankDisabledAndSwallowsRedisErrors() {
        AppProperties disabledProps = new AppProperties();
        disabledProps.getRedis().setEnabled(false);
        StringRedisTemplate unusedTemplate = mock(StringRedisTemplate.class);
        RedisScratchpadService disabledService = new RedisScratchpadService(disabledProps, providerOf(unusedTemplate));
        assertDoesNotThrow(() -> disabledService.evictKey("ndr:analytics:summary"));
        verifyNoInteractions(unusedTemplate);

        AppProperties enabledProps = new AppProperties();
        enabledProps.getRedis().setEnabled(true);
        StringRedisTemplate template = mock(StringRedisTemplate.class);
        RedisScratchpadService service = new RedisScratchpadService(enabledProps, providerOf(template));

        assertDoesNotThrow(() -> service.evictKey(null));
        assertDoesNotThrow(() -> service.evictKey("   "));
        verify(template, never()).delete(org.mockito.ArgumentMatchers.anyString());

        when(template.delete("ndr:analytics:summary")).thenThrow(new RuntimeException("redis down"));
        assertDoesNotThrow(() -> service.evictKey("ndr:analytics:summary"));
        verify(template).delete("ndr:analytics:summary");
    }
}
