package com.dellivery.ndr.service;

import com.dellivery.ndr.service.NdrIngestionService.NdrWebhookPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure in-process parser shared by webhook intake and TMS NDR feed polling.
 * Uses one canonical scope traversal, alias set, and ndr_id-before-id precedence.
 */
public final class NdrPayloadParser {

    private final ObjectMapper objectMapper;

    public NdrPayloadParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedNdr parseWebhook(byte[] rawBody) throws Exception {
        JsonNode root = objectMapper.readTree(rawBody);
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("Webhook body must be a JSON object");
        }
        return parseNode(root);
    }

    public ParsedPage parseFeedPage(String raw) {
        if (raw == null || raw.isBlank()) {
            return new ParsedPage(List.of(), null);
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            JsonNode arr = findArrayNode(root);
            if (arr == null) {
                return new ParsedPage(List.of(), null);
            }

            List<ParsedNdr> parsed = new ArrayList<>();
            for (JsonNode item : arr) {
                if (item == null || !item.isObject()) {
                    continue;
                }
                ParsedNdr candidate = parseNode(item);
                if (candidate.payload().awb() != null && !candidate.payload().awb().isBlank()) {
                    parsed.add(candidate);
                }
            }
            return new ParsedPage(parsed, extractNextPage(root));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to parse TMS NDR feed response", ex);
        }
    }

    private static ParsedNdr parseNode(JsonNode root) {
        List<JsonNode> scopes = collectScopes(root);

        String eventId = firstText(scopes, "event_id", "eventId");
        String ndrId = firstText(scopes, "ndr_id", "ndrId");
        if (ndrId == null) {
            ndrId = firstText(scopes, "id");
        }
        String awb = firstText(scopes, "awb", "shipment_awb", "tracking_number");
        String brandCode = firstText(scopes, "brand_code", "brandCode", "brand");
        String brandName = firstText(scopes, "brand_name", "brandName", "brand");
        String customerName = firstText(scopes, "customer_name", "customerName", "name");
        String customerPhone = firstText(scopes, "customer_phone", "customerPhone", "phone");
        String preferredLanguage = firstText(scopes, "preferred_language", "preferredLanguage", "language");
        String paymentMode = firstText(scopes, "payment_mode", "paymentMode");
        BigDecimal codAmount = firstDecimal(scopes, "cod_amount", "codAmount");
        Integer attemptNo = firstInt(scopes, "attempt_no", "attemptNo", "attempt");
        String reasonCode = firstText(scopes, "reason_code", "reasonCode", "reason");
        String courierRemark = firstText(scopes, "courier_remark", "courierRemark", "remark");
        String pincode = firstText(scopes, "pincode", "postal_code", "postalCode", "zip");
        String city = firstText(scopes, "city");
        String state = firstText(scopes, "state");

        NdrWebhookPayload payload = new NdrWebhookPayload(
                eventId,
                awb,
                brandCode,
                brandName,
                customerName,
                customerPhone,
                preferredLanguage,
                paymentMode,
                codAmount,
                attemptNo == null ? 1 : attemptNo,
                reasonCode,
                courierRemark,
                pincode,
                city,
                state
        );
        return new ParsedNdr(payload, ndrId);
    }

    private static List<JsonNode> collectScopes(JsonNode root) {
        List<JsonNode> scopes = new ArrayList<>();
        scopes.add(root);
        JsonNode data = root.get("data");
        if (data != null && data.isObject()) {
            scopes.add(data);
            collectSubScopes(scopes, data);
        }
        collectSubScopes(scopes, root);
        return scopes;
    }

    private static void collectSubScopes(List<JsonNode> scopes, JsonNode container) {
        JsonNode shipment = container.get("shipment");
        JsonNode customer = container.get("customer");
        addIfObject(scopes, shipment);
        addIfObject(scopes, customer);
        addIfObject(scopes, container.get("address"));
        if (shipment != null && shipment.isObject()) {
            addIfObject(scopes, shipment.get("customer"));
            addIfObject(scopes, shipment.get("address"));
        }
        if (customer != null && customer.isObject()) {
            addIfObject(scopes, customer.get("address"));
        }
    }

    private static void addIfObject(List<JsonNode> scopes, JsonNode node) {
        if (node != null && node.isObject()) {
            scopes.add(node);
        }
    }

    private static JsonNode findArrayNode(JsonNode root) {
        if (root == null) {
            return null;
        }
        if (root.isArray()) {
            return root;
        }
        for (String key : List.of("items", "data", "ndrs", "results")) {
            JsonNode candidate = root.get(key);
            if (candidate != null && candidate.isArray()) {
                return candidate;
            }
        }
        return null;
    }

    private static Integer extractNextPage(JsonNode root) {
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode np = root.get("next_page");
        if (np == null || np.isNull()) {
            return null;
        }
        if (np.isNumber()) {
            return np.asInt();
        }
        try {
            return Integer.parseInt(np.asText().trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String firstText(List<JsonNode> scopes, String... keys) {
        for (JsonNode scope : scopes) {
            for (String key : keys) {
                JsonNode val = scope.get(key);
                if (val != null && !val.isNull() && val.isValueNode()) {
                    String text = val.asText();
                    if (text != null && !text.isBlank()) {
                        return text.trim();
                    }
                }
            }
        }
        return null;
    }

    private static BigDecimal firstDecimal(List<JsonNode> scopes, String... keys) {
        for (JsonNode scope : scopes) {
            for (String key : keys) {
                JsonNode val = scope.get(key);
                if (val != null && !val.isNull()) {
                    if (val.isNumber()) {
                        return val.decimalValue();
                    }
                    if (val.isTextual() && !val.asText().isBlank()) {
                        try {
                            return new BigDecimal(val.asText().trim());
                        } catch (NumberFormatException ignored) {
                            // continue searching
                        }
                    }
                }
            }
        }
        return null;
    }

    private static Integer firstInt(List<JsonNode> scopes, String... keys) {
        for (JsonNode scope : scopes) {
            for (String key : keys) {
                JsonNode val = scope.get(key);
                if (val != null && !val.isNull()) {
                    if (val.isIntegralNumber()) {
                        return val.intValue();
                    }
                    if (val.isTextual() && !val.asText().isBlank()) {
                        try {
                            return Integer.parseInt(val.asText().trim());
                        } catch (NumberFormatException ignored) {
                            // continue searching
                        }
                    }
                }
            }
        }
        return null;
    }

    public record ParsedNdr(NdrWebhookPayload payload, String ndrId) {}
    public record ParsedPage(List<ParsedNdr> items, Integer nextPage) {}
}
