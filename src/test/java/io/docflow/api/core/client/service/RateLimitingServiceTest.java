package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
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

import static org.assertj.core.api.Assertions.assertThatCode;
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
                .build();
    }

    @Test
    void underLimit_doesNotThrow() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(3L);

        assertThatCode(() -> service.checkRateLimit(client))
                .doesNotThrowAnyException();

    }

    @Test
    void checkRateLimit_sendsKeyAndTtlToScript() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(1L);

        service.checkRateLimit(client);

        verify(redisTemplate)
                .execute(any(RedisScript.class), eq(List.of("ratelimit:" + client.getId())), eq("60"));
    }

    @Test
    void overLimit_throwsRateLimitExceeded_notUnavailable() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any())).thenReturn(6L);

        assertThatThrownBy(() -> service.checkRateLimit(client))
                .isInstanceOf(RateLimitExceededException.class);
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
}
