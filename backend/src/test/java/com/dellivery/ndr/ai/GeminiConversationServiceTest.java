package com.dellivery.ndr.ai;

import com.dellivery.ndr.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiConversationServiceTest {

    private AppProperties props;
    private MockRestServiceServer mockServer;
    private AiCostLedgerService costLedger;
    private GeminiConversationService service;

    @BeforeEach
    void setUp() {
        props = new AppProperties();
        props.getAi().setBaseUrl("https://gemini.test");
        props.getAi().setApiKey("test-gemini-key");
        props.getAi().setGenerativeModel("gemini-3.5-flash-lite");

        costLedger = mock(AiCostLedgerService.class);
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        service = new GeminiConversationService(props, builder, costLedger);
    }

    @Test
    void systemInstructionForbidsClaimingUnconfirmedActions() {
        String responseJson = """
                {
                  "usageMetadata": {
                    "promptTokenCount": 50,
                    "candidatesTokenCount": 12
                  },
                  "candidates": [
                    {
                      "finishReason": "STOP",
                      "content": {
                        "parts": [
                          { "text": "Please confirm your preferred date and slot." }
                        ]
                      }
                    }
                  ]
                }
                """;

        mockServer.expect(requestTo("https://gemini.test/v1beta/models/gemini-3.5-flash-lite:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-gemini-key"))
                .andExpect(jsonPath("$.system_instruction.parts[0].text").value(allOf(
                        containsStringIgnoringCase("reattempt"),
                        containsStringIgnoringCase("address update"),
                        containsStringIgnoringCase("prepaid switch"),
                        containsStringIgnoringCase("RTO"),
                        containsStringIgnoringCase("scheduled"),
                        containsStringIgnoringCase("updated"),
                        containsStringIgnoringCase("completed"),
                        containsStringIgnoringCase("confirmed")
                )))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        String reply = service.generateReply(
                1L, "AWB-TEST", "en", "monday afternoon ok?", "status=COLLECTING_DETAILS", "");
        assertEquals("Please confirm your preferred date and slot.", reply);
        mockServer.verify();
    }
}
