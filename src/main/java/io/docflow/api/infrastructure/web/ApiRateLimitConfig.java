package io.docflow.api.infrastructure.web;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * The API-key endpoints (see SecurityConfig) minus the two uploads, which DocumentController
 * limits with the plan's lower upload limit.
 */
@Configuration
@RequiredArgsConstructor
public class ApiRateLimitConfig implements WebMvcConfigurer {

    private final ApiRateLimitInterceptor apiRateLimitInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiRateLimitInterceptor)
                .addPathPatterns("/api/v1/documents/**", "/api/v1/me/**", "/api/v1/billing/**")
                .excludePathPatterns("/api/v1/documents/upload", "/api/v1/documents/upload/batch");
    }
}
