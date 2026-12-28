package com.dellivery.ndr.service;

import com.dellivery.ndr.service.NdrPayloadParser.ParsedNdr;
import com.dellivery.ndr.service.NdrPayloadParser.ParsedPage;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NdrPayloadParserTest {

    private final NdrPayloadParser parser = new NdrPayloadParser(new ObjectMapper());

    @Test
    void parsesWebhookWithSupersetAliasesAndDefaultsAttemptToOne() throws Exception {
        String json = """
                {
                  "id": "wrapper-id",
                  "data": {
                    "ndr_id": "ndr-42",
                    "shipment": {
                      "tracking_number": "AWB-ALIAS-42",
                      "brand": "Snitch",
                      "cod_amount": "799.50"
                    },
                    "customer": {
                      "name": "Dev",
                      "address": { "zip": "560001", "city": "Bengaluru" }
                    },
                    "reason": "ADDRESS_ISSUE"
                  }
                }
                """;

        ParsedNdr parsed = parser.parseWebhook(json.getBytes(StandardCharsets.UTF_8));
        assertEquals("ndr-42", parsed.ndrId());
        assertEquals("AWB-ALIAS-42", parsed.payload().awb());
        assertEquals("Snitch", parsed.payload().brandCode());
        assertEquals("Snitch", parsed.payload().brandName());
        assertEquals("Dev", parsed.payload().customerName());
        assertEquals("560001", parsed.payload().pincode());
        assertEquals("ADDRESS_ISSUE", parsed.payload().reasonCode());
        assertEquals(0, new BigDecimal("799.50").compareTo(parsed.payload().codAmount()));
        assertEquals(1, parsed.payload().attemptNo());
    }

    @Test
    void parsesFeedPageSkippingItemsWithoutAwbAndPreferringNdrIdOverId() {
        String json = """
                {
                  "items": [
                    { "reason": "IGNORED_NO_AWB" },
                    {
                      "id": "feed-wrapper",
                      "data": {
                        "ndrId": "ndr-feed-7",
                        "shipment_awb": "AWB-FEED-7",
                        "attempt": "3",
                        "customer": { "address": { "postal_code": "110001" } }
                      }
                    }
                  ],
                  "next_page": "2"
                }
                """;

        ParsedPage page = parser.parseFeedPage(json);
        assertEquals(1, page.items().size());
        assertEquals(2, page.nextPage());
        ParsedNdr item = page.items().get(0);
        assertEquals("ndr-feed-7", item.ndrId());
        assertEquals("AWB-FEED-7", item.payload().awb());
        assertEquals(3, item.payload().attemptNo());
        assertEquals("110001", item.payload().pincode());
    }

    @Test
    void rejectsNonObjectWebhookAndHandlesBlankFeedPage() {
        assertThrows(IllegalArgumentException.class,
                () -> parser.parseWebhook("[1,2,3]".getBytes(StandardCharsets.UTF_8)));

        ParsedPage blank = parser.parseFeedPage("   ");
        assertEquals(0, blank.items().size());
        assertNull(blank.nextPage());
    }
}
