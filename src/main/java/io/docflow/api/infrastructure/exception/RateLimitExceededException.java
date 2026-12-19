package io.docflow.api.infrastructure.exception;

import io.docflow.api.core.client.dto.RateLimitStatus;
import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
@Getter
public class RateLimitExceededException extends RuntimeException {

    /** The client's rate limit window, or null when the limit is not per-minute (e.g. admin login lockout). */
    private final RateLimitStatus status;

    public RateLimitExceededException(String message) {
        this(message, null);
    }

    public RateLimitExceededException(String message, RateLimitStatus status) {
        super(message);
        this.status = status;
    }
}
