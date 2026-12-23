package io.docflow.api.core.document;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

// The servlet container (Tomcat) enforces multipart size limits before our FileValidator runs.
// MockMvc skips the container, so this test sends a real HTTP request instead.
class MultipartSizeLimitIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void fileBetweenOneAndTenMegabytes_isAccepted() {
        String apiKey = createClientAndApiKey();
        when(storageService.store(any())).thenReturn("size-test-" + UUID.randomUUID() + ".pdf");

        byte[] content = new byte[2 * 1024 * 1024];
        byte[] header = "%PDF-1.5\n".getBytes();
        System.arraycopy(header, 0, content, 0, header.length);


        // Multipart form: like curl -F "file=@invoice.pdf"
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(content) {
            @Override public String getFilename() { return "large-invoice.pdf"; }
        });


        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.set("X-API-KEY", apiKey);

        ResponseEntity<String> response = restTemplate.postForEntity(
                "/api/v1/documents/upload", new HttpEntity<>(body, headers), String.class);

        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.ACCEPTED);

    }

    private String createClientAndApiKey() {
        Plan plan = planRepository.save(Plan.builder()
                .name("SIZE_TEST_" + UUID.randomUUID())
                .monthlyQuota(5)
                .rateLimitPerMin(10)
                .apiRateLimitPerMin(60)
                .build());
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Size test " + UUID.randomUUID())
                .status(ClientStatus.ACTIVE)
                .plan(plan)
                .build());
        String apiKey = "size-test-" + UUID.randomUUID();

        when(clientCacheService.getClientByApiKey(apiKey)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .monthlyQuota(plan.getMonthlyQuota())
                .rateLimitPerMin(plan.getRateLimitPerMin())
                .planName(plan.getName())
                .build()));
        return apiKey;
    }
}
