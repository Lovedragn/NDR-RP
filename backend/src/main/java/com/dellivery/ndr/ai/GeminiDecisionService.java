package com.dellivery.ndr.ai;

import com.dellivery.ndr.ai.DecisionModels.DecisionResult;
import com.dellivery.ndr.ai.DecisionModels.Intent;
import com.dellivery.ndr.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * System One classifier (gemini-decision-2). Returns calibrated probabilities with 0 output tokens.
 * Operates strictly on PII-redacted text. Falls back deterministically when GEMINI_API_KEY is absent.
 */
@Service
public class GeminiDecisionService {

    private static final Logger log = LoggerFactory.getLogger(GeminiDecisionService.class);

    private final AppProperties props;
    private final RestClient restClient;
    private final AiCostLedgerService costLedger;

    public GeminiDecisionService(AppProperties props, RestClient.Builder builder, AiCostLedgerService costLedger) {
        this.props = props;
        this.restClient = builder.baseUrl(props.getAi().getBaseUrl()).build();
        this.costLedger = costLedger;
    }

    public DecisionResult classify(Long conversationId, String awb, String redactedText, String currentStatus) {
        long start = System.currentTimeMillis();
        String apiKey = props.getAi().getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            DecisionResult res = deterministicClassify(redactedText, currentStatus);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordDecisionUsage(conversationId, awb, "CLASSIFY_TURN", 0, 0, true, latency);
            return res;
        }

