package io.docflow.api.config;

import io.docflow.api.core.billing.service.PlanPriceSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

// Startup adapter only: applies the Stripe price ids from configuration to the plans table.
@Component
@RequiredArgsConstructor
public class StripePriceInitializer implements CommandLineRunner {

    private final PlanPriceSyncService planPriceSyncService;
    private final StripeProperties stripeProperties;

    @Override
    public void run(String... args) {
        planPriceSyncService.applyPriceId("PRO", stripeProperties.getPricePro());
        planPriceSyncService.applyPriceId("ENTERPRISE", stripeProperties.getPriceEnterprise());
    }
}
