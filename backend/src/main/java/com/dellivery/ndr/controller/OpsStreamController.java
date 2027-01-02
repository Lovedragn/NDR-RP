package com.dellivery.ndr.controller;

import com.dellivery.ndr.auth.OpsAuthInterceptor;
import com.dellivery.ndr.sse.OpsSseService;
import com.dellivery.ndr.sse.SseTicketService;
import com.dellivery.ndr.sse.SseTicketService.TicketResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/v1/ops")
@RequiredArgsConstructor
@Tag(name = "Operations Stream", description = "Ticket-authenticated Server-Sent Events stream for live queue metrics")
public class OpsStreamController {

    public static final String HEADER_X_ACCEL_BUFFERING = "X-Accel-Buffering";

    private final SseTicketService ticketService;
    private final OpsSseService sseService;

    @PostMapping("/sse/ticket")
    @Operation(summary = "Issue a short-lived single-use SSE stream ticket")
    public ResponseEntity<TicketResponse> issueSseTicket(HttpServletRequest request) {
        Object attr = request.getAttribute(OpsAuthInterceptor.USER_EMAIL_ATTR);
        String principal = attr instanceof String s ? s : "ops-operator";
        TicketResponse response = ticketService.issueTicket(principal);
        log.debug("[SSE] Issued single-use ticket for principal={} expiresInSeconds={}",
                principal, response.expiresInSeconds());
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(response);
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Open a ticket-authenticated SSE stream for live queue snapshots")
    public SseEmitter stream(
            @RequestParam(name = "ticket", required = false) String ticket,
            HttpServletResponse response
    ) throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        response.setHeader(HEADER_X_ACCEL_BUFFERING, "no");

        Optional<String> principal = ticketService.consumeTicket(ticket);
        if (principal.isEmpty()) {
            log.warn("[SSE] Rejected stream connection due to missing, invalid, expired, or replayed ticket");
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"error\":\"Invalid or expired SSE ticket\"}");
            return null;
        }

        log.info("[SSE] Opening stream for principal={}", principal.get());
        return sseService.subscribe();
    }
}
