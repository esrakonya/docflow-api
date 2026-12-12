package io.docflow.api.web.dashboard;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;


class DashboardSessionRefreshTest extends BaseIntegrationTest {

    @Test
    void suspendedClientIsLoggedOutOfDashboard() throws Exception {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Suspended Corp")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
        ApiClientDto snapshot = snapshotOf(client);

        client.setStatus(ClientStatus.SUSPENDED);
        apiClientRepository.save(client);

        mockMvc.perform(get("/dashboard").with(authentication(sessionFor(snapshot))))
                .andExpect(redirectedUrl("/dashboard/login?inactive"));
    }

    @Test
    void planChangeIsVisibleWithoutLoggingInAgain() throws Exception {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Upgrading Corp")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
        ApiClientDto snapshot = snapshotOf(client);

        client.setPlan(getTestPlan(PlanTier.PRO));
        apiClientRepository.save(client);

        mockMvc.perform(get("/dashboard/billing").with(authentication(sessionFor(snapshot))))
                .andExpect(status().isOk())
                .andExpect(model().attribute("currentPlan", PlanTier.PRO));
    }

    @Test
    void loginPageExplainsInactiveAccount() throws Exception {
        mockMvc.perform(get("/dashboard/login").param("inactive", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("no longer active")));
    }

    private ApiClientDto snapshotOf(ApiClient client) {
        return ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(client.getStatus())
                .monthlyQuota(client.getPlan().getMonthlyQuota())
                .rateLimitPerMin(client.getPlan().getRateLimitPerMin())
                .planName(client.getPlan().getName())
                .build();
    }

    private UsernamePasswordAuthenticationToken sessionFor(ApiClientDto snapshot) {
        return new UsernamePasswordAuthenticationToken(
                snapshot, null, List.of(new SimpleGrantedAuthority("ROLE_CLIENT"))
        );
    }
}
