package io.docflow.api.infrastructure.security;

import jakarta.servlet.Filter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import jakarta.servlet.DispatcherType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.access.DelegatingAccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import java.util.LinkedHashMap;
import io.docflow.api.core.admin.service.LoginAttemptService;
import io.docflow.api.core.client.service.ClientService;
import io.docflow.api.web.dashboard.DashboardSessionRefreshFilter;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
@Slf4j
public class SecurityConfig {

    private final ApiKeyAuthenticationFilter apiKeyFilter;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final LoginAttemptService loginAttemptService;
    private final ClientService clientService;
    private final SecurityErrorWriter securityErrorWriter;
    private final CurrentAdminLookup currentAdminLookup;


    @Bean
    @Order(1)
    public SecurityFilterChain dashboardFilterChain(HttpSecurity http) throws Exception {
        return  http
                .securityMatchers(matcher -> matcher
                        .requestMatchers("/dashboard/**"))
                .securityContext(c -> c.securityContextRepository(PanelSessions.DASHBOARD.contextRepository()))
                .csrf(c -> c.csrfTokenRepository(PanelSessions.DASHBOARD.csrfRepository()))
                // The dashboard login does not send people back to the page they asked for, and a
                // saved dashboard URL must not become where the admin login lands.
                .requestCache(c -> c.requestCache(new NullRequestCache()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/dashboard/login", "/dashboard/csrf").permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/dashboard/login"))
                        .accessDeniedHandler(staleFormRedirect("/dashboard/login?expired")))
                .addFilterBefore(new DashboardSessionRefreshFilter(clientService), AuthorizationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatchers(matcher -> matcher
                        .requestMatchers("/api/v1/documents", "/api/v1/documents/**", "/api/v1/me/**", "/api/v1/billing/**"))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .addFilterBefore(apiKeyFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, authException) ->
                                securityErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                                        "AUTHENTICATION_REQUIRED", "Missing API key. Send it in the X-API-KEY header."))
                        .accessDeniedHandler(jsonAccessDenied()))
                .build();
    }

    @Bean
    @Order(3)
    public SecurityFilterChain adminPagesFilterChain(HttpSecurity http) throws Exception {
        SavedRequestAwareAuthenticationSuccessHandler defaultSuccess = new SavedRequestAwareAuthenticationSuccessHandler();
        defaultSuccess.setDefaultTargetUrl("/admin/dashboard");
        SimpleUrlAuthenticationFailureHandler defaultFailure = new SimpleUrlAuthenticationFailureHandler("/admin/login?error");

        return http
                .securityMatchers(matcher -> matcher.requestMatchers(
                        "/admin/**", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**"))
                .securityContext(c -> c.securityContextRepository(PanelSessions.ADMIN.contextRepository()))
                .csrf(c -> c.csrfTokenRepository(PanelSessions.ADMIN.csrfRepository()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/admin/login").permitAll()
                        .anyRequest().hasRole("ADMIN")
                )
                .formLogin(form -> form
                        .loginPage("/admin/login")
                        .successHandler((request, response, authentication) -> {
                            loginAttemptService.recordSuccess(request.getRemoteAddr(), request.getParameter("username"));
                            defaultSuccess.onAuthenticationSuccess(request, response, authentication);
                        })
                        .failureHandler((request, response, exception) -> {
                            loginAttemptService.recordFailure(request.getRemoteAddr(), request.getParameter("username"));
                            defaultFailure.onAuthenticationFailure(request, response, exception);
                        })
                )
                .exceptionHandling(e -> e.accessDeniedHandler(staleFormRedirect("/admin/login?expired")))
                .addFilterBefore(new AdminLoginAttemptFilter(loginAttemptService), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new AdminSessionRefreshFilter(currentAdminLookup), AuthorizationFilter.class)
                .logout(logout -> logout
                        .logoutUrl("/admin/logout")
                        // Removes only the admin login; a dashboard login in the same browser stays.
                        .invalidateHttpSession(false)
                        .logoutSuccessUrl("/admin/login?logout")
                )
                .build();
    }

    @Bean
    @Order(4)
    public SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // The container forwards sendError() calls to /error, which lands in this
                        // chain. Without this, every such error became "401 Missing token".
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/favicon.ico", "/css/**", "/js/**", "/fonts/**", "/images/**").permitAll()
                        .requestMatchers("/api/v1/webhooks/stripe").permitAll()
                        .requestMatchers("/payment/**").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers(EndpointRequest.to(HealthEndpoint.class)).permitAll()
                        .requestMatchers(EndpointRequest.toAnyEndpoint()).hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((request, response, authException) ->
                                securityErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                                        "AUTHENTICATION_REQUIRED", "Missing token. Send it in the Authorization header as: Bearer <token>"))
                        .accessDeniedHandler(jsonAccessDenied()))
                .build();
    }

    /** JSON chains: a known caller without the right role gets 403 in the standard error format. */
    private AccessDeniedHandler jsonAccessDenied() {
        return (request, response, ex) -> securityErrorWriter.write(response, HttpServletResponse.SC_FORBIDDEN,
                "ACCESS_DENIED", "Your credentials do not give access to this endpoint.");
    }

    /**
     * Browser chains: a CSRF failure almost always means the form was open until the session
     * expired, so send the user back to log in. Any other 403 keeps Spring's default.
     */
    private AccessDeniedHandler staleFormRedirect(String loginUrl) {
        LinkedHashMap<Class<? extends AccessDeniedException>, AccessDeniedHandler> handlers = new LinkedHashMap<>();
        handlers.put(CsrfException.class, (request, response, ex) ->
                response.sendRedirect(request.getContextPath() + loginUrl));
        return new DelegatingAccessDeniedHandler(handlers, new AccessDeniedHandlerImpl());
    }

    // Both filters are @Components (they need injected beans), and Spring Boot registers every
    // Filter bean as a servlet filter for all requests. They must only run inside their own
    // security chain, so that extra registration is switched off.
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterOutsideSecurityChains(JwtAuthenticationFilter filter) {
        return disabledRegistration(filter);
    }

    @Bean
    public FilterRegistrationBean<ApiKeyAuthenticationFilter> apiKeyFilterOutsideSecurityChains(ApiKeyAuthenticationFilter filter) {
        return disabledRegistration(filter);
    }

    private static <T extends Filter> FilterRegistrationBean<T> disabledRegistration(T filter) {
        FilterRegistrationBean<T> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

}
