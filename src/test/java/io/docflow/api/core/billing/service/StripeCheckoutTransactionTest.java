package io.docflow.api.core.billing.service;

import com.stripe.model.LineItem;
import com.stripe.model.LineItemCollection;
import com.stripe.model.Price;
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

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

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

        Session retrieved = checkoutSessionFor(client.getId());
        AtomicBoolean transactionOpenDuringStripeCall = new AtomicBoolean();

        try (MockedStatic<Session> stripe = mockStatic(Session.class)) {
            stripe.when(() -> Session.retrieve(eq("cs_test_tx"), any(SessionRetrieveParams.class), any()))
                    .thenAnswer(invocation -> {
                        transactionOpenDuringStripeCall.set(
                                TransactionSynchronizationManager.isActualTransactionActive());
                        return retrieved;
                    });

            stripeEventHandlerService.fulfillCheckout("evt_tx_" + UUID.randomUUID(), retrieved);
        }

        assertThat(transactionOpenDuringStripeCall.get()).isFalse();
        assertThat(clientService.findCurrentClient(client.getId()).orElseThrow().getPlanName())
                .isEqualTo(PlanTier.PRO);
    }

    private Session checkoutSessionFor(UUID clientId) {
        Session session = mock(Session.class);
        LineItemCollection lineItems = mock(LineItemCollection.class);
        LineItem lineItem = mock(LineItem.class);
        Price price = mock(Price.class);

        when(session.getId()).thenReturn("cs_test_tx");
        when(session.getClientReferenceId()).thenReturn(clientId.toString());
        when(session.getCustomer()).thenReturn("cus_tx_" + UUID.randomUUID());
        when(session.getSubscription()).thenReturn("sub_tx_" + UUID.randomUUID());
        when(session.getLineItems()).thenReturn(lineItems);
        when(lineItems.getData()).thenReturn(List.of(lineItem));
        when(lineItem.getPrice()).thenReturn(price);
        when(price.getId()).thenReturn(PRO_PRICE);
        return session;
    }
}
