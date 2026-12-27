package com.dellivery.ndr.api;

import com.dellivery.ndr.auth.AdminAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AdminAuthService authService;

    public AuthController(AdminAuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req) {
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

    public record LoginRequest(String email, String password) {}
}
