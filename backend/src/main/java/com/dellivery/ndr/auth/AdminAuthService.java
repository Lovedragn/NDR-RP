package com.dellivery.ndr.auth;

import com.dellivery.ndr.config.AppProperties;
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

    private final AppProperties props;

    public AdminAuthService(AppProperties props) {
        this.props = props;
    }

    public Optional<LoginResponse> authenticate(String email, String password) {
        if (email == null || password == null) {
            return Optional.empty();
        }
        String expectedEmail = props.getAdmin().getEmail();
        String expectedPassword = props.getAdmin().getPassword();
        if (!constantTimeEquals(email.trim().toLowerCase(), expectedEmail.trim().toLowerCase())
                || !constantTimeEquals(password, expectedPassword)) {
            return Optional.empty();
        }
        long expiresAt = Instant.now().plusSeconds(props.getAdmin().getTokenTtlHours() * 3600L).getEpochSecond();
        String payload = email.trim().toLowerCase() + "|" + expiresAt;
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String sig = sign(encoded);
        return Optional.of(new LoginResponse(encoded + "." + sig, email.trim().toLowerCase(), expiresAt));
    }

    public boolean isValidToken(String authHeader) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return false;
        }
        String token = authHeader.substring("Bearer ".length()).trim();
        int dot = token.indexOf('.');
        if (dot <= 0) {
            return false;
        }
        String encoded = token.substring(0, dot);
        String providedSig = token.substring(dot + 1);
        if (!constantTimeEquals(providedSig, sign(encoded))) {
            return false;
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|");
            if (parts.length != 2) {
                return false;
            }
            long expiresAt = Long.parseLong(parts[1]);
            return Instant.now().getEpochSecond() < expiresAt;
        } catch (Exception ex) {
            return false;
        }
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(props.getAdmin().getTokenSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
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
