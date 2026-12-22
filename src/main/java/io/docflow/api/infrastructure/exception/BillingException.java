package io.docflow.api.infrastructure.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * A billing request that cannot be done. Each case carries the status that says whose problem
 * it is: 4xx when the client can fix the request, 503 when the server has no Stripe setup.
 * Failures inside Stripe itself arrive as StripeException and answer 502.
 */
@Getter
public class BillingException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    private BillingException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static BillingException notConfigured() {
        return new BillingException(HttpStatus.SERVICE_UNAVAILABLE, "BILLING_NOT_CONFIGURED",
                "Stripe billing is not configured. Please contact the administrator.");
    }

    public static BillingException subscriptionExists() {
        return new BillingException(HttpStatus.CONFLICT, "SUBSCRIPTION_EXISTS",
                "You already have an active subscription. Use the billing portal to change your plan.");
    }

    public static BillingException invalidPlan(String message) {
        return new BillingException(HttpStatus.BAD_REQUEST, "INVALID_PLAN", message);
    }

    public static BillingException noBillingAccount() {
        return new BillingException(HttpStatus.CONFLICT, "NO_BILLING_ACCOUNT",
                "No billing account found. Subscribe to a paid plan first.");
    }
}
