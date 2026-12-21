package io.docflow.api.infrastructure.security;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.client.service.ClientCacheService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;

@Component
@RequiredArgsConstructor
@Slf4j
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    private static final  long EXPIRY_WARNING_THRESHOLD_DAYS = 7;

    private final ClientCacheService clientCacheService;
    private final SecurityErrorWriter errorWriter;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() != null) {
            filterChain.doFilter(request, response);
            return;
        }

        String apiKey = request.getHeader("X-API-KEY");
        if (apiKey == null) {
            filterChain.doFilter(request, response);
            return;
        }

        if (apiKey != null && !apiKey.isBlank()) {
            try {
                var clientDtoOpt = clientCacheService.getClientByApiKey(apiKey);

                if (clientDtoOpt.isEmpty()) {
                    errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_API_KEY", "Invalid API Key");
                    return;
                }

                ApiClientDto clientDto = clientDtoOpt.get();

                if (clientDto.getStatus() != ClientStatus.ACTIVE) {
                    log.warn("Access denied for client '{}' with status: {}", clientDto.getCompanyName(), clientDto.getStatus());
                    errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "CLIENT_NOT_ACTIVE", "API Key is " + clientDto.getStatus().name());
                    return;
                }

                addExpiryWarningHeaderIfNeeded(response, clientDto);

                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                        clientDto,
                        null,
                        Collections.singletonList(new SimpleGrantedAuthority("ROLE_CLIENT"))
                );

                SecurityContextHolder.getContext().setAuthentication(authentication);
                log.debug("Client authenticated successfully via API Key: {}", clientDto.getCompanyName());

            } catch (BadCredentialsException ex) {
                errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_API_KEY", "Invalid API Key");
                return;
            } catch (Exception ex) {
                log.error("Authentication filter critical error: ", ex);
                errorWriter.write(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "Internal authentication error");
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private void addExpiryWarningHeaderIfNeeded(HttpServletResponse response, ApiClientDto clientDto) {
        OffsetDateTime expiresAt = clientDto.getExpiresAt();
        if (expiresAt == null) {
            return;
        }

        long daysUntilExpiry = Duration.between(OffsetDateTime.now(), expiresAt).toDays();
        if (daysUntilExpiry >= 0 && daysUntilExpiry <= EXPIRY_WARNING_THRESHOLD_DAYS) {
            response.setHeader("X-API-Key-Expires-Soon", "true");
            // Always UTC, like the JSON (spring.jackson.time-zone). toString() would use the
            // server's offset and drop the seconds when they are zero.
            response.setHeader("X-API-Key-Expires-At", DateTimeFormatter.ISO_INSTANT.format(expiresAt));
        }
    }
}
