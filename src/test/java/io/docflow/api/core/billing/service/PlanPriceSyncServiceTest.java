package io.docflow.api.core.billing.service;

import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.repository.PlanRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

// Plain Mockito unit test: no Spring context, no DB.
@ExtendWith(MockitoExtension.class)
public class PlanPriceSyncServiceTest {

    @Mock
    private PlanRepository planRepository;

    @InjectMocks
    private PlanPriceSyncService service;

    @Test
    void configuredPriceId_isWrittenToPlan() {
        Plan pro = Plan.builder().name("PRO").stripePriceId(null).build();
        when(planRepository.findByName("PRO")).thenReturn(Optional.of(pro));

        service.applyPriceId("PRO", "price_buyer_pro");

        ArgumentCaptor<Plan> saved = ArgumentCaptor.forClass(Plan.class);
        verify(planRepository).save(saved.capture());
        assertThat(saved.getValue().getStripePriceId()).isEqualTo("price_buyer_pro");
    }

    @Test
    void blankPriceId_leavesPlansUntouched() {
        service.applyPriceId("PRO", null);
        service.applyPriceId("PRO", " ");
        verifyNoInteractions(planRepository);
    }
}
