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

        mockServer.expect(requestTo("https://gemini.test/v1beta/models/gemini-decision-2:generateContent"))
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
}
