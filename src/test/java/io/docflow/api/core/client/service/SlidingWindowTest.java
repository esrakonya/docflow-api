package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.RateLimitStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The arithmetic of the sliding window counter, without Redis. A minute's count is
 * estimated as: previous minute's count x the share of it still inside the last 60 seconds,
 * plus this minute's count.
 */
class SlidingWindowTest {

    @Test
    @DisplayName("The previous minute counts by the share of it still inside the last 60 seconds")
    void previousMinuteCountsByItsShare() {
        // 15 s into this minute, 45 s of the previous one are still inside: 50 x 0.75 + 20 = 57.5.
        RateLimitStatus status = SlidingWindow.status(60, 20, 50, 15.0);

        assertThat(status.limit()).isEqualTo(60);
        assertThat(status.remaining()).isEqualTo(2);
    }

    @Test
    @DisplayName("The share of the previous minute is what the Redis script is given")
    void previousWeight() {
        assertThat(SlidingWindow.previousWeight(15.0)).isEqualTo(0.75);
        assertThat(SlidingWindow.previousWeight(0.0)).isEqualTo(1.0);
        assertThat(SlidingWindow.previousWeight(59.999)).isBetween(0.0, 0.0001);
    }

    @Test
    @DisplayName("Reset is when neither minute counts any more: the end of the next minute while this one has requests")
    void resetWhileThisMinuteHasRequests() {
        assertThat(SlidingWindow.status(5, 1, 0, 15.5).resetSeconds()).isEqualTo(105);
    }

    @Test
    @DisplayName("Reset is the end of this minute when only the previous minute has requests")
    void resetWhenOnlyThePreviousMinuteHasRequests() {
        assertThat(SlidingWindow.status(5, 0, 5, 15.5).resetSeconds()).isEqualTo(45);
    }

    @Test
    @DisplayName("No wait while requests remain")
    void noRetryAfterWhileRequestsRemain() {
        assertThat(SlidingWindow.status(5, 3, 0, 15.5).retryAfterSeconds()).isZero();
    }

    @Test
    @DisplayName("Retry-After within this minute: when enough of the previous minute has slid out")
    void retryAfterWithinThisMinute() {
        // 5 x (1 - (1.5 + t) / 60) + 0 + 1 <= 5  ->  t >= 10.5
        assertThat(SlidingWindow.status(5, 0, 5, 1.5).retryAfterSeconds()).isEqualTo(11);
    }

    @Test
    @DisplayName("Retry-After past this minute: this minute alone is full, so wait for it to start sliding out")
    void retryAfterInTheNextMinute() {
        // 9.5 s to the end of this minute, then 5 x (1 - t / 60) + 1 <= 5  ->  t >= 12; 21.5 in all.
        assertThat(SlidingWindow.status(5, 5, 0, 50.5).retryAfterSeconds()).isEqualTo(22);
    }

    @Test
    @DisplayName("Retry-After past this minute ignores the previous minute: by then it no longer counts")
    void retryAfterInTheNextMinuteIgnoresThePreviousOne() {
        // 29.5 s to the end of this minute, then 12 s; the previous minute's 3 play no part.
        // (With previous = current = limit, the two formulas happen to give the same answer.)
        assertThat(SlidingWindow.status(5, 5, 3, 30.5).retryAfterSeconds()).isEqualTo(42);
    }
}
