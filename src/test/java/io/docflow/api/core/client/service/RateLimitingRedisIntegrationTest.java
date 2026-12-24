package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// RateLimitingServiceTest mocks Redis. This test runs against a REAL Redis,
// because only real Redis can tell whether a key has an expiry (TTL).
// Spring is not started: just Redis + RateLimitingService, so it runs fast.
@Testcontainers
class RateLimitingRedisIntegrationTest {

    // A real Redis starts in Docker before the tests and stops afterwards.
    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redisTemplate;

    // Spring normally creates this connection; without Spring we build it by hand.
    @BeforeAll
    static void connect() {
        connectionFactory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @Test
    void counterLeftWithoutExpiry_getsExpiryOnNextRequest() {
        ApiClientDto client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Stuck Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .build();
        String key = "ratelimit:" + client.getId();

        // A counter left behind without an expiry (e.g. a crash between INCR and EXPIRE).
        redisTemplate.opsForValue().set(key, "3");

        // The client sends another request.
        RateLimitingService rateLimitingService = new RateLimitingService(redisTemplate);
        rateLimitingService.checkRateLimit(client);

        // getExpire returns -1 when the key has no expiry; it must have one now.
        Long secondsUntilReset = redisTemplate.getExpire(key);
        assertThat(secondsUntilReset).isPositive();
    }

    // The mocked unit test cannot tell whether the Lua script really returns
    // {count, ttl} in a shape Java can read. Only real Redis can.
    @Test
    void firstRequest_reportsOneUsedAndAFullWindow() {
        ApiClientDto client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Fresh Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .build();

        RateLimitStatus status = new RateLimitingService(redisTemplate).checkRateLimit(client);

        assertThat(status.limit()).isEqualTo(5);
        assertThat(status.remaining()).isEqualTo(4);
        assertThat(status.resetSeconds()).isBetween(1L, 60L);
    }

    // Polling for results must not use up the upload limit, and the other way round.
    @Test
    void uploadsAndOtherApiCalls_areCountedSeparately() {
        ApiClientDto client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Polling Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .apiRateLimitPerMin(60)
                .build();
        RateLimitingService service = new RateLimitingService(redisTemplate);

        for (int i = 0; i < 10; i++) {
            service.checkApiRateLimit(client);
        }
        RateLimitStatus upload = service.checkRateLimit(client);
        RateLimitStatus api = service.checkApiRateLimit(client).orElseThrow();

        assertThat(upload.remaining()).isEqualTo(4);
        assertThat(api.remaining()).isEqualTo(49);
    }
}
