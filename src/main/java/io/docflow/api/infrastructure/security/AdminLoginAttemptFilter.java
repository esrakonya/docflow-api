package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.service.LoginAttemptService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class AdminLoginAttemptFilter extends OncePerRequestFilter {

    private final LoginAttemptService loginAttemptService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        boolean isLoginSubmit = "POST".equals(request.getMethod())
                && request.getRequestURI().equals(request.getContextPath() + "/admin/login");

        if (isLoginSubmit && loginAttemptService.isBlocked(request.getRemoteAddr(), request.getParameter("username"))) {
            response.sendRedirect(request.getContextPath() + "/admin/login?locked");
            return;
        }
        filterChain.doFilter(request, response);

    }
}
