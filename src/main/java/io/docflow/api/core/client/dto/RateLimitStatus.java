package io.docflow.api.core.client.dto;

/**
 * Where a client stands in its current one-minute rate limit window.
 *
 * @param limit         requests allowed per window (from the client's plan)
 * @param remaining     requests still allowed in this window, never below 0
 * @param resetSeconds  seconds until the window ends and the count starts again
 */
public record RateLimitStatus(int limit, int remaining, long resetSeconds) { }
