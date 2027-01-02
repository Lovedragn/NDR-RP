package com.dellivery.ndr.ai;

import com.dellivery.ndr.ai.DecisionModels.DecisionResult;
import com.dellivery.ndr.ai.DecisionModels.Intent;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * System One classifier (gemini-decision-2). Returns calibrated probabilities with 0 output tokens.
 * Operates strictly on PII-redacted text. Falls back deterministically when GEMINI_API_KEY is absent.
 */
@Slf4j
@Service
public class GeminiDecisionService {

    private static final Set<String> CLOSING_ACKNOWLEDGMENTS = Set.of(
            "ok", "okay", "k", "kk", "okey", "okie",
            "thanks", "thank you", "thankyou", "thx", "ty", "thanks a lot", "thank you so much",
            "ok thanks", "okay thanks", "ok thank you", "okay thank you", "no thanks",
            "welcome", "you are welcome", "youre welcome", "ur welcome",
            "hmm", "hm", "hmmm", "noted", "got it", "understood",
            "alright", "all right", "fine", "cool", "great", "good", "nice", "done", "sure", "yep", "yup",
            "shukriya", "dhanyawad", "dhanyavaad", "nandri", "theek hai", "thik hai", "achha", "accha",
            "👍", "🙏", "👌"
    );

    private final String apiKey;
    private final String decisionModel;
    private final RestClient restClient;
    private final AiCostLedgerService costLedger;

    public GeminiDecisionService(
            @Value("${app.ai.api-key}") String apiKey,
            @Value("${app.ai.base-url}") String baseUrl,
            @Value("${app.ai.decision-model}") String decisionModel,
            RestClient.Builder builder,
            AiCostLedgerService costLedger
    ) {
        this.apiKey = apiKey;
        this.decisionModel = decisionModel;
        this.restClient = builder.baseUrl(baseUrl).build();
        this.costLedger = costLedger;
    }

    public DecisionResult classify(Long conversationId, String awb, String redactedText, String currentStatus) {
        return classify(conversationId, awb, redactedText, currentStatus, "", "");
    }