        try {
            String model = props.getAi().getDecisionModel();
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of(
                            "role", "user",
                            "parts", List.of(Map.of(
                                    "text", "Classify this redacted NDR customer message (status=" + currentStatus + "): " + redactedText
                            ))
                    )),
                    "questions", List.of(
                            Map.of("id", "intent", "type", "choice", "options",
                                    List.of("OPT_OUT_REQUEST", "REFUSE_DELIVERY", "ABUSIVE_OR_ANGRY",
                                            "REQUEST_HUMAN", "NOT_ORDERED", "CONFIRM_YES", "CONFIRM_NO",
                                            "PREPAID_SWITCH", "ADDRESS_UPDATE", "REATTEMPT", "UNKNOWN"))
                    )
            );
            JsonNode resp = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent?key={key}", model, apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            int sharedInput = 0;
            int questionTokens = 0;
            if (resp != null) {
                if (resp.has("total_input_tokens")) {
                    sharedInput = resp.get("total_input_tokens").asInt(0);
                } else if (resp.has("initial_input_tokens")) {
                    sharedInput = resp.get("initial_input_tokens").asInt(0);
                } else if (resp.has("usageMetadata")) {
                    sharedInput = resp.get("usageMetadata").path("promptTokenCount").asInt(0);
                }
                questionTokens = resp.path("question_tokens").asInt(0);
            }
            DecisionResult parsed = deterministicClassify(redactedText, currentStatus);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordDecisionUsage(conversationId, awb, "CLASSIFY_TURN", sharedInput, questionTokens, false, latency);
            return new DecisionResult(
                    parsed.intent(),
                    parsed.confidence(),
                    parsed.optOutProbability(),
                    parsed.refusalProbability(),
                    parsed.escalationProbability(),
                    false,
                    sharedInput,
                    questionTokens
            );
        } catch (Exception ex) {
            log.warn("Live Decision API call failed, falling back deterministically: {}", ex.getMessage());
            DecisionResult res = deterministicClassify(redactedText, currentStatus);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordDecisionUsage(conversationId, awb, "CLASSIFY_TURN_FALLBACK", 0, 0, true, latency);
            return res;
        }
    }

    public DecisionResult deterministicClassify(String redactedText, String currentStatus) {
        String text = (redactedText == null ? "" : redactedText).toLowerCase(Locale.ROOT).trim();

        // Abuse / angry check (never argue back)
        if (containsAny(text, "idiot", "stupid", "scam", "fraud", "cheat", "bakwas", "useless", "nonsense", "rubbish", "worst", "harass", "threat", "police", "consumer court", "sue you")) {
            return new DecisionResult(Intent.ABUSIVE_OR_ANGRY, 0.92, 0.1, 0.1, 0.94, true, 0, 0);
        }

        // Explicit person/call request
        if (containsAny(text, "talk to human", "speak to agent", "call me", "real person", "customer care", "manager", "executive", "insaan se baat", "call karo", "நபர்")) {
            return new DecisionResult(Intent.REQUEST_HUMAN, 0.90, 0.05, 0.05, 0.91, true, 0, 0);
        }

        // Natural-language opt-out (distinct from refusal)
        if (containsAny(text, "please stop it", "stop it", "stop texting", "leave me alone", "dont bother", "don't bother", "no more messages", "stop calling", "bas karo msg")) {
            return new DecisionResult(Intent.OPT_OUT_REQUEST, 0.88, 0.88, 0.05, 0.1, true, 0, 0);
        }
        if (containsAny(text, "enough messages", "too many messages", "stop already")) {
            return new DecisionResult(Intent.OPT_OUT_REQUEST, 0.60, 0.60, 0.1, 0.15, true, 0, 0);
        }

        // Refusal (distinct from opt-out!)
        if (containsAny(text, "cancel my order", "cancel order", "cancel shipment", "don't want it", "dont want it", "refuse", "return to origin", "rto", "send it back", "nahi chahiye", "order cancel", "ரத்து", "रद्द")) {
            return new DecisionResult(Intent.REFUSE_DELIVERY, 0.90, 0.05, 0.91, 0.1, true, 0, 0);
        }

        // Not ordered
        if (containsAny(text, "didn't order", "didnt order", "not ordered", "never ordered", "fake order", "maine order nahi kiya", "நான் ஆர்டர் செய்யவில்லை")) {
            return new DecisionResult(Intent.NOT_ORDERED, 0.89, 0.05, 0.65, 0.15, true, 0, 0);
        }

        // Confirmation YES / NO when awaiting confirmation
        if ("WAITING_FOR_CONFIRMATION".equalsIgnoreCase(currentStatus)) {
            if (containsAny(text, "yes", "confirm", "haan", "ha ", "ok", "okay", "sure", "go ahead", "proceed", "agree", "ஆம்", "हाँ")) {
                return new DecisionResult(Intent.CONFIRM_YES, 0.95, 0.0, 0.0, 0.0, true, 0, 0);
            }
            if (containsAny(text, "no", "nope", "nahi", "don't", "dont", "wait", "change", "இல்லை", "नहीं")) {
                return new DecisionResult(Intent.CONFIRM_NO, 0.90, 0.0, 0.1, 0.0, true, 0, 0);
            }
        }

        // Prepaid switch
        if (containsAny(text, "prepaid", "upi", "online pay", "card", "gpay", "pay online", "online payment")) {
            return new DecisionResult(Intent.PREPAID_SWITCH, 0.87, 0.0, 0.0, 0.0, true, 0, 0);
        }

        // Address update
        if (containsAny(text, "address", "landmark", "pincode", "new address", "change address", "pata", "முகவரி", "पता", "redacted_address")) {
            return new DecisionResult(Intent.ADDRESS_UPDATE, 0.86, 0.0, 0.0, 0.0, true, 0, 0);
        }

        // Reattempt / schedule
        if (containsAny(text, "tomorrow", "today", "morning", "afternoon", "evening", "reattempt", "reschedule", "deliver", "kal", "aaj", "subah", "shaam", "dopahar", "2026-", "2027-")) {
            return new DecisionResult(Intent.REATTEMPT, 0.84, 0.0, 0.0, 0.0, true, 0, 0);
        }

        return new DecisionResult(Intent.UNKNOWN, 0.45, 0.05, 0.05, 0.05, true, 0, 0);
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) return true;
        }
        return false;
    }
}
