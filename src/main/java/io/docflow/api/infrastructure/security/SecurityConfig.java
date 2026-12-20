package io.docflow.api.infrastructure.security;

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
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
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
                .csrf(Customizer.withDefaults())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/dashboard/login", "/dashboard/csrf").permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(e -> e.authenticationEntryPoint(
                        new LoginUrlAuthenticationEntryPoint("/dashboard/login")
                ))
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
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, authException) ->
                        securityErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                                "AUTHENTICATION_REQUIRED", "Missing API key. Send it in the X-API-KEY header.")))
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
                .csrf(Customizer.withDefaults())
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
                .addFilterBefore(new AdminLoginAttemptFilter(loginAttemptService), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new AdminSessionRefreshFilter(currentAdminLookup), AuthorizationFilter.class)
                .logout(logout -> logout
                        .logoutUrl("/admin/logout")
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
                        .requestMatchers("/favicon.ico", "/css/**", "/js/**", "/images/**").permitAll()
                        .requestMatchers("/api/v1/webhooks/stripe").permitAll()
                        .requestMatchers("/payment/**").permitAll()
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers(EndpointRequest.to(HealthEndpoint.class)).permitAll()
                        .requestMatchers(EndpointRequest.toAnyEndpoint()).hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint((request, response, authException) ->
                        securityErrorWriter.write(response, HttpServletResponse.SC_UNAUTHORIZED,
                                "AUTHENTICATION_REQUIRED", "Missing token. Send it in the Authorization header as: Bearer <token>")))
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

}
