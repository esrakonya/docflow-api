package io.docflow.api.infrastructure.web;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.service.RateLimitingService;
import io.docflow.api.infrastructure.util.RateLimitHeaders;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Counts every API-key call except the uploads against the client's API limit and adds the
 * X-RateLimit-* headers. Runs before the controller, after the API key was authenticated.
 * Over the limit it throws RateLimitExceededException, which GlobalExceptionHandler turns
 * into the same 429 with Retry-After as an upload over its limit.
 */
@Component
@RequiredArgsConstructor
public class ApiRateLimitInterceptor implements HandlerInterceptor {

    private final RateLimitingService rateLimitingService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof ApiClientDto client) {
            rateLimitingService.checkApiRateLimit(client)
                    .ifPresent(status -> RateLimitHeaders.apply(response, status));
        }
        return true;
    }
}
