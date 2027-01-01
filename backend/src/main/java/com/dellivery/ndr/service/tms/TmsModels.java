package com.dellivery.ndr.service.tms;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.math.BigDecimal;
import java.util.Map;

public final class TmsModels {

    private TmsModels() {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TmsShipment(
            String awb,
            @JsonProperty("brand_code") String brandCode,
            @JsonProperty("brand_name") String brandName,
            @JsonProperty("customer_name") String customerName,
            @JsonProperty("customer_phone") String customerPhone,
            @JsonProperty("preferred_language") String preferredLanguage,
            @JsonProperty("payment_mode") String paymentMode,
            @JsonProperty("cod_amount") BigDecimal codAmount,
            @JsonProperty("attempt_no") Integer attemptNo,
            @JsonProperty("reason_code") String reasonCode,
            @JsonProperty("courier_remark") String courierRemark,
            String pincode,
            String city,
            String state,
            String status,
            @JsonProperty("payment_url") @JsonAlias({"paymentUrl", "payment_link", "url"}) String paymentUrl
    ) {
        public TmsShipment(
                String awb,
                String brandCode,
                String brandName,
                String customerName,
                String customerPhone,
                String preferredLanguage,
                String paymentMode,
                BigDecimal codAmount,
                Integer attemptNo,
                String reasonCode,
                String courierRemark,
                String pincode,
                String city,
                String state,
                String status
        ) {
            this(awb, brandCode, brandName, customerName, customerPhone, preferredLanguage,
                    paymentMode, codAmount, attemptNo, reasonCode, courierRemark, pincode, city, state, status, null);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PincodeServiceability(
            String pincode,
            boolean serviceable,
            String city,
            String state,
            @JsonProperty("cod_available") Boolean codAvailable,
            String message
    ) {}

    public record ReattemptRequest(
            @JsonProperty("date") String reattemptDate,
            String slot,
            @JsonProperty("note") String notes
    ) {}

    public record AddressUpdateRequest(
            String line1,
            String landmark,
            String city,
            String pincode
    ) {}

    public record PaymentModeRequest(
            @JsonProperty("mode") String mode
    ) {}

    public record RtoRequest(
            String reason,
            String notes
    ) {}

    public record OptOutRequest(
            String source,
            String reason
    ) {}

    public record SandboxNdrRequest(
            String awb,
            @JsonProperty("brand_code") String brandCode,
            @JsonProperty("reason_code") String reasonCode,
            @JsonProperty("courier_remark") String courierRemark,
            @JsonProperty("attempt_no") Integer attemptNo,
            @JsonProperty("preferred_language") String preferredLanguage,
            String pincode
    ) {}

    public record TmsActionResult(
            boolean success,
            int statusCode,
            String idempotencyKey,
            String body,
            boolean replayedFromIdempotency,
            String errorMessage
    ) {}

    public record TmsWebhookRegisterRequest(
            String url,
            String[] events,
            Map<String, String> metadata
    ) {}
}
