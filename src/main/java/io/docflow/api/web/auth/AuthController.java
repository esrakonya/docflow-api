package io.docflow.api.web.auth;

import io.docflow.api.core.admin.dto.AdminLoginRequest;
import io.docflow.api.core.admin.dto.AdminLoginResponse;
import io.docflow.api.core.admin.service.AdminAuthService;
import io.docflow.api.core.admin.service.LoginAttemptService;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import io.docflow.api.infrastructure.security.JwtService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AdminAuthService adminAuthService;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttemptService;

    @PostMapping("/login")
    public ResponseEntity<AdminLoginResponse> login(@Valid @RequestBody AdminLoginRequest request, HttpServletRequest httpRequest) {
        String ip = httpRequest.getRemoteAddr();
        String username = request.username();

        if (loginAttemptService.isBlocked(ip, username)) {
            throw new RateLimitExceededException("Too many failed login attempts. Try again later.");
        }

        try {
            String token = adminAuthService.authenticate(request);
            loginAttemptService.recordSuccess(ip, username);
            return ResponseEntity.ok(new AdminLoginResponse(token));
        } catch (BadCredentialsException e) {
            loginAttemptService.recordFailure(ip, username);
            throw e;
        }
    }
}
