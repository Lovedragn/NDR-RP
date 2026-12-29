package com.dellivery.ndr.auth;

import com.dellivery.ndr.config.AppProperties;
import com.dellivery.ndr.domain.entity.OpsUser;
import com.dellivery.ndr.repository.OpsUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

@Service
public class AdminAuthService {

    private static final Logger log = LoggerFactory.getLogger(AdminAuthService.class);

    private final AppProperties props;
    private final OpsUserRepository opsUserRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(10);

    public AdminAuthService(AppProperties props, OpsUserRepository opsUserRepository) {
        this.props = props;
        this.opsUserRepository = opsUserRepository;
    }

    public Optional<LoginResponse> authenticate(String email, String password) {
        if (email == null || password == null || email.isBlank()) {
            log.warn("[AUTH] Empty email or password provided");
            return Optional.empty();
        }
        String normalizedEmail = email.trim().toLowerCase();
        Optional<OpsUser> maybeUser = opsUserRepository.findByEmailIgnoreCaseAndActiveTrue(normalizedEmail);
        if (maybeUser.isEmpty()) {
            log.warn("[AUTH] Unknown or inactive ops user email={}", normalizedEmail);
            return Optional.empty();
        }
        OpsUser user = maybeUser.get();
        String storedPassword = user.getPassword();
        boolean matches = storedPassword != null && (storedPassword.startsWith("$2a$") || storedPassword.startsWith("$2b$") || storedPassword.startsWith("$2y$"))
                ? passwordEncoder.matches(password, storedPassword)
                : false;
        if (!matches) {
            log.warn("[AUTH] Invalid password for email={}", normalizedEmail);
            return Optional.empty();
        }
        long expiresAt = Instant.now().plusSeconds(props.getAdmin().getTokenTtlHours() * 3600L).getEpochSecond();
        String payload = user.getEmail().trim().toLowerCase() + "|" + expiresAt;
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String sig = sign(encoded);
        log.info("[AUTH] Issued admin token for email={} role={} expiresAt={}",
                user.getEmail().trim().toLowerCase(), user.getRole(), expiresAt);
        return Optional.of(new LoginResponse(encoded + "." + sig, user.getEmail().trim().toLowerCase(), expiresAt));
    }

    public boolean isValidToken(String authHeader) {
        return extractEmail(authHeader).isPresent();
    }

    public Optional<String> extractEmail(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = authHeader.substring("Bearer ".length()).trim();
        int dot = token.indexOf('.');
        if (dot <= 0) {
            return Optional.empty();
        }
        String encoded = token.substring(0, dot);
        String providedSig = token.substring(dot + 1);
        if (!constantTimeEquals(providedSig, sign(encoded))) {
            return Optional.empty();
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|");
            if (parts.length != 2) {
                return Optional.empty();
            }
            long expiresAt = Long.parseLong(parts[1]);
            if (Instant.now().getEpochSecond() >= expiresAt) {
                return Optional.empty();
            }
            return Optional.of(parts[0].trim().toLowerCase());
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private String sign(String data) {
        String secret = props.getAdmin().getTokenSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("app.admin.token-secret (ADMIN_TOKEN_SECRET) must be configured");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to sign admin token", ex);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public record LoginResponse(String token, String email, long expiresAtEpochSeconds) {}
}
