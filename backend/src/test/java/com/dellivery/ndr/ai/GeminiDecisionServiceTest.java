package com.dellivery.ndr.ai;

import com.dellivery.ndr.ai.DecisionModels.DecisionResult;
import com.dellivery.ndr.ai.DecisionModels.Intent;
import com.dellivery.ndr.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiDecisionServiceTest {

    private AppProperties props;
    private MockRestServiceServer mockServer;
    private AiCostLedgerService costLedger;
    private GeminiDecisionService service;

    @BeforeEach
    void setUp() {
        props = new AppProperties();
        props.getAi().setBaseUrl("https://gemini.test");
        props.getAi().setApiKey("test-gemini-key");
        props.getAi().setDecisionModel("gemini-decision-2");

        costLedger = mock(AiCostLedgerService.class);
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        service = new GeminiDecisionService(props, builder, costLedger);
    }

    @Test
    void sendsApiKeyInHeaderNotQueryParamAndSumsPerQuestionTokens() {
        String responseJson = """
                {
                  "initial_input_tokens": 120,
                  "answers": [
                    { "id": "intent", "choice": "REFUSE_DELIVERY", "probability": 0.93, "tokens": 18 },
                    { "id": "safety", "choice": "OK", "probability": 0.99, "tokens": 12 }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://gemini.test/v1beta/decisions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        DecisionResult res = service.classify(42L, "AWB1", "cancel my order", "WAITING_FOR_CUSTOMER");

        assertFalse(res.fallbackMode());
        assertEquals(Intent.REFUSE_DELIVERY, res.intent());
        assertEquals(120, res.sharedInputTokens());
        assertEquals(30, res.questionTokens());
        verify(costLedger).recordDecisionUsage(eq(42L), eq("AWB1"), eq("CLASSIFY_TURN"), eq(120), eq(30), eq(false), org.mockito.ArgumentMatchers.anyInt());
        mockServer.verify();
    }

    @Test
    void parsesNeedsGenerativeReplyAndSendsSharedContextToDecisionsApi() {
        String responseJson = """
                {
                  "usage": { "totalInputTokens": 210 },
                  "question_tokens": 40,
                  "answers": {
                    "intent": { "choice": "REATTEMPT", "confidence": 0.82 },
                    "opt_out": { "noul": 0.02 },
                    "refusal": { "noul": 0.05 },
                    "escalation": { "noul": 0.01 },
                    "needs_generative_reply": { "noul": 0.78 }
                  }
                }
                """;

        mockServer.expect(requestTo("https://gemini.test/v1beta/decisions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.questions.needs_generative_reply.type").value("noul"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.input").value(org.hamcrest.Matchers.containsString("BOT: Which slot works?")))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        DecisionResult res = service.classify(
                99L, "AWB2", "morning", "COLLECTING_DETAILS",
                "status=COLLECTING_DETAILS, reason=CUSTOMER_UNAVAILABLE",
                "BOT: Which slot works?\nCUSTOMER: tomorrow"
        );

        assertFalse(res.fallbackMode());
        assertEquals(Intent.REATTEMPT, res.intent());
        assertEquals(0.78, res.generativeReplyProbability(), 1e-6);
        assertEquals(210, res.sharedInputTokens());
        assertEquals(40, res.questionTokens());
        mockServer.verify();
    }

    @Test
    void deterministicFallbackSetsGenerativeReplyProbability() {
        DecisionResult unknown = service.deterministicClassify("hmm maybe later idk", "WAITING_FOR_CUSTOMER");
        assertEquals(Intent.UNKNOWN, unknown.intent());
        assertEquals(0.75, unknown.generativeReplyProbability(), 1e-6);

        DecisionResult reattempt = service.deterministicClassify("tomorrow", "WAITING_FOR_CUSTOMER");
        assertEquals(Intent.REATTEMPT, reattempt.intent());
        assertEquals(0.65, reattempt.generativeReplyProbability(), 1e-6);

        DecisionResult refusal = service.deterministicClassify("cancel my order", "WAITING_FOR_CUSTOMER");
        assertEquals(Intent.REFUSE_DELIVERY, refusal.intent());
        assertEquals(0.0, refusal.generativeReplyProbability(), 1e-6);

        DecisionResult optOut = service.deterministicClassify("stop texting", "WAITING_FOR_CUSTOMER");
        assertEquals(Intent.OPT_OUT_REQUEST, optOut.intent());
        assertEquals(0.0, optOut.generativeReplyProbability(), 1e-6);
    }

    @Test
    void parsesModelDrivenLanguageSwitchAndKeepReturnsNull() {
        String switchJson = """
                {
                  "usage": { "totalInputTokens": 150 },
                  "question_tokens": 30,
                  "answers": {
                    "intent": { "choice": "ADDRESS_UPDATE", "confidence": 0.90 },
                    "opt_out": { "noul": 0.01 },
                    "refusal": { "noul": 0.01 },
                    "escalation": { "noul": 0.01 },
                    "needs_generative_reply": { "noul": 0.10 },
                    "language": { "choice": "hinglish" }
                  }
                }
                """;
        mockServer.expect(requestTo("https://gemini.test/v1beta/decisions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.questions.language.type").value("choice"))
                .andRespond(withSuccess(switchJson, MediaType.APPLICATION_JSON));

        DecisionResult switched = service.classify(1L, "AWB-LANG", "please reply in hinglish", "WAITING_FOR_CUSTOMER");
        assertEquals("hinglish", switched.replyLanguage());
        mockServer.verify();

        mockServer.reset();
        String keepJson = """
                {
                  "usage": { "totalInputTokens": 150 },
                  "question_tokens": 30,
                  "answers": {
                    "intent": { "choice": "UNKNOWN", "confidence": 0.50 },
                    "language": { "choice": "keep" }
                  }
                }
                """;
        mockServer.expect(requestTo("https://gemini.test/v1beta/decisions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(keepJson, MediaType.APPLICATION_JSON));

        DecisionResult kept = service.classify(1L, "AWB-LANG", "kal subah", "WAITING_FOR_CUSTOMER");
        assertEquals(null, kept.replyLanguage());
        mockServer.verify();
    }

    @Test
    void sendsReplyRequiredNoulQuestionAndDefaultsToOneWhenMissing() {
        String ackJson = """
                {
                  "usage": { "totalInputTokens": 140 },
                  "question_tokens": 35,
                  "answers": {
                    "intent": { "choice": "UNKNOWN", "confidence": 0.85 },
                    "opt_out": { "noul": 0.01 },
                    "refusal": { "noul": 0.01 },
                    "escalation": { "noul": 0.01 },
                    "needs_generative_reply": { "noul": 0.05 },
                    "reply_required": { "noul": 0.08 },
                    "language": { "choice": "keep" }
                  }
                }
                """;
        mockServer.expect(requestTo("https://gemini.test/v1beta/decisions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.questions.reply_required.type").value("noul"))
                .andRespond(withSuccess(ackJson, MediaType.APPLICATION_JSON));

        DecisionResult ack = service.classify(10L, "AWB-ACK", "thanks!", "RESOLVED");
        assertEquals(0.08, ack.replyRequiredProbability(), 1e-6);
        assertEquals(true, ack.shouldSuppressReply(0.50));
        mockServer.verify();

        mockServer.reset();
        String missingFieldJson = """
                {
                  "usage": { "totalInputTokens": 140 },
                  "question_tokens": 35,
                  "answers": {
                    "intent": { "choice": "UNKNOWN", "confidence": 0.55 }
                  }
                }
                """;
        mockServer.expect(requestTo("https://gemini.test/v1beta/decisions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(missingFieldJson, MediaType.APPLICATION_JSON));

        DecisionResult omitted = service.classify(11L, "AWB-ACK-2", "where is my order?", "WAITING_FOR_CUSTOMER");
        assertEquals(1.0, omitted.replyRequiredProbability(), 1e-6);
        assertFalse(omitted.shouldSuppressReply(0.50));
        mockServer.verify();
    }

    @Test
    void deterministicFallbackMarksPureClosingAcknowledgmentsAsNoReplyTurn() {
        for (String ack : new String[]{"ok", "okay!", "thanks", "Thank you.", "welcome", "hmm", "got it", "shukriya"}) {
            DecisionResult res = service.deterministicClassify(ack, "RESOLVED");
            assertEquals(true, res.shouldSuppressReply(0.50), "Expected No-Reply Turn for: " + ack);
            assertEquals(0.0, res.generativeReplyProbability(), 1e-6);
        }

        // Non-closing message containing "ok" must still require a reply
        DecisionResult substantive = service.deterministicClassify("ok when will it arrive?", "RESOLVED");
        assertFalse(substantive.shouldSuppressReply(0.50));

        // While awaiting confirmation, "ok" confirms YES rather than suppressing reply
        DecisionResult confirmOk = service.deterministicClassify("ok", "WAITING_FOR_CONFIRMATION");
        assertEquals(Intent.CONFIRM_YES, confirmOk.intent());
        assertFalse(confirmOk.shouldSuppressReply(0.50));
    }
}
