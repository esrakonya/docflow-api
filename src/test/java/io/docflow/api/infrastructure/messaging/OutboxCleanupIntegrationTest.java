package io.docflow.api.infrastructure.messaging;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.common.entity.OutboxMessage;
import io.docflow.api.core.common.repository.OutboxRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxCleanupIntegrationTest extends BaseIntegrationTest {

    @Autowired private OutboxRelay outboxRelay;
    @Autowired private OutboxRepository outboxRepository;

    @Test
    @DisplayName("The nightly cleanup compares moments, not clock readings: the zone a message was written in does not matter")
    void cleanupComparesMoments() {
        // 25 hours old, written from a clock 14 hours ahead of UTC: its clock reading looks recent.
        OutboxMessage old = save(OffsetDateTime.now(ZoneOffset.ofHours(14)).minusHours(25));
        // 2 hours old, written from a clock 12 hours behind UTC: its clock reading looks older than a day.
        OutboxMessage recent = save(OffsetDateTime.now(ZoneOffset.ofHours(-12)).minusHours(2));

        outboxRelay.cleanUp();

        assertThat(outboxRepository.findById(old.getId())).isEmpty();
        assertThat(outboxRepository.findById(recent.getId())).isPresent();
    }

    private OutboxMessage save(OffsetDateTime createdAt) {
        return outboxRepository.save(OutboxMessage.builder()
                .topic("cleanup-check")
                .payload("{}")
                .createdAt(createdAt)
                .processed(true)
                .build());
    }
}
