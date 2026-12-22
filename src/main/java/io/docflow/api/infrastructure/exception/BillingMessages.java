package io.docflow.api.infrastructure.exception;

/** Messages shown to clients for billing failures, shared by the API and the dashboard. */
public final class BillingMessages {

    public static final String PROVIDER_ERROR = "The payment provider could not complete the request. Try again later.";

    private BillingMessages() { }
}