    public DecisionResult classify(
            Long conversationId,
            String awb,
            String redactedText,
            String currentStatus,
            String contextSummary,
            String recentHistory
    ) {
        long start = System.currentTimeMillis();
        String apiKey = this.apiKey;
        if (apiKey == null || apiKey.isBlank()) {
            log.info("[AI_DECISION] Triggered deterministic fallback (no GEMINI_API_KEY) awb={} convId={} status={}",
                    awb, conversationId, currentStatus);
            DecisionResult res = deterministicClassify(redactedText, currentStatus);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordDecisionUsage(conversationId, awb, "CLASSIFY_TURN", 0, 0, true, latency);
            return res;
        }

        try {
            String model = decisionModel;
            log.info("[AI_DECISION] Calling live model={} awb={} convId={} status={}", model, awb, conversationId, currentStatus);
            Map<String, String> intentCriteria = new LinkedHashMap<>();
            intentCriteria.put("OPT_OUT_REQUEST", "Customer wants to stop receiving messages/notifications (opt out).");
            intentCriteria.put("REFUSE_DELIVERY", "Customer wants to cancel the order, refuse delivery, or return to origin.");
            intentCriteria.put("ABUSIVE_OR_ANGRY", "Customer is angry, abusive, insulting, or threatening legal/police action.");
            intentCriteria.put("REQUEST_HUMAN", "Customer explicitly asks to talk to a human agent, manager, or receive a phone call.");
            intentCriteria.put("NOT_ORDERED", "Customer says they never placed this order or it is a fake order.");
            intentCriteria.put("CONFIRM_YES", "Customer confirms yes/proceed to the pending action.");
            intentCriteria.put("CONFIRM_NO", "Customer declines/says no to the pending confirmation prompt.");
            intentCriteria.put("PREPAID_SWITCH", "Customer wants to pay online / switch from COD to prepaid (UPI, card, etc.).");
            intentCriteria.put("ADDRESS_UPDATE", "Customer wants to update or correct their delivery address, landmark, or pincode.");
            intentCriteria.put("REATTEMPT", "Customer wants to reschedule or reattempt delivery (date/time slot).");
            intentCriteria.put("UNKNOWN", "Message is unclear or does not match any other intent.");

            Map<String, String> languageCriteria = new LinkedHashMap<>();
            languageCriteria.put("keep", "Keep the current conversation language.");
            languageCriteria.put("en", "Customer explicitly requested English or switched to English.");
            languageCriteria.put("hi", "Customer explicitly requested Hindi or switched to Hindi.");
            languageCriteria.put("ta", "Customer explicitly requested Tamil or switched to Tamil.");

            Map<String, Object> questions = Map.of(
                    "intent", Map.of(
                            "type", "choice",
                            "instructions", "Classify the redacted Indian D2C COD NDR customer message into the single best intent.",
                            "criteria", intentCriteria
                    ),
                    "opt_out", Map.of(
                            "type", "noul",
                            "instructions", "Is the customer asking to stop receiving messages or opt out of notifications?"
                    ),
                    "refusal", Map.of(
                            "type", "noul",
                            "instructions", "Is the customer refusing delivery or asking to cancel/return the order?"
                    ),
                    "escalation", Map.of(
                            "type", "noul",
                            "instructions", "Does this message require human escalation (angry, abusive, threatening, or requesting a human agent)?"
                    ),
                    "needs_generative_reply", Map.of(
                            "type", "noul",
                            "instructions", "If no fixed safety gate or confirmation template handles this turn, does replying helpfully require a free-form generative response?"
                    ),
                    "reply_required", Map.of(
                            "type", "noul",
                            "instructions", "Does this customer message require an outbound reply from the assistant? Return low probability for pure closing acknowledgments (e.g., ok, okay, thanks, thank you, welcome, hmm, noted, got it, alright, fine, cool), especially when the conversation status is already RESOLVED."
                    ),
                    "language", Map.of(
                            "type", "choice",
                            "instructions", "Only if the customer explicitly requests or switches to another language, pick that language; otherwise return keep.",
                            "criteria", languageCriteria
                    )
            );

            StringBuilder inputBuilder = new StringBuilder();
            inputBuilder.append("Current conversation status: ").append(currentStatus);
            if (contextSummary != null && !contextSummary.isBlank()) {
                inputBuilder.append("\nContext: ").append(contextSummary.trim());
            }
            if (recentHistory != null && !recentHistory.isBlank()) {
                inputBuilder.append("\nRecent conversation (redacted):\n").append(recentHistory.trim());
            }
            inputBuilder.append("\nRedacted customer message: ").append(redactedText);

            Map<String, Object> body = Map.of(
                    "model", model,
                    "input", inputBuilder.toString(),
                    "questions", questions
            );

            JsonNode resp = restClient.post()
                    .uri("/v1beta/decisions")
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            int sharedInput = 0;
            int questionTokens = 0;
            if (resp != null) {
                JsonNode usage = resp.path("usage");
                if (usage.has("totalInputTokens")) {
                    sharedInput = usage.get("totalInputTokens").asInt(0);
                } else if (usage.has("total_input_tokens")) {
                    sharedInput = usage.get("total_input_tokens").asInt(0);
                } else if (resp.has("total_input_tokens")) {
                    sharedInput = resp.get("total_input_tokens").asInt(0);
                } else if (resp.has("initial_input_tokens")) {
                    sharedInput = resp.get("initial_input_tokens").asInt(0);
                } else if (resp.has("usageMetadata")) {
                    sharedInput = resp.get("usageMetadata").path("promptTokenCount").asInt(0);
                }
                questionTokens = sumQuestionTokens(resp);
            }
            DecisionResult parsed = parseLiveDecisionResponse(resp, redactedText, currentStatus);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordDecisionUsage(conversationId, awb, "CLASSIFY_TURN", sharedInput, questionTokens, false, latency);
            log.info("[AI_DECISION] Live result awb={} convId={} intent={} conf={} latencyMs={} inTok={} qTok={}",
                    awb, conversationId, parsed.intent(), parsed.confidence(), latency, sharedInput, questionTokens);
            return new DecisionResult(
                    parsed.intent(),
                    parsed.confidence(),
                    parsed.optOutProbability(),
                    parsed.refusalProbability(),
                    parsed.escalationProbability(),
                    parsed.generativeReplyProbability(),
                    parsed.replyRequiredProbability(),
                    false,
                    sharedInput,
                    questionTokens,
                    parsed.replyLanguage()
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
        if (containsAny(text, "day after", "dayafter", "tomorro", "tomorrow", "today", "morning", "afternoon", "evening", "reattempt", "reschedule", "deliver", "parso", "parsoon", "kal", "aaj", "subah", "shaam", "dopahar", "2026-", "2027-")) {
            return new DecisionResult(Intent.REATTEMPT, 0.84, 0.0, 0.0, 0.0, 0.65, 1.0, true, 0, 0, null);
        }

        // Pure closing acknowledgments (No-Reply Turn) when not awaiting confirmation
        if (!"WAITING_FOR_CONFIRMATION".equalsIgnoreCase(currentStatus) && isClosingAcknowledgment(text)) {
            return new DecisionResult(Intent.UNKNOWN, 0.85, 0.0, 0.0, 0.0, 0.0, 0.05, true, 0, 0, null);
        }

        return new DecisionResult(Intent.UNKNOWN, 0.45, 0.05, 0.05, 0.05, 0.75, 1.0, true, 0, 0, null);
    }

    private static boolean isClosingAcknowledgment(String text) {
        String normalized = text
                .replaceAll("[.,!?;:'\"()\\[\\]{}\\-]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return !normalized.isEmpty() && CLOSING_ACKNOWLEDGMENTS.contains(normalized);
    }

    private DecisionResult parseLiveDecisionResponse(JsonNode resp, String redactedText, String currentStatus) {
        if (resp == null) {
            return deterministicClassify(redactedText, currentStatus);
        }
        try {
            // Support Gemini Decisions API response ({ answers: { intent: {...}, opt_out: {...}, ... }, usage: {...} })
            JsonNode answers = resp.path("answers");
            if (answers.isObject() && !answers.isEmpty()) {
                JsonNode intentAns = answers.path("intent");
                String choice = intentAns.path("choice").asText(intentAns.path("value").asText(""));
                if (!choice.isBlank()) {
                    Intent intent = Intent.valueOf(choice.trim().toUpperCase(Locale.ROOT));
                    double conf = clamp01(intentAns.path("confidence").asDouble(
                            intentAns.path("probabilities").path(choice).asDouble(0.85)));
                    double optOut = extractNoulProb(answers.path("opt_out"),
                            intent == Intent.OPT_OUT_REQUEST ? conf : 0.0);
                    double refusal = extractNoulProb(answers.path("refusal"),
                            intent == Intent.REFUSE_DELIVERY ? conf : 0.0);
                    double escalation = extractNoulProb(answers.path("escalation"),
                            (intent == Intent.ABUSIVE_OR_ANGRY || intent == Intent.REQUEST_HUMAN) ? conf : 0.0);
                    double genReply = extractNoulProb(answers.path("needs_generative_reply"),
                            intent == Intent.UNKNOWN ? 0.75 : 0.0);
                    double replyRequired = extractNoulProb(answers.path("reply_required"), 1.0);
                    String replyLanguage = parseReplyLanguage(answers.path("language"));
                    return new DecisionResult(intent, conf, optOut, refusal, escalation, genReply, replyRequired, false, 0, 0, replyLanguage);
                }
            }
            // Support array-shaped Decisions API responses ({ answers: [...] }) or JSON text inside candidates
            if (answers.isArray() && !answers.isEmpty()) {
                JsonNode first = answers.get(0);
                String choice = first.path("choice").asText(first.path("value").asText(""));
                double conf = first.path("probability").asDouble(first.path("confidence").asDouble(0.0));
                if (!choice.isBlank()) {
                    Intent intent = Intent.valueOf(choice.trim().toUpperCase(Locale.ROOT));
                    double genReply = intent == Intent.UNKNOWN ? 0.75 : 0.0;
                    double replyRequired = 1.0;
                    String replyLanguage = null;
                    for (JsonNode ans : answers) {
                        String id = ans.path("id").asText("");
                        if ("needs_generative_reply".equalsIgnoreCase(id)) {
                            genReply = extractNoulProb(ans, genReply);
                        } else if ("reply_required".equalsIgnoreCase(id)) {
                            replyRequired = extractNoulProb(ans, replyRequired);
                        } else if ("language".equalsIgnoreCase(id)) {
                            replyLanguage = parseReplyLanguage(ans);
                        }
                    }
                    return new DecisionResult(
                            intent,
                            conf > 0 ? conf : 0.85,
                            intent == Intent.OPT_OUT_REQUEST ? (conf > 0 ? conf : 0.85) : 0.0,
                            intent == Intent.REFUSE_DELIVERY ? (conf > 0 ? conf : 0.85) : 0.0,
                            (intent == Intent.ABUSIVE_OR_ANGRY || intent == Intent.REQUEST_HUMAN) ? (conf > 0 ? conf : 0.85) : 0.0,
                            genReply,
                            replyRequired,
                            false,
                            0,
                            0,
                            replyLanguage
                    );
                }
            }
            String text = resp.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
            if (!text.isBlank()) {
                // First try parsing strict JSON produced by responseSchema
                int braceStart = text.indexOf('{');
                int braceEnd = text.lastIndexOf('}');
                if (braceStart >= 0 && braceEnd > braceStart) {
                    JsonNode json = new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(text.substring(braceStart, braceEnd + 1));
                    String rawIntent = json.path("intent").asText("");
                    if (!rawIntent.isBlank()) {
                        Intent intent = Intent.valueOf(rawIntent.trim().toUpperCase(Locale.ROOT));
                        double conf = clamp01(json.path("confidence").asDouble(0.85));
                        double optOut = clamp01(json.path("optOutProbability").asDouble(intent == Intent.OPT_OUT_REQUEST ? conf : 0.0));
                        double refusal = clamp01(json.path("refusalProbability").asDouble(intent == Intent.REFUSE_DELIVERY ? conf : 0.0));
                        double escalation = clamp01(json.path("escalationProbability").asDouble(
                                (intent == Intent.ABUSIVE_OR_ANGRY || intent == Intent.REQUEST_HUMAN) ? conf : 0.0));
                        double genReply = json.has("generativeReplyProbability")
                                ? clamp01(json.path("generativeReplyProbability").asDouble(0.0))
                                : (intent == Intent.UNKNOWN ? 0.75 : 0.0);
                        double replyRequired = json.has("replyRequiredProbability")
                                ? clamp01(json.path("replyRequiredProbability").asDouble(1.0))
                                : 1.0;
                        return new DecisionResult(intent, conf, optOut, refusal, escalation, genReply, replyRequired, false, 0, 0, null);
                    }
                }
                String normalized = text.trim().toUpperCase(Locale.ROOT);
                for (Intent candidate : Intent.values()) {
                    if (normalized.contains(candidate.name())) {
                        return new DecisionResult(
                                candidate,
                                0.85,
                                candidate == Intent.OPT_OUT_REQUEST ? 0.85 : 0.0,
                                candidate == Intent.REFUSE_DELIVERY ? 0.85 : 0.0,
                                (candidate == Intent.ABUSIVE_OR_ANGRY || candidate == Intent.REQUEST_HUMAN) ? 0.85 : 0.0,
                                false,
                                0,
                                0
                        );
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Could not parse live Decision API output, falling back: {}", ex.getMessage());
        }
        return deterministicClassify(redactedText, currentStatus);
    }

    private static double extractNoulProb(JsonNode node, double fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return clamp01(fallback);
        }
        if (node.has("noul")) {
            return clamp01(node.get("noul").asDouble(fallback));
        }
        if (node.has("nolar")) {
            return clamp01(node.get("nolar").asDouble(fallback));
        }
        if (node.has("probability")) {
            return clamp01(node.get("probability").asDouble(fallback));
        }
        return clamp01(fallback);
    }

    private static int sumQuestionTokens(JsonNode resp) {
        JsonNode answers = resp.path("answers");
        if (answers.isArray() && !answers.isEmpty()) {
            int total = 0;
            boolean foundPerQuestion = false;
            for (JsonNode ans : answers) {
                if (ans.has("tokens")) {
                    total += ans.get("tokens").asInt(0);
                    foundPerQuestion = true;
                } else if (ans.has("question_tokens")) {
                    total += ans.get("question_tokens").asInt(0);
                    foundPerQuestion = true;
                }
            }
            if (foundPerQuestion) {
                return total;
            }
        }
        return resp.path("question_tokens").asInt(0);
    }

    private static String parseReplyLanguage(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String raw = node.path("choice").asText(node.path("value").asText("")).trim().toLowerCase(Locale.ROOT);
        return switch (raw) {
            case "en", "hi", "ta" -> raw;
            case "hinglish" -> "hi";
            default -> null;
        };
    }

    private static double clamp01(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return 0.0;
        return Math.max(0.0, Math.min(1.0, v));
    }

    private static boolean containsAny(String text, String... needles) {
        for (String n : needles) {
            if (text.contains(n)) return true;
        }
        return false;
    }
}
