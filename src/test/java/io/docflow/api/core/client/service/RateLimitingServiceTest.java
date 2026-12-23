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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
class RateLimitingServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    private RateLimitingService service;
    private ApiClientDto client;

    @BeforeEach
    void setUp() {
        service = new RateLimitingService(redisTemplate);

        client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Test Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .apiRateLimitPerMin(60)
                .build();
    }

    @Test
    void underLimit_returnsLimitRemainingAndReset() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(3L, 42L));

        RateLimitStatus status = service.checkRateLimit(client);

        assertThat(status).isEqualTo(new RateLimitStatus(5, 2, 42));
    }

    @Test
    void lastAllowedRequest_hasZeroRemaining() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(5L, 42L));

        assertThat(service.checkRateLimit(client).remaining()).isZero();
    }

    @Test
    void checkRateLimit_sendsKeyAndTtlToScript() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(1L, 60L));

        service.checkRateLimit(client);

        verify(redisTemplate)
                .execute(any(RedisScript.class), eq(List.of("ratelimit:" + client.getId())), eq("60"));
    }

    @Test
    void overLimit_throwsRateLimitExceeded_notUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(6L, 42L));

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    void overLimit_exceptionCarriesStatusForRetryAfter() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(6L, 42L));

        RateLimitExceededException ex = catchThrowableOfType(RateLimitExceededException.class,
                () -> service.checkRateLimit(client));

        assertThat(ex.getStatus()).isEqualTo(new RateLimitStatus(5, 0, 42));
    }

    @Test
    void redisConnectionFailure_throwsRateLimitUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new RedisConnectionFailureException("connection refused"));

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitUnavailableException.class)
                .hasCauseInstanceOf(RedisConnectionFailureException.class);
    }

    @Test
    void redisTimeout_throwsRateLimitUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new QueryTimeoutException("timed out"));

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitUnavailableException.class)
                .hasCauseInstanceOf(QueryTimeoutException.class);
    }

    // --- Every other API call: its own counter and limit, and it fails open ---

    @Test
    void apiCalls_useTheirOwnCounterAndThePlansApiLimit() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(1L, 60L));

        assertThat(service.checkApiRateLimit(client)).contains(new RateLimitStatus(60, 59, 60));
        verify(redisTemplate)
                .execute(any(RedisScript.class), eq(List.of("ratelimit:api:" + client.getId())), eq("60"));
    }

    @Test
    void apiCalls_overTheLimit_throwRateLimitExceededWithTheStatus() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(List.of(61L, 12L));

        RateLimitExceededException ex = catchThrowableOfType(RateLimitExceededException.class,
                () -> service.checkApiRateLimit(client));

        assertThat(ex.getStatus()).isEqualTo(new RateLimitStatus(60, 0, 12));
        assertThat(ex.getMessage()).contains("60 API requests per minute");
    }

    // Reading results is cheap; when Redis is down the client keeps reading, without a limit.
    @Test
    void apiCalls_whenRedisIsDown_goThroughWithoutALimit() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any()))
                .thenThrow(new RedisConnectionFailureException("connection refused"));

        assertThat(service.checkApiRateLimit(client)).isEmpty();
    }
}
