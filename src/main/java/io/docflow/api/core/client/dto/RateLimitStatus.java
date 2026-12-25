package io.docflow.api.core.client.dto;

/**
 * Where a client stands against a per-minute rate limit (sliding window: the last 60 seconds).
 *
 * @param limit              requests allowed in any 60 seconds (from the client's plan)
 * @param remaining          requests that would still be allowed right now, never below 0
 * @param resetSeconds       seconds until the full limit is available again (at most 120:
 *                           a request keeps counting, less and less, until the end of the next minute)
 * @param retryAfterSeconds  seconds until the next request is allowed; 0 while requests remain
 */
public record RateLimitStatus(int limit, int remaining, long resetSeconds, long retryAfterSeconds) { }
