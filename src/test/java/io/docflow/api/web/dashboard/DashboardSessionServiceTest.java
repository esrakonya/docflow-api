package io.docflow.api.web.dashboard;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.client.service.ClientCacheService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// A login must issue a new session id, otherwise an id planted before login
// (session fixation) becomes an authenticated session for the attacker.
@ExtendWith(MockitoExtension.class)
class DashboardSessionServiceTest {

    @Mock
    private ClientCacheService clientCacheService;

    @InjectMocks
    private DashboardSessionService dashboardSessionService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void loginIssuesNewSessionId() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        String idBeforeLogin = request.getSession(true).getId();

        ApiClientDto client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .status(ClientStatus.ACTIVE)
                .build();

        when(clientCacheService.getClientByApiKey("valid-key")).thenReturn(Optional.of(client));

        assertThat(dashboardSessionService.login("valid-key", request))
                .isInstanceOf(DashboardSessionService.LoginResult.Success.class);

        assertThat(request.getSession(false).getId()).isNotEqualTo(idBeforeLogin);
    }
}
