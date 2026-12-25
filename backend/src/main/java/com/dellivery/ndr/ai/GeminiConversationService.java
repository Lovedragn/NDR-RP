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
                    + "Always reply in the requested language (en, hi, hinglish, or ta).";

    private final AppProperties props;
    private final RestClient restClient;
    private final AiCostLedgerService costLedger;

    public GeminiConversationService(AppProperties props, RestClient.Builder builder, AiCostLedgerService costLedger) {
        this.props = props;
        this.restClient = builder.baseUrl(props.getAi().getBaseUrl()).build();
        this.costLedger = costLedger;
    }

    public String generateReply(Long conversationId, String awb, String language, String redactedUserMessage, String contextSummary) {
        long start = System.currentTimeMillis();
        String apiKey = props.getAi().getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            String fallback = deterministicReply(language, contextSummary);
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY", 0, 0, 0, 0, true, latency);
            return fallback;
        }

        try {
            String model = props.getAi().getGenerativeModel();
            // Explicitly omit temperature, topK, topP; always end on a user turn.
            Map<String, Object> body = Map.of(
                    "system_instruction", Map.of("parts", List.of(Map.of("text", SYSTEM_INSTRUCTION))),
                    "contents", List.of(Map.of(
                            "role", "user",
                            "parts", List.of(Map.of(
                                    "text", "Language: " + language
                                            + "\nContext: " + contextSummary
                                            + "\nCustomer (redacted): " + redactedUserMessage
                                            + "\nWrite one helpful WhatsApp reply."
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

            if (resp != null) {
                JsonNode meta = resp.path("usageMetadata");
                promptTokens = meta.path("promptTokenCount").asInt(0);
                cachedTokens = meta.path("cachedContentTokenCount").asInt(0);
                outputTokens = meta.path("candidatesTokenCount").asInt(0);
                thoughtTokens = meta.path("thoughtsTokenCount").asInt(0);
                replyText = resp.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText(null);
            }

            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY",
                    promptTokens, cachedTokens, outputTokens, thoughtTokens, false, latency);
            return (replyText == null || replyText.isBlank()) ? deterministicReply(language, contextSummary) : replyText.trim();
        } catch (Exception ex) {
            log.warn("Live Generative API call failed, falling back deterministically: {}", ex.getMessage());
            int latency = (int) (System.currentTimeMillis() - start);
            costLedger.recordGenerativeUsage(conversationId, awb, "GENERATE_REPLY_FALLBACK", 0, 0, 0, 0, true, latency);
            return deterministicReply(language, contextSummary);
        }
    }

    private String deterministicReply(String language, String contextSummary) {
        return switch (language) {
            case "hi" -> "धन्यवाद! कृपया अपनी पसंदीदा डिलीवरी तारीख (आज से 3 दिन के भीतर, रविवार को छोड़कर) और स्लॉट (morning/afternoon/evening) बताएं, या अपना अपडेट किया हुआ पता और पिनकोड साझा करें।";
            case "ta" -> "நன்றி! தயவுசெய்து விருப்பமான தேதி (இன்று முதல் 3 நாட்களுக்குள், ஞாயிறு தவிர) மற்றும் நேரம் (morning/afternoon/evening), அல்லது புதிய முகவரி மற்றும் பின்கோடை பகிரவும்.";
            case "hinglish" -> "Shukriya! Kripya apni preferred delivery date (aaj se +3 din, Sunday chhodkar) aur slot (morning/afternoon/evening) batayein, ya updated address aur pincode share karein.";
            default -> "Thank you! Please share your preferred IST delivery date (today through +3 days, excluding Sundays) and slot (morning/afternoon/evening), or submit your updated address with pincode.";
        };
    }
}
