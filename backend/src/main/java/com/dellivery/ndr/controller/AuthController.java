package com.dellivery.ndr.controller;

import com.dellivery.ndr.auth.AdminAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Admin authentication endpoints")
public class AuthController {

    private final AdminAuthService authService;

    @PostMapping("/login")
    @Operation(summary = "Authenticate admin user")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest req) {
        log.info("[AUTH] POST /v1/auth/login attempt for email={}", req == null ? "<null>" : req.email());
        return authService.authenticate(req.email(), req.password())
                .<ResponseEntity<?>>map(res -> {
                    log.info("[AUTH] Login succeeded for email={}", res.email());
                    return ResponseEntity.ok(res);
                })
                .orElseGet(() -> {
                    log.warn("[AUTH] Login failed for email={}", req == null ? "<null>" : req.email());
                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                            .body(Map.of("error", "Invalid admin credentials"));
                });
    }

    public record LoginRequest(
            @NotBlank(message = "Email is required") String email,
            @NotBlank(message = "Password is required") String password
    ) {}
}
