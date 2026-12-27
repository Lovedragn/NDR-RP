package com.dellivery.ndr.ai;

import com.dellivery.ndr.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * System Two multilingual reply generator (gemini-3.5-flash-lite).
 * API constraints enforced: NEVER send custom temperature, topK, or topP; NEVER end on a model turn.
 */
@Service
public class GeminiConversationService {

    private static final Logger log = LoggerFactory.getLogger(GeminiConversationService.class);

    private static final String SYSTEM_INSTRUCTION =
            "You are Dellivery NDR Rescue assistant. Keep replies concise, polite, and policy-safe. "
                    + "Never promise discounts, refunds, or free delivery. Never ask for raw sensitive IDs. "
                    + "Delivery reattempt policy: valid IST dates are today through +3 days excluding Sundays; valid slots are morning, afternoon, and evening only (no night deliveries). "
                    + "Never claim that a reattempt, address update, prepaid switch, or RTO has been scheduled, updated, or completed unless the action has already been confirmed and executed. "
                    + "Always reply in the requested language (en, hi, or ta).";

    private final AppProperties props;
    private final RestClient restClient;
    private final AiCostLedgerService costLedger;

    public GeminiConversationService(AppProperties props, RestClient.Builder builder, AiCostLedgerService costLedger) {
        this.props = props;
        this.restClient = builder.baseUrl(props.getAi().getBaseUrl()).build();
        this.costLedger = costLedger;
    }

    public String generateReply(Long conversationId, String awb, String language, String redactedUserMessage, String contextSummary) {
        return generateReply(conversationId, awb, language, redactedUserMessage, contextSummary, "");
    }

    public String generateReply(
            Long conversationId,
            String awb,
            String language,
            String redactedUserMessage,
            String contextSummary,
            String recentHistory
    ) {
        long start = System.currentTimeMillis();
        String apiKey = props.getAi().getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            log.info("[AI_GEN] Triggered deterministic reply fallback (no GEMINI_API_KEY) awb={} convId={} lang={}",
                    awb, conversationId, language);
            String fallback = deterministicReply(language, contextSummary);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY", 0, 0, 0, 0, true, latency);
            return fallback;
        }

        try {
            String model = props.getAi().getGenerativeModel();
            log.info("[AI_GEN] Calling live model={} awb={} convId={} lang={}", model, awb, conversationId, language);
            String historySection = (recentHistory == null || recentHistory.isBlank())
                    ? ""
                    : "\nRecent conversation (redacted):\n" + recentHistory.trim();
            // Explicitly omit temperature, topK, topP; always end on a user turn.
            Map<String, Object> body = Map.of(
                    "system_instruction", Map.of("parts", List.of(Map.of("text", SYSTEM_INSTRUCTION))),
                    "contents", List.of(Map.of(
                            "role", "user",
                            "parts", List.of(Map.of(
                                    "text", "Language: " + language
                                            + "\nContext: " + contextSummary
                                            + historySection
                                            + "\nCustomer (redacted): " + redactedUserMessage
                                            + "\nWrite one complete, helpful WhatsApp reply."
                            ))
                    ))
            );
            JsonNode resp = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            int promptTokens = 0;
            int cachedTokens = 0;
            int outputTokens = 0;
            int thoughtTokens = 0;
            String replyText = null;
            String finishReason = "";

            if (resp != null) {
                JsonNode meta = resp.path("usageMetadata");
                promptTokens = meta.path("promptTokenCount").asInt(0);
                cachedTokens = meta.path("cachedContentTokenCount").asInt(0);
                outputTokens = meta.path("candidatesTokenCount").asInt(0);
                thoughtTokens = meta.path("thoughtsTokenCount").asInt(0);
                JsonNode candidate = resp.path("candidates").path(0);
                finishReason = candidate.path("finishReason").asText("");
                replyText = candidate.path("content").path("parts").path(0).path("text").asText(null);
            }

            int latency = (int) (System.currentTimeMillis() - start);
            boolean incomplete = !finishReason.isBlank() && !"STOP".equalsIgnoreCase(finishReason);
            if (incomplete) {
                log.warn("Live Generative API reply incomplete (finishReason={}) for awb={}, falling back deterministically.",
                        finishReason, awb);
                costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY_TRUNCATED_FALLBACK",
                        promptTokens, cachedTokens, outputTokens, thoughtTokens, false, latency);
                return deterministicReply(language, contextSummary);
            }

            costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY",
                    promptTokens, cachedTokens, outputTokens, thoughtTokens, false, latency);
            log.info("[AI_GEN] Live reply complete awb={} convId={} finishReason={} latencyMs={} inTok={} outTok={}",
                    awb, conversationId, finishReason, latency, promptTokens, outputTokens);
            return (replyText == null || replyText.isBlank()) ? deterministicReply(language, contextSummary) : replyText.trim();
        } catch (Exception ex) {
            log.warn("Live Generative API call failed, falling back deterministically: {}", ex.getMessage());
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY_FALLBACK", 0, 0, 0, 0, true, latency);
            return deterministicReply(language, contextSummary);
        }
    }

    private String deterministicReply(String language, String contextSummary) {
        String ctx = contextSummary == null ? "" : contextSummary.toUpperCase();
        if (ctx.contains("ADDRESS_ISSUE") || ctx.contains("INCORRECT_ADDRESS")
                || ctx.contains("WRONG_ADDRESS") || ctx.contains("ADDRESS_UPDATE")) {
            return switch (language) {
                case "hi" -> "धन्यवाद! पता अपडेट करने के लिए कृपया घर/फ्लैट नंबर, गली, लैंडमार्क, शहर और 6-अंकों का पिनकोड साझा करें (या नीचे 'Update Address' फॉर्म का उपयोग करें) ताकि हम सेवा उपलब्धता जांच कर दोबारा डिलीवरी कर सकें।";
                case "ta" -> "நன்றி! முகவரியை புதுப்பிக்க வீடு/பிளாட் எண், தெரு, அடையாளம், நகரம் மற்றும் 6 இலக்க பின்கோடை பகிரவும் (அல்லது கீழே உள்ள 'Update Address' படிவத்தைப் பயன்படுத்தவும்).";
                default -> "Thank you! To update your delivery address, please share your house/flat number, street, nearby landmark, city, and 6-digit pincode (or use the Update Address form below) so we can verify serviceability before reattempting.";
            };
        }
        return switch (language) {
            case "hi" -> "धन्यवाद! कृपया अपनी पसंदीदा डिलीवरी तारीख (आज से 3 दिन के भीतर, रविवार को छोड़कर) और स्लॉट (morning/afternoon/evening) बताएं, या अपना अपडेट किया हुआ पता और पिनकोड साझा करें।";
            case "ta" -> "நன்றி! தயவுசெய்து விருப்பமான தேதி (இன்று முதல் 3 நாட்களுக்குள், ஞாயிறு தவிர) மற்றும் நேரம் (morning/afternoon/evening), அல்லது புதிய முகவரி மற்றும் பின்கோடை பகிரவும்.";
            default -> "Thank you! Please share your preferred IST delivery date (today through +3 days, excluding Sundays) and slot (morning/afternoon/evening), or submit your updated address with pincode.";
        };
    }
}
