package io.docflow.api;

import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.billing.repository.PlanRepository;
import io.docflow.api.core.client.repository.ApiClientRepository;
import io.docflow.api.core.client.repository.UsageRecordRepository;
import io.docflow.api.core.client.service.ClientCacheService;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.core.client.service.RateLimitingService;
import io.docflow.api.core.document.repository.DocumentRepository;
import io.docflow.api.core.storage.service.StorageService;
import io.docflow.api.infrastructure.security.AdminUserDetails;
import io.docflow.api.infrastructure.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import software.amazon.awssdk.services.s3.S3Client;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@AutoConfigureMockMvc
public abstract class BaseIntegrationTest {
    @Autowired protected ApiClientRepository apiClientRepository;
    @Autowired protected DocumentRepository documentRepository;
    @Autowired protected UsageRecordRepository usageRecordRepository;
    @Autowired protected PlanRepository planRepository;
    @Autowired protected MockMvc mockMvc;


    @Autowired private AdminUserRepository adminUsers;
    @Autowired private JwtService jwtTokens;
    @Value("${app.admin.username}") private String seededAdminUsername;

    @MockitoBean protected ClientCacheService clientCacheService;
    @MockitoBean protected RedisTemplate<String, Object> redisTemplate;
    @MockitoBean protected RedisConnectionFactory redisConnectionFactory;
    @MockitoBean protected RateLimitingService rateLimitingService;
    @MockitoBean protected S3Client s3Client;
    @MockitoBean protected StorageService storageService;

    // The real service returns the client's remaining requests; a bare mock would
    // return null and the upload endpoints could not build their headers.
    @BeforeEach
    void allowRequestsByDefault() {
        when(rateLimitingService.checkRateLimit(any())).thenReturn(new RateLimitStatus(10, 9, 60, 0));
    }

    /** The same token POST /api/v1/auth/login issues for the admin seeded from the test config. */
    protected String seededAdminToken() {
        AdminUser admin = adminUsers.findByUserName(seededAdminUsername).orElseThrow();
        return jwtTokens.generateToken(admin);
    }

    /** A logged-in admin panel session for the seeded admin, as /admin/login creates it. */
    protected RequestPostProcessor seededAdminSession() {
        AdminUser admin = adminUsers.findByUserName(seededAdminUsername).orElseThrow();
        return SecurityMockMvcRequestPostProcessors.user(AdminUserDetails.from(admin));
    }

    protected Plan getTestPlan(String planName) {
        return planRepository.findByName(planName)
                .orElseGet(() -> planRepository.save(Plan.builder()
                        .name(planName)
                        .monthlyQuota(100)
                        .rateLimitPerMin(10)
                        .apiRateLimitPerMin(60)
                        .build()));
    }


    protected Plan getFreePlan() {
        return getTestPlan(PlanTier.FREE);
    }
}
