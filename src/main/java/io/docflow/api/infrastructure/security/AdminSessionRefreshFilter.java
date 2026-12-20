package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.entity.AdminUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Ends an admin panel session once its admin's password has changed or the admin is gone,
 * and takes the role from the database on every request, as the JWT filter does.
 * Created in SecurityConfig, not a @Component, so it only runs in the admin pages chain.
 */
@RequiredArgsConstructor
public class AdminSessionRefreshFilter extends OncePerRequestFilter {

    private final CurrentAdminLookup currentAdminLookup;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || auth instanceof AnonymousAuthenticationToken) {
            filterChain.doFilter(request, response);
            return;
        }

        Integer tokenVersion = auth.getPrincipal() instanceof AdminUserDetails details ? details.getTokenVersion() : null;
        Optional<AdminUser> admin = currentAdminLookup.findCurrent(auth.getName(), tokenVersion);

        if (admin.isEmpty()) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            SecurityContextHolder.clearContext();
            response.sendRedirect(request.getContextPath() + "/admin/login?revoked");
            return;
        }

        UsernamePasswordAuthenticationToken refreshed = new UsernamePasswordAuthenticationToken(
                auth.getPrincipal(), null, List.of(new SimpleGrantedAuthority(admin.get().getRole())));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(refreshed);
        SecurityContextHolder.setContext(context);

        filterChain.doFilter(request, response);
    }
}
