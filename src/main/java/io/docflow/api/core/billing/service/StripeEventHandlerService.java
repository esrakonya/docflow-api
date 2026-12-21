package io.docflow.api.core.billing.service;

import com.stripe.exception.StripeException;
import com.stripe.model.Invoice;
import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionRetrieveParams;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.billing.entity.ProcessedStripeEvent;
import io.docflow.api.core.billing.repository.PlanRepository;
import io.docflow.api.core.billing.repository.ProcessedStripeEventRepository;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.repository.ApiClientRepository;
import io.docflow.api.core.client.service.ClientCacheService;
import io.docflow.api.infrastructure.exception.PaymentProcessingException;
import io.docflow.api.infrastructure.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.UUID;

/**
 * Reconciles what Stripe reports back to us via webhook events: completed
 * checkouts, cancelled/updated subscriptions, and failed payments. Starting
 * a checkout or portal session (the outbound direction) lives in
 * {@link BillingService} instead.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class StripeEventHandlerService {

    private final ApiClientRepository apiClientRepository;
    private final PlanRepository planRepository;
    private final ProcessedStripeEventRepository eventRepository;
    private final ClientCacheService clientCacheService;
    private final TransactionTemplate transactionTemplate;

    // Stripe sends events in no particular order, and each payload is a snapshot from when it was
    // sent. So an event only tells us "this subscription changed": we read its current state from
    // Stripe and apply that. Any order of delivery then ends in the same, current state.

    /** Subscription statuses that keep the paid plan. past_due: Stripe is still retrying the payment. */
    private static final Set<String> PAID_STATUSES = Set.of("active", "trialing", "past_due");
    /** Subscription statuses after which the client is back on FREE. */
    private static final Set<String> ENDED_STATUSES = Set.of("canceled", "unpaid", "incomplete_expired");
    static final String CLIENT_ID_METADATA = "clientId";

    public void fulfillCheckout(String eventId, Session session) throws StripeException {
        if (eventRepository.existsByEventId(eventId)) {
            log.info("Stripe event {} already processed. Skipping.", eventId);
            return;
        }

        // Stripe is called outside the transaction, so a slow response does not hold a DB connection.
        Session retrievedSession = Session.retrieve(session.getId(), SessionRetrieveParams.builder().build(), null);
        Subscription current = Subscription.retrieve(retrievedSession.getSubscription());

        apply(eventId, "checkout.session.completed",
                UUID.fromString(retrievedSession.getClientReferenceId()), current);
    }

    /** customer.subscription.updated and customer.subscription.deleted. */
    public void handleSubscriptionChanged(String eventId, String eventType, Subscription fromEvent) throws StripeException {
        if (eventRepository.existsByEventId(eventId)) {
            log.info("Stripe event {} already processed. Skipping.", eventId);
            return;
        }

        Subscription current = Subscription.retrieve(fromEvent.getId());
        String clientId = current.getMetadata() == null ? null : current.getMetadata().get(CLIENT_ID_METADATA);

        apply(eventId, eventType, clientId == null ? null : UUID.fromString(clientId), current);
    }

    private void apply(String eventId, String eventType, UUID clientId, Subscription subscription) {
        // TransactionTemplate instead of a second @Transactional method: a call through `this` skips Spring's proxy.
        transactionTemplate.executeWithoutResult(status -> {
            // Subscriptions from before the clientId metadata are found by the id stored at checkout.
            ApiClient client = (clientId != null
                    ? apiClientRepository.findById(clientId)
                    : apiClientRepository.findByStripeSubscriptionId(subscription.getId()))
                    .orElse(null);
            if (client == null) {
                log.warn("Received {} for unknown subscription: {}", eventType, subscription.getId());
                return;
            }

            String subscriptionStatus = subscription.getStatus();
            if (PAID_STATUSES.contains(subscriptionStatus)) {
                String priceId = subscription.getItems().getData().get(0).getPrice().getId();
                Plan plan = planRepository.findByStripePriceId(priceId)
                        .orElseThrow(() -> new PaymentProcessingException("Plan not found for price: " + priceId));
                client.setPlan(plan);
                client.setStripeCustomerId(subscription.getCustomer());
                client.setStripeSubscriptionId(subscription.getId());
                log.info("Client {} is on plan {} (subscription {} is {}, via {})",
                        client.getId(), plan.getName(), subscription.getId(), subscriptionStatus, eventType);
            } else if (ENDED_STATUSES.contains(subscriptionStatus)) {
                // Only the subscription the client is on can end it: an older one finishing must not
                // downgrade a client who has subscribed again since.
                boolean currentOrUnlinked = client.getStripeSubscriptionId() == null
                        || client.getStripeSubscriptionId().equals(subscription.getId());
                if (!currentOrUnlinked) {
                    log.info("Ignoring end of subscription {}: client {} is on {}",
                            subscription.getId(), client.getId(), client.getStripeSubscriptionId());
                } else {
                    client.setPlan(planRepository.findByName(PlanTier.FREE)
                            .orElseThrow(() -> new PaymentProcessingException("System configuration error: Default subscription tier missing.")));
                    client.setStripeSubscriptionId(null);
                    log.info("Client {} moved to FREE (subscription {} is {}, via {})",
                            client.getId(), subscription.getId(), subscriptionStatus, eventType);
                }
            } else {
                // incomplete (first payment pending), paused: nothing to change yet.
                log.info("Subscription {} is {}; plan unchanged", subscription.getId(), subscriptionStatus);
            }

            apiClientRepository.save(client);
            clientCacheService.evictAllCacheForClient(client.getId());
            eventRepository.save(ProcessedStripeEvent.builder().eventId(eventId).eventType(eventType).build());
        });
    }

    public void handlePaymentFailed(Invoice invoice) {
        log.warn("Payment failed for Stripe customer {} (subscription {}). Access not revoked yet; " +
                "waiting for Stripe's dunning process to resolve or cancel the subscription.",
                invoice.getCustomer(), invoice.getSubscription());
    }
}
