package io.docflow.api.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * The admin panel and the client dashboard are separate logins. One browser can hold both
 * (the product owner trying the dashboard with a test key, say), and neither may end or
 * take over the other. Both live in the same session, each under its own attributes.
 * Runs on the real server with a cookie jar, as a browser would.
 *
 * Runs in a fresh application context: MockMvc's csrf() in other tests swaps each chain's CSRF
 * repository for a default one, and the real server shares those filters, so in a reused
 * context the two panels would seem to share one CSRF token.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class SeparatePanelSessionsTest extends BaseIntegrationTest {

    private static final String ADMIN_PASSWORD = "two-sessions-password";
    private static final String API_KEY = "two-sessions-key";
    private static final Pattern CSRF_INPUT = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

    @LocalServerPort private int port;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
    private final Map<String, String> cookies = new LinkedHashMap<>();
    private String adminName;
    private AdminUser admin;
    private ApiClient client;

    @BeforeEach
    void setUp() {
        client = apiClientRepository.save(ApiClient.builder()
                .companyName("Two Sessions Co")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
        when(clientCacheService.getClientByApiKey(API_KEY)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .planName(client.getPlan().getName())
                .monthlyQuota(client.getPlan().getMonthlyQuota())
                .rateLimitPerMin(client.getPlan().getRateLimitPerMin())
                .build()));

        adminName = "two-sessions-" + UUID.randomUUID().toString().substring(0, 8);
        admin = adminUserRepository.save(AdminUser.builder()
                .userName(adminName)
                .password(passwordEncoder.encode(ADMIN_PASSWORD))
                .role("ROLE_ADMIN")
                .createdAt(OffsetDateTime.now())
                .build());
    }

    // The bug: opening the admin login page after a dashboard login said "the admin
    // password was changed" and logged the client out.
    @Test
    void openingTheAdminLoginKeepsTheClientLoggedIn() throws Exception {
        clientLogIn();

        HttpResponse<String> adminLogin = get("/admin/login");
        assertThat(adminLogin.statusCode()).isEqualTo(200);
        assertThat(adminLogin.body()).doesNotContain("admin password was changed");

        assertThat(get("/dashboard").statusCode()).isEqualTo(200);
    }

    @Test
    void bothLoginsWorkSideBySide() throws Exception {
        clientLogIn();
        adminLogIn();

        assertThat(get("/dashboard").statusCode()).isEqualTo(200);
        assertThat(get("/admin/dashboard").statusCode()).isEqualTo(200);
    }

    // Each panel has its own CSRF token: a token from one is refused by the other.
    @Test
    void aDashboardFormTokenDoesNotWorkInTheAdminPanel() throws Exception {
        clientLogIn();
        adminLogIn();

        HttpResponse<String> logout = post("/admin/logout", Map.of("_csrf", csrfFrom(get("/dashboard"))));
        assertThat(logout.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/admin/login?expired"));
        assertThat(get("/admin/dashboard").statusCode()).as("the admin is still logged in").isEqualTo(200);
    }

    @Test
    void adminLogoutLeavesTheClientLoggedIn() throws Exception {
        clientLogIn();
        adminLogIn();

        HttpResponse<String> logout = post("/admin/logout", Map.of("_csrf", csrfFrom(get("/admin/dashboard"))));
        assertThat(logout.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/admin/login?logout"));

        assertThat(get("/admin/dashboard").statusCode()).as("the admin is logged out").isEqualTo(302);
        assertThat(get("/dashboard").statusCode()).as("the client is not").isEqualTo(200);
    }

    @Test
    void clientLogoutLeavesTheAdminLoggedIn() throws Exception {
        adminLogIn();
        clientLogIn();

        HttpResponse<String> logout = post("/dashboard/logout-page", Map.of("_csrf", csrfFrom(get("/dashboard"))));
        assertThat(logout.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/dashboard/login"));

        assertThat(get("/dashboard").statusCode()).as("the client is logged out").isEqualTo(302);
        assertThat(get("/admin/dashboard").statusCode()).as("the admin is not").isEqualTo(200);
    }

    @Test
    void aChangedAdminPasswordEndsOnlyTheAdminLogin() throws Exception {
        clientLogIn();
        adminLogIn();

        admin.changePassword(passwordEncoder.encode("a-new-password"));
        adminUserRepository.save(admin);

        HttpResponse<String> adminPage = get("/admin/dashboard");
        assertThat(adminPage.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/admin/login?revoked"));
        assertThat(get("/admin/dashboard").statusCode()).as("the admin stays logged out").isEqualTo(302);
        assertThat(get("/dashboard").statusCode()).as("the client is still logged in").isEqualTo(200);
    }

    @Test
    void aSuspendedClientEndsOnlyTheDashboardLogin() throws Exception {
        adminLogIn();
        clientLogIn();

        client.setStatus(ClientStatus.SUSPENDED);
        apiClientRepository.save(client);

        HttpResponse<String> dashboard = get("/dashboard");
        assertThat(dashboard.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/dashboard/login?inactive"));
        assertThat(get("/admin/dashboard").statusCode()).as("the admin is still logged in").isEqualTo(200);
    }

    // A dashboard page asked for while logged out must not become where the admin login lands.
    @Test
    void theAdminLoginIgnoresADashboardPageAskedForEarlier() throws Exception {
        assertThat(get("/dashboard/keys").statusCode()).isEqualTo(302);

        adminLogIn();
    }

    // An admin login is not a client login: the dashboard asks for an API key.
    @Test
    void adminLoginDoesNotOpenTheDashboard() throws Exception {
        adminLogIn();

        HttpResponse<String> dashboard = get("/dashboard");
        assertThat(dashboard.statusCode()).isEqualTo(302);
        assertThat(dashboard.headers().firstValue("Location")).hasValueSatisfying(l -> assertThat(l).endsWith("/dashboard/login"));
    }

    private void clientLogIn() throws Exception {
        JsonNode csrf = objectMapper.readTree(get("/dashboard/csrf").body());
        HttpResponse<String> login = send(HttpRequest.newBuilder(url("/dashboard/login"))
                .header("Content-Type", "application/json")
                .header(csrf.get("headerName").asText(), csrf.get("token").asText())
                .POST(HttpRequest.BodyPublishers.ofString("{\"apiKey\":\"" + API_KEY + "\"}")));
        assertThat(login.statusCode()).as("client login").isEqualTo(200);
        assertThat(get("/dashboard").statusCode()).isEqualTo(200);
    }

    private void adminLogIn() throws Exception {
        String csrf = csrfFrom(get("/admin/login"));
        HttpResponse<String> login = post("/admin/login",
                Map.of("username", adminName, "password", ADMIN_PASSWORD, "_csrf", csrf));
        assertThat(login.headers().firstValue("Location")).as("admin login")
                .hasValueSatisfying(l -> assertThat(l).endsWith("/admin/dashboard"));
    }

    private String csrfFrom(HttpResponse<String> page) {
        Matcher m = CSRF_INPUT.matcher(page.body());
        assertThat(m.find()).as("CSRF field on the page").isTrue();
        return m.group(1);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(url(path)).GET());
    }

    private HttpResponse<String> post(String path, Map<String, String> form) throws Exception {
        String body = form.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        return send(HttpRequest.newBuilder(url(path))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookies.entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining("; ")));
        }
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        for (String setCookie : response.headers().allValues("Set-Cookie")) {
            String[] nameValue = setCookie.split(";", 2)[0].split("=", 2);
            if (nameValue[1].isEmpty() || setCookie.contains("Max-Age=0")) {
                cookies.remove(nameValue[0]);
            } else {
                cookies.put(nameValue[0], nameValue[1]);
            }
        }
        return response;
    }

    private URI url(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
