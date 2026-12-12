package io.docflow.api.web.admin;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class AdminDashboardStatusFilterTest extends BaseIntegrationTest {

    @Value("${app.admin.username}") private String adminUsername;

    @Test
    void statusFilterShowsOnlyMatchingDocuments() throws Exception {
        String reviewFile = "review-" + UUID.randomUUID() + ".png";
        String processedFile = "processed-" + UUID.randomUUID() + ".png";
        saveDocument(reviewFile, DocumentStatus.NEEDS_REVIEW);
        saveDocument(processedFile, DocumentStatus.PROCESSED);

        mockMvc.perform(get("/admin/dashboard").param("status", "NEEDS_REVIEW")
                .with(user(adminUsername).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(reviewFile)))
                .andExpect(content().string(not(containsString(processedFile))));
    }

    @Test
    void withoutFilterAllDocumentsAreListed() throws Exception {
        String reviewFile = "review-" + UUID.randomUUID() + ".png";
        String processedFile = "processed-" + UUID.randomUUID() + ".png";
        saveDocument(reviewFile, DocumentStatus.NEEDS_REVIEW);
        saveDocument(processedFile, DocumentStatus.PROCESSED);

        mockMvc.perform(get("/admin/dashboard")
                        .with(user(adminUsername).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(reviewFile)))
                .andExpect(content().string(containsString(processedFile)));
    }

    @Test
    void paginationKeepsStatusFilter() throws Exception {
        saveDocument("review-" + UUID.randomUUID() + ".png", DocumentStatus.NEEDS_REVIEW);
        mockMvc.perform(get("/admin/dashboard").param("status", "NEEDS_REVIEW")
                .with(user(adminUsername).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("page=1&amp;status=NEEDS_REVIEW")));
    }

    private void saveDocument(String filename, DocumentStatus status) {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Status Filter Co")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
        documentRepository.save(Document.builder()
                .originalFilename(filename)
                .storagePath("test/" + filename)
                .status(status)
                .client(client)
                .uploadedAt(OffsetDateTime.now())
                .build());
    }
}
