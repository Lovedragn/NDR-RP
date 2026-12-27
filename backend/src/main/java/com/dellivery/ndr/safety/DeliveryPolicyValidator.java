package com.dellivery.ndr.safety;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class DeliveryPolicyValidator {

    private static final Logger log = LoggerFactory.getLogger(DeliveryPolicyValidator.class);
    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    public static final Set<String> VALID_SLOTS = Set.of("morning", "afternoon", "evening");
    private static final Pattern PINCODE_REGEX = Pattern.compile("^[1-9]\\d{5}$");

    private final Clock clock;

    public DeliveryPolicyValidator(Clock clock) {
        this.clock = clock;
    }

    public ValidationResult validateReattemptDateAndSlot(String isoDate, String slot) {
        if (isoDate == null || isoDate.isBlank()) {
            return ValidationResult.invalid("Please choose a valid delivery date between today and 3 days from now (excluding Sundays).");
        }
        LocalDate requested;
        try {
            requested = LocalDate.parse(isoDate.trim());
        } catch (DateTimeParseException ex) {
            return ValidationResult.invalid("Invalid date format. Please use YYYY-MM-DD.");
        }

        LocalDate todayIst = todayIst();
        LocalDate maxDateIst = todayIst.plusDays(3);

        if (requested.isBefore(todayIst) || requested.isAfter(maxDateIst)) {
            log.info("[POLICY] Rejected out-of-window date={} (allowed {}..{})", requested, todayIst, maxDateIst);
            return ValidationResult.invalid("Delivery can only be rescheduled between " + todayIst + " and " + maxDateIst + " (IST).");
        }
        if (requested.getDayOfWeek() == DayOfWeek.SUNDAY) {
            log.info("[POLICY] Rejected Sunday delivery date={}", requested);
            return ValidationResult.invalid("Sunday deliveries are not available. Please choose another date between " + todayIst + " and " + maxDateIst + ".");
        }

        String normalizedSlot = slot == null ? "" : slot.trim().toLowerCase(Locale.ROOT);
        if (!VALID_SLOTS.contains(normalizedSlot)) {
            log.info("[POLICY] Rejected invalid slot={} for date={}", slot, requested);
            return ValidationResult.invalid("Please choose a valid delivery slot: morning, afternoon, or evening.");
        }
        log.debug("[POLICY] Validated reattempt date={} slot={}", requested, normalizedSlot);
        return ValidationResult.ok();
    }

    public ValidationResult validatePincodeFormat(String pincode) {
        if (pincode == null || !PINCODE_REGEX.matcher(pincode.trim()).matches()) {
            log.info("[POLICY] Rejected invalid pincode format={}", pincode);
            return ValidationResult.invalid("Please enter a valid 6-digit Indian pincode.");
        }
        return ValidationResult.ok();
    }

    public LocalDate todayIst() {
        return LocalDate.now(clock.withZone(IST));
    }

    public LocalDate nextValidIstDate() {
        LocalDate d = todayIst().plusDays(1);
        if (d.getDayOfWeek() == DayOfWeek.SUNDAY) {
            d = d.plusDays(1);
        }
        return d;
    }

    public record ValidationResult(boolean valid, String reason) {
        public static ValidationResult ok() { return new ValidationResult(true, null); }
        public static ValidationResult invalid(String reason) { return new ValidationResult(false, reason); }
    }
}
