package com.dellivery.ndr.controller;

import com.dellivery.ndr.auth.OpsAuthInterceptor;
import com.dellivery.ndr.sse.OpsSseService;
import com.dellivery.ndr.sse.SseTicketService;
import com.dellivery.ndr.sse.SseTicketService.TicketResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpsStreamControllerTest {

    @Test
    void issueSseTicketReturnsOpaqueSingleUseTicketNeverExposingBearerToken() {
        Clock clock = Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);
        SseTicketService ticketService = new SseTicketService(clock);
        OpsSseService sseService = mock(OpsSseService.class);
        OpsStreamController controller = new OpsStreamController(ticketService, sseService);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/v1/ops/sse/ticket");
        String bearer = "Bearer super-secret-jwt-token";
        req.addHeader(HttpHeaders.AUTHORIZATION, bearer);
        req.setAttribute(OpsAuthInterceptor.USER_EMAIL_ATTR, "admin@dellivery.demo");

        ResponseEntity<TicketResponse> resp = controller.issueSseTicket(req);

        assertEquals(200, resp.getStatusCode().value());
        assertEquals("no-store", resp.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        TicketResponse body = resp.getBody();
        assertNotNull(body);
        assertEquals(30L, body.expiresInSeconds());
        assertFalse(body.ticket().contains("super-secret"));
        assertFalse(body.ticket().contains("Bearer"));
        verifyNoInteractions(sseService);
    }

    @Test
    void streamSetsProxySafeHeadersAndRejectsReplayedTicketWithoutOpeningEmitter() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);
        SseTicketService ticketService = new SseTicketService(clock);
        OpsSseService sseService = mock(OpsSseService.class);
        SseEmitter expectedEmitter = new SseEmitter(0L);
        when(sseService.subscribe()).thenReturn(expectedEmitter);

        OpsStreamController controller = new OpsStreamController(ticketService, sseService);
        TicketResponse issued = ticketService.issueTicket("admin@dellivery.demo");

        MockHttpServletResponse firstResp = new MockHttpServletResponse();
        SseEmitter firstEmitter = controller.stream(issued.ticket(), firstResp);
        assertSame(expectedEmitter, firstEmitter);
        assertEquals("no-cache", firstResp.getHeader(HttpHeaders.CACHE_CONTROL));
        assertEquals("no", firstResp.getHeader(OpsStreamController.HEADER_X_ACCEL_BUFFERING));

        // Replay must be rejected without opening a second stream
        MockHttpServletResponse replayResp = new MockHttpServletResponse();
        SseEmitter replayEmitter = controller.stream(issued.ticket(), replayResp);
        assertNull(replayEmitter);
        assertEquals(401, replayResp.getStatus());
        assertEquals("no-cache", replayResp.getHeader(HttpHeaders.CACHE_CONTROL));
        assertEquals("no", replayResp.getHeader(OpsStreamController.HEADER_X_ACCEL_BUFFERING));
        assertTrue(replayResp.getContentAsString().contains("Invalid or expired SSE ticket"));

        verify(sseService, times(1)).subscribe();
    }
}
