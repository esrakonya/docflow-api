package io.docflow.api.infrastructure.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.hamcrest.Matchers.containsString;

/**
 * Runs against the real server (TestRestTemplate), not MockMvc: a 403 from Spring Security
 * goes through the servlet container's /error dispatch, which MockMvc does not perform.
 * That dispatch used to land in the admin JWT chain and turn every 403 into
 * "401 Missing token".
 */
class ForbiddenResponseTest extends BaseIntegrationTest {

    @Autowired private TestRestTemplate rest;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private JwtService jwtService;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void validTokenWithoutAdminRoleGets403InTheStandardFormat() throws Exception {
        AdminUser support = adminUserRepository.save(AdminUser.builder()
                .userName("support-" + UUID.randomUUID().toString().substring(0, 8))
                .password("hash")
                .role("ROLE_SUPPORT")
                .createdAt(OffsetDateTime.now())
                .build());
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(jwtService.generateToken(support));
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> response = rest.exchange(
                "/api/v1/admin/documents/" + UUID.randomUUID() + "/correction",
                HttpMethod.PUT, new HttpEntity<>("{}", headers), String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(403);
        assertThat(objectMapper.readTree(response.getBody()).get("code").asText()).isEqualTo("ACCESS_DENIED");
    }

    @Test
    void securityErrorsAreUtf8Json() {
        ResponseEntity<String> response = rest.getForEntity("/api/v1/documents", String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getHeaders().getContentType().getCharset()).isEqualTo(StandardCharsets.UTF_8);
    }

    // Any error sent through the container's error page keeps its own status.
    @Test
    void urlRejectedByTheFirewallGets400Not401() throws Exception {
        ResponseEntity<String> response = rest.exchange(
                URI.create(rest.getRootUri() + "/api/v1//documents"), HttpMethod.GET, HttpEntity.EMPTY, String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
    }

    // A login form left open until the session expired: the CSRF token no longer matches.
    @Test
    void staleAdminLoginFormGoesBackToTheLoginPage() {
        ResponseEntity<String> response = postFormWithoutCsrf("/admin/login");

        assertThat(response.getStatusCode().value()).isEqualTo(302);
        assertThat(response.getHeaders().getLocation()).hasToString(rest.getRootUri() + "/admin/login?expired");
    }

    @Test
    void staleDashboardFormGoesBackToTheDashboardLoginPage() {
        ResponseEntity<String> response = postFormWithoutCsrf("/dashboard/logout");

        assertThat(response.getStatusCode().value()).isEqualTo(302);
        assertThat(response.getHeaders().getLocation()).hasToString(rest.getRootUri() + "/dashboard/login?expired");
    }

    @Test
    void loginPagesExplainThatTheSessionExpired() throws Exception {
        mockMvc.perform(get("/admin/login").param("expired", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Your session expired")));
        mockMvc.perform(get("/dashboard/login").param("expired", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Your session expired")));
    }

    private ResponseEntity<String> postFormWithoutCsrf(String path) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        headers.setAccept(List.of(MediaType.TEXT_HTML));
        // Do not follow the redirect: the test is about where it points.
        return rest.withRedirects(ClientHttpRequestFactorySettings.Redirects.DONT_FOLLOW)
                .exchange(path, HttpMethod.POST, new HttpEntity<>("username=a&password=b", headers), String.class);
    }
}
