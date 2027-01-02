package io.docflow.api.web;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ApiKey;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.client.entity.UsageRecord;
import io.docflow.api.core.client.repository.ApiKeyRepository;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The pages render with the shared stylesheet and show what a user needs at a glance.
 */
class UiPagesRenderTest extends BaseIntegrationTest {

    @Autowired
    private ExtractedDataRepository extractedDataRepository;

    @Autowired
    private ApiKeyRepository apiKeyRepository;

    // What the pages print for 2099-11-03 12:00 UTC: UTC text for readers without JavaScript,
    // and the exact moment for the script that turns it into the reader's own time.
    private static final String UTC_TIME_ELEMENT =
            "<time data-local-time datetime=\"2099-11-03T12:00:00Z\">03 Nov 2099, 12:00 UTC</time>";

    @Test
    @DisplayName("The stylesheet is served without logging in, so login pages are styled too")
    void stylesheetIsPublic() throws Exception {
        mockMvc.perform(get("/css/app.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"));
    }

    @Test
    @DisplayName("The local-time script is served without logging in")
    void localTimeScriptIsPublic() throws Exception {
        mockMvc.perform(get("/js/local-times.js"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/javascript"))
                .andExpect(content().string(containsString("data-local-time")));
    }

    @Test
    @DisplayName("The admin list shows upload times in UTC, labelled, with the moment for the local-time script")
    void adminListShowsUploadTimeInUtc() throws Exception {
        ApiClient client = saveClient("Upload Time Co");
        saveDocument(client, "upload-time.png", DocumentStatus.PROCESSED);

        mockMvc.perform(get("/admin/dashboard").with(seededAdminSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(UTC_TIME_ELEMENT)))
                .andExpect(content().string(containsString("src=\"/js/local-times.js\"")));
    }

    @Test
    @DisplayName("The API keys page shows when each key was created in UTC, labelled, with the moment for the local-time script")
    void keysPageShowsCreatedTimeInUtc() throws Exception {
        ApiClient client = saveClient("Key Time Co");
        apiKeyRepository.save(ApiKey.builder()
                .client(client)
                .keyHash("key-time-" + UUID.randomUUID())
                .label("Key time check")
                .createdAt(OffsetDateTime.of(2099, 11, 3, 12, 0, 0, 0, ZoneOffset.UTC))
                .build());

        mockMvc.perform(get("/dashboard/keys").with(authentication(sessionFor(client))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(UTC_TIME_ELEMENT)))
                .andExpect(content().string(containsString("src=\"/js/local-times.js\"")));
    }

    @Test
    @DisplayName("Both login pages link the shared stylesheet")
    void loginPagesLinkTheStylesheet() throws Exception {
        mockMvc.perform(get("/dashboard/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/css/app.css\"")));
        mockMvc.perform(get("/admin/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/css/app.css\"")));
    }

    @Test
    @DisplayName("The logo is a picture screen readers skip, and the tab icon comes with the page")
    void logoIsDecorativeAndTabIconIsInline() throws Exception {
        for (String page : List.of("/dashboard/login", "/admin/login")) {
            mockMvc.perform(get(page))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("<span class=\"brand-mark\" aria-hidden=\"true\"></span>DocFlow API")))
                    .andExpect(content().string(containsString("<link rel=\"icon\" href=\"data:image/svg+xml,")));
        }
    }

    @Test
    @DisplayName("The usage page shows how much of the monthly quota is used as a bar")
    void usagePageShowsQuotaBar() throws Exception {
        ApiClient client = saveClient("Usage Bar Co");
        usageRecordRepository.save(UsageRecord.builder()
                .client(client)
                .usageMonth(LocalDate.now().toString().substring(0, 7))
                .requestCount(25)
                .build());

        mockMvc.perform(get("/dashboard").with(authentication(sessionFor(client))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("role=\"progressbar\"")))
                .andExpect(content().string(containsString("aria-valuenow=\"25\"")))
                .andExpect(content().string(containsString("<strong>25</strong>")))
                .andExpect(content().string(containsString("of 100 documents used")));
    }

    @Test
    @DisplayName("The admin list shows each status as a coloured badge with a readable name")
    void adminListShowsStatusBadges() throws Exception {
        ApiClient client = saveClient("Badge Co");
        saveDocument(client, "needs-review-badge.png", DocumentStatus.NEEDS_REVIEW);
        saveDocument(client, "processed-badge.png", DocumentStatus.PROCESSED);

        mockMvc.perform(get("/admin/dashboard").with(seededAdminSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<span class=\"badge badge-warning\">Needs review</span>")))
                .andExpect(content().string(containsString("<span class=\"badge badge-success\">Processed</span>")))
                .andExpect(content().string(containsString("03 Nov 2099")));
    }

    @Test
    @DisplayName("The invoice summary shows the total amount, not only the tax")
    void invoiceSummaryShowsTotal() throws Exception {
        ApiClient client = saveClient("Summary Total Co");
        Document document = saveDocument(client, "summary-total.png", DocumentStatus.PROCESSED);
        extractedDataRepository.save(ExtractedData.builder()
                .document(document)
                .vendorName("Total Vendor")
                .invoiceNumber("INV-TOTAL")
                .invoiceDate(LocalDate.of(2026, 11, 1))
                .currency("EUR")
                .totalAmount(new BigDecimal("760.80"))
                .taxAmount(new BigDecimal("126.80"))
                .overallConfidence(new BigDecimal("0.95"))
                .validationWarnings(new ArrayList<>())
                .lineItems(new ArrayList<>())
                .build());

        mockMvc.perform(get("/admin/dashboard/document/" + document.getId()).with(seededAdminSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("760.80 EUR")));
    }

    private ApiClient saveClient(String name) {
        return apiClientRepository.save(ApiClient.builder()
                .companyName(name + " " + UUID.randomUUID())
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
    }

    private Document saveDocument(ApiClient client, String filename, DocumentStatus status) {
        return documentRepository.save(Document.builder()
                .originalFilename(filename)
                .storagePath("test/" + filename)
                .status(status)
                .client(client)
                // Far in the future, so these sort first in the newest-first list whatever other tests saved;
                // noon UTC, so the date reads 03 Nov in any time zone the tests run in.
                .uploadedAt(OffsetDateTime.of(2099, 11, 3, 12, 0, 0, 0, ZoneOffset.UTC))
                .build());
    }

    private UsernamePasswordAuthenticationToken sessionFor(ApiClient client) {
        ApiClientDto principal = ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .planName("FREE")
                .monthlyQuota(100)
                .rateLimitPerMin(5)
                .build();
        return new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_CLIENT")));
    }
}
