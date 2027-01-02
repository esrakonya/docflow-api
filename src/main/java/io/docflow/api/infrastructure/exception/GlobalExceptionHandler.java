package io.docflow.api.infrastructure.exception;

import com.stripe.exception.StripeException;

import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.infrastructure.util.RateLimitHeaders;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidRequestException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRequest(InvalidRequestException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", ex.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationExceptions(MethodArgumentNotValidException ex) {
        List<String> details = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();

        return buildResponse(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "Validation error on submitted data.", details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleMalformedRequest(HttpMessageNotReadableException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
                "Request body is missing or is not valid JSON.", List.of());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        return buildResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                "Content type '" + ex.getContentType() + "' is not supported.", List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        ResponseEntity<ErrorResponse> response = buildResponse(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "Method '" + ex.getMethod() + "' is not supported for this endpoint.", List.of());

        // HTTP requires a 405 to say which methods the endpoint does accept.
        HttpHeaders headers = new HttpHeaders();
        if (ex.getSupportedHttpMethods() != null) {
            headers.setAllow(ex.getSupportedHttpMethods());
        }
        return ResponseEntity.status(response.getStatusCode()).headers(headers).body(response.getBody());
    }

    @ExceptionHandler(InvalidParameterException.class)
    public ResponseEntity<ErrorResponse> handleInvalidParameter(InvalidParameterException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", ex.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleArgumentTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
                "Invalid value for parameter '" + ex.getName() + "'.", List.of());
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ErrorResponse> handleMissingPart(MissingServletRequestPartException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER",
                "Required part '" + ex.getRequestPartName() + "' is missing.", List.of());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "MISSING_PARAMETER",
                "Required parameter '" + ex.getParameterName() + "' is missing.", List.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxSizeException(MaxUploadSizeExceededException ex) {
        return buildResponse(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                "The file size exceeds the allowed limit (max 10MB per file).", List.of());
    }

    @ExceptionHandler(QuotaExceededException.class)
    public ResponseEntity<ErrorResponse> handleQuotaExceeded(QuotaExceededException ex) {
        return buildResponse(HttpStatus.TOO_MANY_REQUESTS, "QUOTA_EXCEEDED",
                ex.getMessage(), List.of("Please upgrade your plan for higher limits."));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleRateLimit(RateLimitExceededException ex) {
        ResponseEntity<ErrorResponse> response = buildResponse(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED",
                ex.getMessage(), List.of("Too many requests in a short period."));

        RateLimitStatus status = ex.getStatus();
        if (status == null) {
            return response;
        }

        HttpHeaders headers = RateLimitHeaders.of(status);
        // When the next request is allowed; X-RateLimit-Reset is when the full limit is back.
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(status.retryAfterSeconds()));
        return ResponseEntity.status(response.getStatusCode()).headers(headers).body(response.getBody());
    }

    @ExceptionHandler(RateLimitUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleRateLimitUnavailable(RateLimitUnavailableException ex) {
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMIT_UNAVAILABLE",
                ex.getMessage(), List.of());
    }

    @ExceptionHandler({RuntimeException.class, Exception.class})
    public ResponseEntity<ErrorResponse> handleAllUncaughtErrors(Exception ex) {
        log.error("UNEXPECTED SYSTEM ERROR: ", ex);

        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR",
                "An unexpected error occurred.", List.of());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleResourceNotFound(ResourceNotFoundException ex) {
        return buildResponse(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", ex.getMessage(), List.of());
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ErrorResponse> handleStorageException(StorageException ex) {
        log.error("Storage Error: ", ex);
        // The exception message names the storage system; it stays in the log above.
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_ERROR",
                "A problem occurred with file storage system.", List.of());
    }

    @ExceptionHandler(SecurityProcessingException.class)
    public ResponseEntity<ErrorResponse> handleSecurityException(SecurityProcessingException ex) {
        log.error("Security/Hash Error: ",ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, "SECURITY_ERROR",
                "Cryptographic operation failed.", List.of());
    }

    @ExceptionHandler(WebhookDeliveryException.class)
    public ResponseEntity<ErrorResponse> handleWebhookException(WebhookDeliveryException ex) {
        log.warn("Webhook Delivery Failed: {}", ex.getMessage());
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, "WEBHOOK_DELIVERY_FAILED",
                ex.getMessage(), List.of());
    }

    @ExceptionHandler(BillingException.class)
    public ResponseEntity<ErrorResponse> handleBillingException(BillingException ex) {
        // Every case is a setting or a request to fix, not a failure: Stripe's own failures arrive
        // as StripeException below.
        log.warn("Billing request rejected ({}): {}", ex.getCode(), ex.getMessage());
        return buildResponse(ex.getStatus(), ex.getCode(), ex.getMessage(), List.of());
    }

    /** Stripe's own message can name hosts or settings; it goes to the log, not to the client. */
    @ExceptionHandler(StripeException.class)
    public ResponseEntity<ErrorResponse> handleStripeException(StripeException ex) {
        log.error("Stripe request failed: {}", ex.getMessage());
        return buildResponse(HttpStatus.BAD_GATEWAY, "PAYMENT_PROVIDER_ERROR",
                BillingMessages.PROVIDER_ERROR, List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(Exception ex) {
        return buildResponse(HttpStatus.NOT_FOUND, "ROUTE_NOT_FOUND", "The requested endpoint does not exist.", List.of());
    }

    @ExceptionHandler(LastActiveApiKeyException.class)
    public ResponseEntity<ErrorResponse> handleLastActiveApiKey(LastActiveApiKeyException ex) {
        return buildResponse(HttpStatus.CONFLICT, "LAST_ACTIVE_KEY", ex.getMessage(), List.of());
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(BadCredentialsException ex) {
        return buildResponse(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", ex.getMessage(), List.of());
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String code, String message, List<String> details) {
        ErrorResponse error = new ErrorResponse(
                code,
                message,
                OffsetDateTime.now(ZoneOffset.UTC),
                details
        );
        return ResponseEntity.status(status).body(error);
    }

}
