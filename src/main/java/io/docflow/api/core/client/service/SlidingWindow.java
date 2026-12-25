package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.RateLimitStatus;

/**
 * The arithmetic of the sliding window counter. Each client has one counter per clock minute.
 * The last 60 seconds are estimated as the previous minute's count, weighted by the share of
 * that minute still inside the last 60 seconds, plus this minute's count:
 *
 * <pre>
 *   used = previous x (1 - elapsed / 60) + current
 * </pre>
 *
 * A request is allowed while {@code used + 1 <= limit}. So a client cannot send a full limit at
 * the end of one minute and another full limit at the start of the next, as a fixed window allows.
 * The estimate assumes the previous minute's requests were spread evenly; Cloudflare uses the
 * same method and found it close enough on real traffic.
 */
final class SlidingWindow {

    static final int WINDOW_SECONDS = 60;

    private SlidingWindow() { }

    /**
     * The share of the previous minute still inside the last 60 seconds, rounded to 6 decimals.
     * The Redis script decides with this value and Java reports with it, so the two agree.
     */
    static double previousWeight(double elapsedSeconds) {
        return Math.round((1 - elapsedSeconds / WINDOW_SECONDS) * 1_000_000) / 1_000_000.0;
    }

    /**
     * Where the client stands after the Redis script ran.
     *
     * @param current         this minute's count (including this request, if it was allowed)
     * @param previous        the previous minute's count
     * @param elapsedSeconds  seconds since this minute started, 0 to 60
     */
    static RateLimitStatus status(int limit, long current, long previous, double elapsedSeconds) {
        double used = previous * previousWeight(elapsedSeconds) + current;
        int remaining = (int) Math.max(0, Math.floor(limit - used));
        double toMinuteEnd = WINDOW_SECONDS - elapsedSeconds;

        // This minute's requests count until the end of the next minute; the previous minute's
        // requests until the end of this one.
        double reset = current > 0 ? toMinuteEnd + WINDOW_SECONDS : previous > 0 ? toMinuteEnd : 0;

        long retryAfter = remaining > 0 ? 0 : wholeSecondsAfter(secondsUntilNextRequest(limit, current, previous, elapsedSeconds));
        return new RateLimitStatus(limit, remaining, (long) Math.ceil(reset), retryAfter);
    }

    private static double secondsUntilNextRequest(int limit, long current, long previous, double elapsedSeconds) {
        double toMinuteEnd = WINDOW_SECONDS - elapsedSeconds;
        if (current + 1 <= limit && previous > 0) {
            // Within this minute: wait until previous x (1 - (elapsed + t) / 60) <= limit - current - 1.
            double t = WINDOW_SECONDS * (1 - (double) (limit - current - 1) / previous) - elapsedSeconds;
            return Math.max(0, t);
        }
        // This minute alone is full. In the next minute it becomes "previous" and slides out:
        // current x (1 - t / 60) + 1 <= limit. The minute before this one no longer counts by then.
        double t = WINDOW_SECONDS * (1 - (double) (limit - 1) / current);
        return toMinuteEnd + Math.max(0, t);
    }

    // Whole seconds strictly after the moment, so a client that waits exactly this long is never early.
    private static long wholeSecondsAfter(double seconds) {
        return (long) Math.floor(seconds) + 1;
    }
}
