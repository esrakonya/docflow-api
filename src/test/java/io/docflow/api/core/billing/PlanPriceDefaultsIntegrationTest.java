package io.docflow.api.core.billing;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.repository.PlanRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

// A fresh install must not ship with the original developer's Stripe price ids.
// Buyers set their own through configuration.
class PlanPriceDefaultsIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private PlanRepository planRepository;

    @Test
    void paidPlans_haveNoPriceIdWhenNoneIsConfigured() {
        Plan proPlan = planRepository.findByName("PRO").orElseThrow();
        assertThat(proPlan.getStripePriceId()).isNull();

        Plan enterprisePlan = planRepository.findByName("ENTERPRISE").orElseThrow();
        assertThat(enterprisePlan.getStripePriceId()).isNull();
    }
}
