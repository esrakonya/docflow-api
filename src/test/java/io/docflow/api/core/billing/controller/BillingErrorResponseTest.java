package io.docflow.api.core.billing.controller;

import com.stripe.exception.ApiConnectionException;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionCreateParams;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.config.StripeProperties;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Each billing failure answers with the status that says whose problem it is: 4xx for a request
 * the client can fix, 5xx for a server or Stripe problem. All of them used to be
 * 402 PAYMENT_PROCESSING_FAILED, logged as ERROR; a Stripe failure was a 500.
 */
@ExtendWith(OutputCaptureExtension.class)
class BillingErrorResponseTest extends BaseIntegrationTest {

    private static final String API_KEY = "billing-errors-key";
    private static final String STRIPE_FAILURE = "Could not connect to Stripe (api.stripe.com)";

    @MockitoBean private StripeProperties stripeProperties;

    private ApiClient client;

    @BeforeEach
    void setUp() {
        when(stripeProperties.isConfigured()).thenReturn(true);
        when(stripeProperties.getSuccessUrl()).thenReturn("https://app.example.com/success");
        when(stripeProperties.getCancelUrl()).thenReturn("https://app.example.com/cancel");
        Plan pro = getTestPlan(PlanTier.PRO);
        pro.setStripePriceId("price_test_pro");
        planRepository.save(pro);

        client = apiClientRepository.save(ApiClient.builder()
                .companyName("Billing Errors Co")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
        when(clientCacheService.getClientByApiKey(API_KEY)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .monthlyQuota(100)
                .rateLimitPerMin(10)
                .build()));
    }

    @AfterEach
    void restorePrice() {
        Plan pro = getTestPlan(PlanTier.PRO);
        pro.setStripePriceId(null);
        planRepository.save(pro);
    }

    @Test
    void stripeNotConfiguredIs503() throws Exception {
        when(stripeProperties.isConfigured()).thenReturn(false);

        upgrade("PRO")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BILLING_NOT_CONFIGURED"));
    }

    @Test
    void secondSubscriptionIs409AndOnlyAWarning(CapturedOutput output) throws Exception {
        client.setStripeSubscriptionId("sub_" + UUID.randomUUID());
        apiClientRepository.save(client);

        upgrade("PRO")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_EXISTS"));

        assertThat(output).containsPattern("WARN.*already have an active subscription");
        assertThat(output).doesNotContainPattern("ERROR.*already have an active subscription");
    }

    @Test
    void unknownPlanIs400() throws Exception {
        upgrade("GOLD")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLAN"));
    }

    @Test
    void planWithoutAPriceIs400() throws Exception {
        upgrade("FREE")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PLAN"));
    }

    @Test
    void portalWithoutABillingAccountIs409() throws Exception {
        mockMvc.perform(post("/api/v1/billing/portal").header("X-API-KEY", API_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_BILLING_ACCOUNT"));
    }

    @Test
    void stripeFailureIs502AndDoesNotLeakStripesMessage(CapturedOutput output) throws Exception {
        try (MockedStatic<Session> sessions = mockStatic(Session.class)) {
            sessions.when(() -> Session.create(any(SessionCreateParams.class)))
                    .thenThrow(new ApiConnectionException(STRIPE_FAILURE));

            upgrade("PRO")
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("PAYMENT_PROVIDER_ERROR"))
                    .andExpect(jsonPath("$.message", not(containsString("api.stripe.com"))));
        }

        assertThat(output).containsPattern("ERROR.*" + STRIPE_FAILURE.replace("(", "\\(").replace(")", "\\)"));
    }

    @Test
    void dashboardShowsAPlainMessageWhenStripeFails() throws Exception {
        try (MockedStatic<Session> sessions = mockStatic(Session.class)) {
            sessions.when(() -> Session.create(any(SessionCreateParams.class)))
                    .thenThrow(new ApiConnectionException(STRIPE_FAILURE));

            mockMvc.perform(post("/dashboard/billing/upgrade").with(csrf())
                            .with(authentication(new UsernamePasswordAuthenticationToken(
                                    ApiClientDto.builder().id(client.getId()).build(), null,
                                    List.of(new SimpleGrantedAuthority("ROLE_CLIENT")))))
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                            .param("targetPlan", "PRO"))
                    .andExpect(redirectedUrl("/dashboard/billing"))
                    .andExpect(flash().attribute("error", not(containsString("api.stripe.com"))))
                    .andExpect(flash().attribute("error", containsString("payment provider")));
        }
    }

    private ResultActions upgrade(String plan) throws Exception {
        return mockMvc.perform(post("/api/v1/billing/upgrade")
                .header("X-API-KEY", API_KEY)
                .param("targetPlan", plan));
    }
}
