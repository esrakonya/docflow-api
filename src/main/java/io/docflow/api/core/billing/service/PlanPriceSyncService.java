package io.docflow.api.core.billing.service;

import io.docflow.api.core.billing.repository.PlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlanPriceSyncService {

    private final PlanRepository planRepository;

    public void applyPriceId(String planName, String priceId) {
        if (priceId == null || priceId.isBlank()) {
            return;
        }

        planRepository.findByName(planName).ifPresentOrElse(
                plan -> {
                    plan.setStripePriceId(priceId);
                    planRepository.save(plan);
                },
                () -> log.warn("Plan {} not found; Stripe price id not applied.", planName)
        );
    }
}
