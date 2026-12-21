package io.docflow.api.core.billing.service;

import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionRetrieveParams;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.client.service.ClientService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

class StripeCheckoutTransactionTest extends BaseIntegrationTest {

    private static final String PRO_PRICE = "price_test_pro_tx";

    @Autowired private StripeEventHandlerService stripeEventHandlerService;

    @Autowired private ClientService clientService;

    @BeforeEach
    void makeProPurchasable() {
        Plan pro = getTestPlan(PlanTier.PRO);
        pro.setStripePriceId(PRO_PRICE);
        planRepository.save(pro);
    }

    @AfterEach
    void restoreProPrice() {
        Plan pro = getTestPlan(PlanTier.PRO);
        pro.setStripePriceId(null);
        planRepository.save(pro);
    }

    @Test
    void stripeIsCalledOutsideDatabaseTransaction() throws Exception {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Checkout Tx Co")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());

        String subscriptionId = "sub_tx_" + UUID.randomUUID();
        Session retrieved = StripeEventHandlerServiceTest.checkoutSession("cs_test_tx", client.getId(), subscriptionId);
        Subscription current = StripeEventHandlerServiceTest.subscription(subscriptionId, "active", PRO_PRICE, client.getId());
        AtomicBoolean transactionOpenDuringStripeCall = new AtomicBoolean();

        try (MockedStatic<Session> sessions = mockStatic(Session.class);
             MockedStatic<Subscription> subscriptions = mockStatic(Subscription.class)) {
            sessions.when(() -> Session.retrieve(eq("cs_test_tx"), any(SessionRetrieveParams.class), any()))
                    .thenAnswer(invocation -> {
                        transactionOpenDuringStripeCall.compareAndSet(false,
                                TransactionSynchronizationManager.isActualTransactionActive());
                        return retrieved;
                    });
            subscriptions.when(() -> Subscription.retrieve(subscriptionId))
                    .thenAnswer(invocation -> {
                        transactionOpenDuringStripeCall.compareAndSet(false,
                                TransactionSynchronizationManager.isActualTransactionActive());
                        return current;
                    });

            stripeEventHandlerService.fulfillCheckout("evt_tx_" + UUID.randomUUID(), retrieved);
        }

        assertThat(transactionOpenDuringStripeCall.get()).isFalse();
        assertThat(clientService.findCurrentClient(client.getId()).orElseThrow().getPlanName())
                .isEqualTo(PlanTier.PRO);
    }
}
