package io.docflow.api.web.dashboard;

import io.docflow.api.infrastructure.exception.ErrorResponse;
import io.docflow.api.web.dashboard.DashboardSessionService.LoginResult;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardAuthController {

    private final DashboardSessionService dashboardSessionService;

    /**
     * Returns the current CSRF token so a non-form client (curl, a future
     * fetch()-based page interaction) can read it before making a state
     * changing request. Once real Thymeleaf forms exist, the token is
     * embedded automatically and this endpoint becomes optional, but it
     * stays useful for testing and for any JS-driven interaction later.
     */
    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> csrfToken(CsrfToken csrfToken) {
        return ResponseEntity.ok(Map.of(
                "token", csrfToken.getToken(),
                "headerName", csrfToken.getHeaderName()
        ));
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> login(@Valid @RequestBody DashboardLoginRequest request, HttpServletRequest httpRequest) {
        return switch (dashboardSessionService.login(request.apiKey(), httpRequest)) {
            case LoginResult.Success success -> ResponseEntity.ok(Map.of("message", "Login successful"));
            case LoginResult.UnknownKey unknown -> unauthorized("INVALID_API_KEY", "Invalid API Key");
            case LoginResult.Inactive inactive -> unauthorized("CLIENT_NOT_ACTIVE", "API Key is " + inactive.status().name());
        };
    }

    /** Same codes and messages as the API key filter, so a client handles both the same way. */
    private static ResponseEntity<ErrorResponse> unauthorized(String code, String message) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ErrorResponse(code, message, OffsetDateTime.now(ZoneOffset.UTC), List.of()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
        dashboardSessionService.logout(httpRequest);
        return ResponseEntity.noContent().build();
    }
}
