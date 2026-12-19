package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import io.docflow.api.infrastructure.exception.RateLimitUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class RateLimitingService {

    private final StringRedisTemplate redisTemplate;

    private static final String WINDOW_SECONDS = "60";

    // Returns {count, secondsUntilReset}. Redis runs the script as one step,
    // so no other request can slip in between INCR and EXPIRE.
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> RATE_LIMIT_SCRIPT = RedisScript.of("""
            local count = redis.call('INCR', KEYS[1])
            local ttl = redis.call('TTL', KEYS[1])
            if ttl == -1 then
                redis.call('EXPIRE', KEYS[1], ARGV[1])
                ttl = tonumber(ARGV[1])
            end
            return {count, ttl}
            """, List.class);

    public RateLimitStatus checkRateLimit(ApiClientDto clientDto) {
        String key = "ratelimit:" + clientDto.getId();
        List<?> result;

        try {
            result = redisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key), WINDOW_SECONDS);
        } catch (DataAccessException e) {
            log.error("Redis unavailable while checking rate limit for client: {}", clientDto.getId(), e);
            throw new RateLimitUnavailableException("Rate limiting is temporarily unavailable. Please retry shortly.", e);
        }

        long count = ((Number) result.get(0)).longValue();
        // TTL is in whole seconds, so in the last half second it reads 0; never tell a client to retry in 0 seconds.
        long resetSeconds = Math.max(1, ((Number) result.get(1)).longValue());
        int limit = clientDto.getRateLimitPerMin();
        int remaining = (int) Math.max(0, limit - count);
        RateLimitStatus status = new RateLimitStatus(limit, remaining, resetSeconds);

        if (count > limit) {
            log.warn("Rate limit exceeded for client: {} (Plan: {}, Limit: {})", clientDto.getId(), clientDto.getPlanName(), limit);
            throw new RateLimitExceededException(
                    String.format("Rate limit exceeded for %s tier (%d requests per minute)", clientDto.getPlanName(), limit),
                    status
            );
        }

        return status;
    }
}
