package io.docflow.api.web.dashboard;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DashboardBillingPageTest extends BaseIntegrationTest {

    @BeforeEach
    void makeEnterprisePurchasable() {
        Plan enterprise = getTestPlan(PlanTier.ENTERPRISE);
        enterprise.setStripePriceId("price_test_enterprise");
        planRepository.save(enterprise);
    }

    @AfterEach
    void restoreEnterprisePrice() {
        Plan enterprise = getTestPlan(PlanTier.ENTERPRISE);
        enterprise.setStripePriceId(null);
        planRepository.save(enterprise);
    }

    @Test
    void subscriberIsNotOfferedUpgradeButtons() throws Exception {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Subscribed Corp")
                .status(ClientStatus.ACTIVE)
                .plan(getTestPlan(PlanTier.PRO))
                .stripeCustomerId("cus_test_" + UUID.randomUUID())
                .stripeSubscriptionId("sub_test_" + UUID.randomUUID())
                .build());

        mockMvc.perform(get("/dashboard/billing").with(authentication(sessionFor(client))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Manage my subscription")))
                .andExpect(content().string(not(containsString("Upgrade to"))));
    }

    @Test
    void freeClientIsOfferedUpgradeButtons() throws Exception {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Free Corp")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());

        mockMvc.perform(get("/dashboard/billing").with(authentication(sessionFor(client))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Upgrade to ENTERPRISE")));
    }

    private UsernamePasswordAuthenticationToken sessionFor(ApiClient client) {
        ApiClientDto principal = ApiClientDto.builder().id(client.getId()).build();
        return new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_CLIENT")));
    }
}
