package com.dellivery.ndr.api;

import com.dellivery.ndr.auth.AdminAuthService;
import com.dellivery.ndr.domain.entity.UserPreference;
import com.dellivery.ndr.repository.UserPreferenceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@RestController
@RequestMapping("/v1/ops/preferences")
public class PreferencesController {

    private static final Logger log = LoggerFactory.getLogger(PreferencesController.class);
    private static final Set<String> ALLOWED_COUNTRIES = Set.of("IN", "US");
    private static final Set<String> ALLOWED_CURRENCIES = Set.of("INR", "USD");

    private final AdminAuthService authService;
    private final UserPreferenceRepository prefRepo;

    public PreferencesController(AdminAuthService authService, UserPreferenceRepository prefRepo) {
        this.authService = authService;
        this.prefRepo = prefRepo;
    }

    @GetMapping
    public ResponseEntity<?> getPreferences(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth
    ) {
        Optional<String> emailOpt = authService.extractEmail(auth);
        if (emailOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required"));
        }
        String email = emailOpt.get();
        UserPreference pref = prefRepo.findById(email)
                .orElseGet(() -> new UserPreference(email, "IN", "INR", true));
        return ResponseEntity.ok(toResponse(pref));
    }

    @PutMapping
    public ResponseEntity<?> updatePreferences(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestBody PreferenceRequest req
    ) {
        Optional<String> emailOpt = authService.extractEmail(auth);
        if (emailOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Authentication required"));
        }
        String email = emailOpt.get();
        UserPreference pref = prefRepo.findById(email)
                .orElseGet(() -> new UserPreference(email, "IN", "INR", true));

        if (req.country() != null && !req.country().isBlank()) {
            String country = req.country().trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_COUNTRIES.contains(country)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Unsupported country code: " + country));
            }
            pref.setCountry(country);
        }

        if (req.currency() != null && !req.currency().isBlank()) {
            String currency = req.currency().trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_CURRENCIES.contains(currency)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Unsupported currency code: " + currency));
            }
            pref.setCurrency(currency);
        }

        if (req.showRoutingInspector() != null) {
            pref.setShowRoutingInspector(req.showRoutingInspector());
        }

        pref.setUpdatedAt(Instant.now());
        UserPreference saved = prefRepo.save(pref);
        log.info("[PREFS] Saved preferences email={} country={} currency={} showRoutingInspector={}",
                email, saved.getCountry(), saved.getCurrency(), saved.isShowRoutingInspector());
        return ResponseEntity.ok(toResponse(saved));
    }

    private static PreferenceResponse toResponse(UserPreference pref) {
        return new PreferenceResponse(
                pref.getUserEmail(),
                pref.getCountry(),
                pref.getCurrency(),
                pref.isShowRoutingInspector(),
                pref.getUpdatedAt()
        );
    }

    public record PreferenceRequest(
            String country,
            String currency,
            Boolean showRoutingInspector
    ) {}

    public record PreferenceResponse(
            String userEmail,
            String country,
            String currency,
            boolean showRoutingInspector,
            Instant updatedAt
    ) {}
}
