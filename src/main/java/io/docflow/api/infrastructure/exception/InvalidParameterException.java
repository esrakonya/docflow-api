package io.docflow.api.infrastructure.exception;

/** A query parameter with a value the endpoint does not accept. Answered as 400 INVALID_PARAMETER. */
public class InvalidParameterException extends RuntimeException {
    public InvalidParameterException(String message) {
        super(message);
    }
}
