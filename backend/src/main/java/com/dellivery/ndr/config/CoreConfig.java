package com.dellivery.ndr.config;

import com.dellivery.ndr.auth.OpsAuthInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class CoreConfig {

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Bean
    public Clock istClock() {
        return Clock.system(ZoneId.of("Asia/Kolkata"));
    }

    @Bean
    public WebMvcConfigurer corsConfigurer(
            @Value("${app.ndr.cors-allowed-origins}") String corsAllowedOrigins,
            OpsAuthInterceptor opsAuthInterceptor
    ) {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                String[] origins = corsAllowedOrigins.split(",");
                for (int i = 0; i < origins.length; i++) {
                    origins[i] = origins[i].trim();
                }
                registry.addMapping("/**")
                        .allowedOriginPatterns(origins)
                        .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                        .allowedHeaders("*")
                        .allowCredentials(false);
            }

            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(opsAuthInterceptor)
                        .addPathPatterns("/v1/ops/**")
                        .excludePathPatterns("/v1/ops/stream");
            }
        };
    }
}
