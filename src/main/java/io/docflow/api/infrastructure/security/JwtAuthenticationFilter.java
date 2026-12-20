package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.SignatureException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final SecurityErrorWriter errorWriter;
    private final AdminUserRepository adminUserRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String jwt = authHeader.substring(7);

        try {
            Claims claims = jwtService.parseToken(jwt);

            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                // The signature only proves we issued the token. Whether it still counts
                // (admin still exists, password not changed since) is in the database.
                Optional<AdminUser> admin = adminUserRepository.findByUserName(claims.getSubject());
                Integer tokenVersion = JwtService.tokenVersionOf(claims);

                if (admin.isEmpty() || tokenVersion == null || tokenVersion != admin.get().getTokenVersion()) {
                    errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_REVOKED",
                            "Token is no longer valid. Log in again.");
                    return;
                }

                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        admin.get().getUserName(),
                        null,
                        List.of(new SimpleGrantedAuthority(admin.get().getRole()))
                );
                SecurityContextHolder.getContext().setAuthentication(authToken);
            }
        } catch (ExpiredJwtException e) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_EXPIRED", "Token has expired");
            return;
        } catch (MalformedJwtException e) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN", "Invalid token format");
            return;
        } catch (SignatureException e) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN", "Invalid token signature");
            return;
        } catch (Exception e) {
            errorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN", "Authentication failed");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
