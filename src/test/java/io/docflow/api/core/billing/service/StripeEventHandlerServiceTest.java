package io.docflow.api.core.billing.service;

import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.net.ApiResource;
import com.stripe.param.checkout.SessionRetrieveParams;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.billing.entity.ProcessedStripeEvent;
import io.docflow.api.core.billing.repository.PlanRepository;
import io.docflow.api.core.billing.repository.ProcessedStripeEventRepository;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.repository.ApiClientRepository;
import io.docflow.api.core.client.service.ClientCacheService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Stripe does not deliver events in order, and an event's payload is a snapshot from when it
 * was sent. The handler therefore treats every event as "something changed", reads the
 * subscription's current state from Stripe, and applies that. These tests build real Stripe
 * objects from JSON, the way the SDK does, instead of mocking every getter.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StripeEventHandlerServiceTest {

    private static final String PRO_PRICE = "price_pro";
    private static final String ENTERPRISE_PRICE = "price_enterprise";

    @Mock private ApiClientRepository apiClientRepository;
    @Mock private PlanRepository planRepository;
    @Mock private ProcessedStripeEventRepository eventRepository;
    @Mock private ClientCacheService clientCacheService;
    @Mock private TransactionTemplate transactionTemplate;

    @InjectMocks private StripeEventHandlerService service;

    private final Plan free = Plan.builder().id(UUID.randomUUID()).name(PlanTier.FREE).build();
    private final Plan pro = Plan.builder().id(UUID.randomUUID()).name(PlanTier.PRO).stripePriceId(PRO_PRICE).build();
    private final Plan enterprise = Plan.builder().id(UUID.randomUUID()).name(PlanTier.ENTERPRISE).stripePriceId(ENTERPRISE_PRICE).build();
    private ApiClient client;

    @BeforeEach
    void setUp() {
        client = ApiClient.builder().id(UUID.randomUUID()).companyName("Acme").plan(free).build();
        when(apiClientRepository.findById(client.getId())).thenReturn(Optional.of(client));
        when(planRepository.findByStripePriceId(PRO_PRICE)).thenReturn(Optional.of(pro));
        when(planRepository.findByStripePriceId(ENTERPRISE_PRICE)).thenReturn(Optional.of(enterprise));
        when(planRepository.findByName(PlanTier.FREE)).thenReturn(Optional.of(free));
        doAnswer(invocation -> {
            Consumer<TransactionStatus> work = invocation.getArgument(0);
            work.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    @Test
    @DisplayName("subscription.updated arriving before checkout.session.completed finds the client by metadata")
    void subscriptionEventBeforeCheckoutFindsTheClient() throws Exception {
        Subscription current = subscription("sub_1", "active", PRO_PRICE, client.getId());

        handleUpdated("evt_1", current, current);

        assertThat(client.getPlan()).isEqualTo(pro);
        assertThat(client.getStripeSubscriptionId()).isEqualTo("sub_1");
        assertThat(client.getStripeCustomerId()).isEqualTo("cus_1");
        verify(clientCacheService).evictAllCacheForClient(client.getId());
        verify(eventRepository).save(any(ProcessedStripeEvent.class));
    }

    @Test
    @DisplayName("A late event with an old snapshot does not undo a newer plan")
    void staleEventPayloadIsIgnoredInFavourOfCurrentState() throws Exception {
        client.setStripeSubscriptionId("sub_1");
        Subscription staleSnapshot = subscription("sub_1", "active", PRO_PRICE, client.getId());
        Subscription current = subscription("sub_1", "active", ENTERPRISE_PRICE, client.getId());

        handleUpdated("evt_2", staleSnapshot, current);

        assertThat(client.getPlan()).isEqualTo(enterprise);
    }

    @Test
    @DisplayName("A cancelled subscription moves the client to FREE")
    void cancelledSubscriptionDowngradesToFree() throws Exception {
        client.setPlan(pro);
        client.setStripeSubscriptionId("sub_1");
        Subscription current = subscription("sub_1", "canceled", PRO_PRICE, client.getId());

        handleDeleted("evt_3", current, current);

        assertThat(client.getPlan()).isEqualTo(free);
        assertThat(client.getStripeSubscriptionId()).isNull();
    }

    @Test
    @DisplayName("An older subscription ending does not downgrade a client who has a newer one")
    void endOfAnOldSubscriptionLeavesTheCurrentOneAlone() throws Exception {
        client.setPlan(enterprise);
        client.setStripeSubscriptionId("sub_new");
        Subscription old = subscription("sub_old", "canceled", PRO_PRICE, client.getId());

        handleDeleted("evt_4", old, old);

        assertThat(client.getPlan()).isEqualTo(enterprise);
        assertThat(client.getStripeSubscriptionId()).isEqualTo("sub_new");
    }

    @Test
    @DisplayName("Subscriptions created before metadata existed are still found by their id")
    void subscriptionWithoutMetadataFallsBackToTheStoredId() throws Exception {
        client.setPlan(pro);
        client.setStripeSubscriptionId("sub_legacy");
        when(apiClientRepository.findByStripeSubscriptionId("sub_legacy")).thenReturn(Optional.of(client));
        Subscription current = subscription("sub_legacy", "active", ENTERPRISE_PRICE, null);

        handleUpdated("evt_5", current, current);

        assertThat(client.getPlan()).isEqualTo(enterprise);
    }

    @Test
    @DisplayName("checkout.session.completed arriving after a cancellation does not upgrade")
    void checkoutCompletedForAnAlreadyCancelledSubscriptionKeepsFree() throws Exception {
        Session session = checkoutSession("cs_1", client.getId(), "sub_1");
        Subscription current = subscription("sub_1", "canceled", PRO_PRICE, client.getId());

        try (MockedStatic<Session> sessions = mockStatic(Session.class);
             MockedStatic<Subscription> subscriptions = mockStatic(Subscription.class)) {
            sessions.when(() -> Session.retrieve(eq("cs_1"), any(SessionRetrieveParams.class), any())).thenReturn(session);
            subscriptions.when(() -> Subscription.retrieve("sub_1")).thenReturn(current);

            service.fulfillCheckout("evt_6", session);
        }

        assertThat(client.getPlan()).isEqualTo(free);
        assertThat(client.getStripeSubscriptionId()).isNull();
    }

    @Test
    @DisplayName("checkout.session.completed applies the plan of the current subscription")
    void checkoutCompletedUpgrades() throws Exception {
        Session session = checkoutSession("cs_2", client.getId(), "sub_2");
        Subscription current = subscription("sub_2", "active", PRO_PRICE, client.getId());

        try (MockedStatic<Session> sessions = mockStatic(Session.class);
             MockedStatic<Subscription> subscriptions = mockStatic(Subscription.class)) {
            sessions.when(() -> Session.retrieve(eq("cs_2"), any(SessionRetrieveParams.class), any())).thenReturn(session);
            subscriptions.when(() -> Subscription.retrieve("sub_2")).thenReturn(current);

            service.fulfillCheckout("evt_7", session);
        }

        assertThat(client.getPlan()).isEqualTo(pro);
        assertThat(client.getStripeSubscriptionId()).isEqualTo("sub_2");
        assertThat(client.getStripeCustomerId()).isEqualTo("cus_1");
    }

    @Test
    @DisplayName("An event that was already processed does not call Stripe again")
    void duplicateEventIsSkipped() throws Exception {
        when(eventRepository.existsByEventId("evt_dup")).thenReturn(true);

        try (MockedStatic<Subscription> subscriptions = mockStatic(Subscription.class)) {
            service.handleSubscriptionChanged("evt_dup", "customer.subscription.updated",
                    subscription("sub_1", "active", PRO_PRICE, client.getId()));
            subscriptions.verifyNoInteractions();
        }

        verify(apiClientRepository, never()).save(any());
    }

    @Test
    @DisplayName("A subscription that belongs to no client changes nothing")
    void unknownSubscriptionChangesNothing() throws Exception {
        when(apiClientRepository.findByStripeSubscriptionId("sub_stranger")).thenReturn(Optional.empty());
        Subscription current = subscription("sub_stranger", "active", PRO_PRICE, null);

        handleUpdated("evt_8", current, current);

        verify(apiClientRepository, never()).save(any());
    }

    private void handleUpdated(String eventId, Subscription inEvent, Subscription current) throws Exception {
        handle(eventId, "customer.subscription.updated", inEvent, current);
    }

    private void handleDeleted(String eventId, Subscription inEvent, Subscription current) throws Exception {
        handle(eventId, "customer.subscription.deleted", inEvent, current);
    }

    private void handle(String eventId, String type, Subscription inEvent, Subscription current) throws Exception {
        try (MockedStatic<Subscription> subscriptions = mockStatic(Subscription.class)) {
            subscriptions.when(() -> Subscription.retrieve(inEvent.getId())).thenReturn(current);
            service.handleSubscriptionChanged(eventId, type, inEvent);
        }
    }

    static Subscription subscription(String id, String status, String priceId, UUID clientId) {
        String metadata = clientId == null ? "{}" : "{\"clientId\":\"" + clientId + "\"}";
        return ApiResource.GSON.fromJson("""
                {"id":"%s","object":"subscription","status":"%s","customer":"cus_1","metadata":%s,
                 "items":{"object":"list","data":[{"id":"si_1","object":"subscription_item",
                   "price":{"id":"%s","object":"price"}}]}}
                """.formatted(id, status, metadata, priceId), Subscription.class);
    }

    static Session checkoutSession(String id, UUID clientId, String subscriptionId) {
        return ApiResource.GSON.fromJson("""
                {"id":"%s","object":"checkout.session","client_reference_id":"%s","customer":"cus_1","subscription":"%s"}
                """.formatted(id, clientId, subscriptionId), Session.class);
    }
}
