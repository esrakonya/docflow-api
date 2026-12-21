package io.docflow.api.infrastructure.util;

import io.docflow.api.core.client.dto.RateLimitStatus;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;

/**
 * Turns a {@link RateLimitStatus} into response headers, so the successful
 * upload response and the 429 error use the same names and values.
 */
public final class RateLimitHeaders {

    public static final String LIMIT = "X-RateLimit-Limit";
    public static final String REMAINING = "X-RateLimit-Remaining";
    public static final String RESET = "X-RateLimit-Reset";

    private RateLimitHeaders() { }

    /**
     * Writes the headers straight onto the servlet response. Called right after the rate limit
     * check, so they stay on the response even when the upload is rejected afterwards (for
     * example 400 for an unsupported file): that request still used one from the window.
     */
    public static void apply(HttpServletResponse response, RateLimitStatus status) {
        of(status).forEach((name, values) -> response.setHeader(name, values.getFirst()));
    }

    public static HttpHeaders of(RateLimitStatus status) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(LIMIT, String.valueOf(status.limit()));
        headers.set(REMAINING, String.valueOf(status.remaining()));
        headers.set(RESET, String.valueOf(status.resetSeconds()));
        return headers;
    }
}
