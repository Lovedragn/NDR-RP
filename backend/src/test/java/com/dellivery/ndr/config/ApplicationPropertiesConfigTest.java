package com.dellivery.ndr.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationPropertiesConfigTest {

    private MockEnvironment renderEnvironment() {
        return new MockEnvironment()
                .withProperty("PORT", "10000")
                .withProperty("DB_URL", "jdbc:postgresql://pooler.example.com:5432/postgres?sslmode=require")
                .withProperty("DB_USERNAME", "postgres.ref")
                .withProperty("DB_PASSWORD", "test-db-password")
                .withProperty("REDIS_URL", "REDACTED_REDIS_URL")
                .withProperty("APP_REDIS_ENABLED", "true")
                .withProperty("TMS_BASE_URL", "https://d2fx6o52qv8n2b.cloudfront.net")
                .withProperty("TMS_API_KEY", "test-tms-key")
                .withProperty("APP_TMS_POLLING_ENABLED", "true")
                .withProperty("WEBHOOK_PUBLIC_URL", "https://api.example.com/webhooks/tms")
                .withProperty("TMS_WEBHOOK_SECRET", "test-webhook-secret")
                .withProperty("GEMINI_API_KEY", "test-gemini-key")
                .withProperty("GEMINI_DECISION_MODEL", "gemini-decision-2")
                .withProperty("GEMINI_GENERATIVE_MODEL", "gemini-3.5-flash-lite")
                .withProperty("ADMIN_TOKEN_SECRET", "test-admin-secret")
                .withProperty("CORS_ALLOWED_ORIGINS", "https://*.vercel.app,http://localhost:3000")
                .withProperty("USD_TO_INR", "85.00");
    }

    @Test
    void applicationPropertiesResolvesAllPlaceholdersWithRenderEnvVars() throws IOException {
        Properties props = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));
        MockEnvironment env = renderEnvironment();
        props.stringPropertyNames().forEach(key -> env.setProperty(key, props.getProperty(key)));

        List<String> unresolved = new ArrayList<>();
        for (String key : props.stringPropertyNames()) {
            try {
                String resolved = env.resolveRequiredPlaceholders(props.getProperty(key));
                if (resolved.contains("${")) {
                    unresolved.add(key + "=" + resolved);
                }
            } catch (IllegalArgumentException ex) {
                unresolved.add(key + " -> " + ex.getMessage());
            }
        }

        assertThat(unresolved)
                .as("All placeholders in application.properties must resolve with Render env vars")
                .isEmpty();

        assertThat(env.getProperty("spring.datasource.hikari.maximum-pool-size", Integer.class)).isEqualTo(5);
        assertThat(env.getProperty("spring.datasource.hikari.minimum-idle", Integer.class)).isEqualTo(1);
        assertThat(env.getProperty("app.queue.worker-threads", Integer.class)).isEqualTo(2);
        assertThat(env.getProperty("app.queue.workers-enabled", Boolean.class)).isTrue();
        assertThat(env.getProperty("app.queue.poll-interval-ms", Long.class)).isEqualTo(500L);
        assertThat(env.getProperty("app.queue.max-retries", Integer.class)).isEqualTo(5);
        assertThat(env.getProperty("app.queue.visibility-timeout-seconds", Integer.class)).isEqualTo(10);
        assertThat(env.getProperty("app.queue.name")).isEqualTo("ndr_events");
        assertThat(env.getProperty("app.queue.dlq-name")).isEqualTo("ndr_events_dlq");
        assertThat(env.getProperty("app.ai.base-url")).isEqualTo("https://generativelanguage.googleapis.com");
    }
}
