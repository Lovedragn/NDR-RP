package com.dellivery.ndr.api;

import com.dellivery.ndr.auth.AdminAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Optional;

@Component
public class OpsAuthInterceptor implements HandlerInterceptor {

    public static final String USER_EMAIL_ATTR = "opsUserEmail";

    private final AdminAuthService authService;

    public OpsAuthInterceptor(AdminAuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        Optional<String> emailOpt = authService.extractEmail(authHeader);
        if (emailOpt.isPresent()) {
            request.setAttribute(USER_EMAIL_ATTR, emailOpt.get());
            return true;
        }
        if (authService.isValidToken(authHeader)) {
            return true;
        }
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"Authentication required\"}");
        return false;
    }
}
