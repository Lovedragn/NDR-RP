package com.dellivery.ndr.auth;

import com.dellivery.ndr.auth.AdminAuthService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OpsAuthInterceptorTest {

    @Test
    void allowsOptionsPreflightWithoutCheckingToken() throws Exception {
        AdminAuthService auth = mock(AdminAuthService.class);
        OpsAuthInterceptor interceptor = new OpsAuthInterceptor(auth);

        MockHttpServletRequest req = new MockHttpServletRequest("OPTIONS", "/v1/ops/shipments");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(req, resp, new Object()));
        verifyNoInteractions(auth);
    }

    @Test
    void setsEmailAttributeAndAllowsValidBearerToken() throws Exception {
        AdminAuthService auth = mock(AdminAuthService.class);
        when(auth.extractEmail("Bearer ok")).thenReturn(Optional.of("admin@dellivery.demo"));
        OpsAuthInterceptor interceptor = new OpsAuthInterceptor(auth);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/v1/ops/preferences");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer ok");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(req, resp, new Object()));
        assertEquals("admin@dellivery.demo", req.getAttribute(OpsAuthInterceptor.USER_EMAIL_ATTR));
    }

    @Test
    void rejectsInvalidOrMissingTokenWith401Json() throws Exception {
        AdminAuthService auth = mock(AdminAuthService.class);
        when(auth.extractEmail("Bearer bad")).thenReturn(Optional.empty());
        when(auth.isValidToken("Bearer bad")).thenReturn(false);
        OpsAuthInterceptor interceptor = new OpsAuthInterceptor(auth);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/v1/ops/shipments");
        req.addHeader(HttpHeaders.AUTHORIZATION, "Bearer bad");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(req, resp, new Object()));
        assertEquals(401, resp.getStatus());
        assertTrue(resp.getContentAsString().contains("Authentication required"));
    }
}
