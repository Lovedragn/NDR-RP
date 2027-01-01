package com.dellivery.ndr.controller;

import com.dellivery.ndr.auth.OpsAuthInterceptor;
import com.dellivery.ndr.entity.UserPreference;
import com.dellivery.ndr.repository.UserPreferenceRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@RestController
@RequestMapping("/v1/ops/preferences")
@RequiredArgsConstructor
@Tag(name = "Preferences", description = "Operations user preferences management")
public class PreferencesController {

    private static final Set<String> ALLOWED_COUNTRIES = Set.of("IN", "US");
    private static final Set<String> ALLOWED_CURRENCIES = Set.of("INR", "USD");

    private final UserPreferenceRepository prefRepo;

    @GetMapping
    @Operation(summary = "Get current user preferences")
    public ResponseEntity<?> getPreferences(
            @RequestAttribute(OpsAuthInterceptor.USER_EMAIL_ATTR) String email
    ) {
        UserPreference pref = prefRepo.findById(email)
                .orElseGet(() -> new UserPreference(email, "IN", "INR", true));
        return ResponseEntity.ok(toResponse(pref));
    }

    @PutMapping
    @Operation(summary = "Update current user preferences")
    public ResponseEntity<?> updatePreferences(
            @RequestAttribute(OpsAuthInterceptor.USER_EMAIL_ATTR) String email,
            @Valid @RequestBody PreferenceRequest req
    ) {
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
