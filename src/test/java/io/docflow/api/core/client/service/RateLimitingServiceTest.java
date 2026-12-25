package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import io.docflow.api.infrastructure.exception.RateLimitUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
class RateLimitingServiceTest {

    // 15.5 s into a minute; the script reads the previous minute at 44.5 / 60 of its count.
    private static final Instant NOW = Instant.parse("2026-12-25T10:00:15.500Z");
    private static final long MINUTE = NOW.getEpochSecond() / 60;
    private static final String PREVIOUS_WEIGHT = "0.741667";

    @Mock
    private StringRedisTemplate redisTemplate;

    private RateLimitingService service;
    private ApiClientDto client;

    @BeforeEach
    void setUp() {
        service = new RateLimitingService(redisTemplate, Clock.fixed(NOW, ZoneOffset.UTC));

        client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Test Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .apiRateLimitPerMin(60)
                .build();
    }

    // The script answers {allowed (1 or 0), this minute's count, previous minute's count}.
    private void scriptAnswers(long allowed, long current, long previous) {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenReturn(List.of(allowed, current, previous));
    }

    @Test
    void underLimit_returnsLimitRemainingResetAndNoWait() {
        scriptAnswers(1, 3, 0);

        RateLimitStatus status = service.checkRateLimit(client);

        assertThat(status).isEqualTo(new RateLimitStatus(5, 2, 105, 0));
    }

    @Test
    void lastAllowedRequest_hasZeroRemaining() {
        scriptAnswers(1, 5, 0);

        assertThat(service.checkRateLimit(client).remaining()).isZero();
    }

    @Test
    void theScriptGetsThisAndThePreviousMinutesKeys_theLimit_andThePreviousMinutesShare() {
        scriptAnswers(1, 1, 0);

        service.checkRateLimit(client);

        String key = "ratelimit:" + client.getId();
        verify(redisTemplate).execute(any(RedisScript.class),
                eq(List.of(key + ":" + MINUTE, key + ":" + (MINUTE - 1))),
                eq("5"), eq(PREVIOUS_WEIGHT), eq("120"));
    }

    @Test
    void thePreviousMinuteCounts() {
        // 50 x 0.741667 + 3 = 40.08 of 60 used.
        scriptAnswers(1, 3, 50);

        assertThat(service.checkApiRateLimit(client).orElseThrow().remaining()).isEqualTo(19);
    }

    @Test
    void overLimit_throwsRateLimitExceeded_notUnavailable() {
        scriptAnswers(0, 5, 0);

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    void overLimit_exceptionCarriesStatusWithRetryAfter() {
        scriptAnswers(0, 5, 0);

        RateLimitExceededException ex = catchThrowableOfType(RateLimitExceededException.class,
                () -> service.checkRateLimit(client));

        // 44.5 s to the end of this minute, then 12 s for this minute's 5 to slide down to 4.
        assertThat(ex.getStatus()).isEqualTo(new RateLimitStatus(5, 0, 105, 57));
    }

    @Test
    void redisConnectionFailure_throwsRateLimitUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("connection refused"));

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitUnavailableException.class)
                .hasCauseInstanceOf(RedisConnectionFailureException.class);
    }

    @Test
    void redisTimeout_throwsRateLimitUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new QueryTimeoutException("timed out"));

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitUnavailableException.class)
                .hasCauseInstanceOf(QueryTimeoutException.class);
    }

    // --- Every other API call: its own counter and limit, and it fails open ---

    @Test
    void apiCalls_useTheirOwnCounterAndThePlansApiLimit() {
        scriptAnswers(1, 1, 0);

        assertThat(service.checkApiRateLimit(client)).contains(new RateLimitStatus(60, 59, 105, 0));
        String key = "ratelimit:api:" + client.getId();
        verify(redisTemplate).execute(any(RedisScript.class),
                eq(List.of(key + ":" + MINUTE, key + ":" + (MINUTE - 1))),
                eq("60"), eq(PREVIOUS_WEIGHT), eq("120"));
    }

    @Test
    void apiCalls_overTheLimit_throwRateLimitExceededWithTheStatus() {
        scriptAnswers(0, 60, 0);

        RateLimitExceededException ex = catchThrowableOfType(RateLimitExceededException.class,
                () -> service.checkApiRateLimit(client));

        assertThat(ex.getStatus().remaining()).isZero();
        assertThat(ex.getStatus().retryAfterSeconds()).isPositive();
        assertThat(ex.getMessage()).contains("60 API requests per minute");
    }

    // Reading results is cheap; when Redis is down the client keeps reading, without a limit.
    @Test
    void apiCalls_whenRedisIsDown_goThroughWithoutALimit() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any()))
                .thenThrow(new RedisConnectionFailureException("connection refused"));

        assertThat(service.checkApiRateLimit(client)).isEmpty();
    }
}
