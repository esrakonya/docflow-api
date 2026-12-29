package io.docflow.api.web.dashboard;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.client.service.ClientCacheService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import io.docflow.api.infrastructure.security.PanelSessions;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class DashboardSessionService {

    private final ClientCacheService clientCacheService;

    /**
     * What a login attempt came to. The service only says why a login failed; each caller
     * decides how to show it (the HTML form, the JSON endpoint).
     */
    public sealed interface LoginResult {
        record Success(ApiClientDto client) implements LoginResult { }
        record UnknownKey() implements LoginResult { }
        record Inactive(ClientStatus status) implements LoginResult { }
    }

    /**
     * Validates a raw API key and, if valid and active, establishes an
     * authenticated browser session for it.
     */
    public LoginResult login(String rawApiKey, HttpServletRequest httpRequest) {
        Optional<ApiClientDto> found = clientCacheService.getClientByApiKey(rawApiKey);
        if (found.isEmpty()) {
            return new LoginResult.UnknownKey();
        }

        ApiClientDto clientDto = found.get();
        if (clientDto.getStatus() != ClientStatus.ACTIVE) {
            return new LoginResult.Inactive(clientDto.getStatus());
        }

        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                clientDto, null, Collections.singletonList(new SimpleGrantedAuthority("ROLE_CLIENT")));

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        HttpSession session = httpRequest.getSession(true);
        httpRequest.changeSessionId();
        session.setAttribute(PanelSessions.DASHBOARD.loginAttribute(), context);

        return new LoginResult.Success(clientDto);
    }

    /** Ends the dashboard login only: an admin login in the same browser stays. */
    public void logout(HttpServletRequest httpRequest) {
        PanelSessions.DASHBOARD.endLogin(httpRequest);
        SecurityContextHolder.clearContext();
    }
}
