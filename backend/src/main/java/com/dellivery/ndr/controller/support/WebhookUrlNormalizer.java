package com.dellivery.ndr.controller.support;

import java.net.URI;
import java.util.Locale;

public final class WebhookUrlNormalizer {

    public static final String WEBHOOK_PATH = "/v1/webhooks/ndr";

    private WebhookUrlNormalizer() {}

    public static String normalize(String rawUrl, boolean requireHttps) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("Webhook callback URL is required (set WEBHOOK_PUBLIC_URL or pass url in request body)");
        }
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }

        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid webhook callback URL: " + rawUrl, ex);
        }

        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null || host.isBlank()) {
            throw new IllegalArgumentException("Webhook callback URL must include scheme and host: " + rawUrl);
        }
        String lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(lowerScheme) && !"https".equals(lowerScheme)) {
            throw new IllegalArgumentException("Webhook callback URL must use http or https scheme");
        }
        if (requireHttps && !"https".equals(lowerScheme)) {
            throw new IllegalArgumentException("Production webhook callback URL must use https://");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Webhook callback URL must not include query parameters or fragments");
        }

        String path = uri.getRawPath();
        if (path != null && path.endsWith(WEBHOOK_PATH)) {
            return trimmed;
        }
        return trimmed + WEBHOOK_PATH;
    }
}
