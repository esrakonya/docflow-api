package io.docflow.api.infrastructure.util;

import io.docflow.api.core.client.dto.RateLimitStatus;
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

    public static HttpHeaders of(RateLimitStatus status) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(LIMIT, String.valueOf(status.limit()));
        headers.set(REMAINING, String.valueOf(status.remaining()));
        headers.set(RESET, String.valueOf(status.resetSeconds()));
        return headers;
    }
}
