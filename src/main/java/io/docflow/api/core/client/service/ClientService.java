package io.docflow.api.core.client.service;

import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.billing.repository.PlanRepository;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.ClientRegistrationResponse;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ApiKey;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.client.repository.ApiClientRepository;
import io.docflow.api.core.client.repository.ApiKeyRepository;
import io.docflow.api.core.document.mapper.DocumentMapper;
import io.docflow.api.infrastructure.exception.ResourceNotFoundException;
import io.docflow.api.infrastructure.util.ApiKeyGenerator;
import io.docflow.api.infrastructure.util.HashUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClientService {

    private final ApiClientRepository apiClientRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final PlanRepository planRepository;
    private final DocumentMapper documentMapper;
    private final ClientCacheService clientCacheService;

    @Transactional
    public ClientRegistrationResponse registerNewClient(String companyName) {
        log.info("Registering new client for company: {}", companyName);

        Plan freePlan = planRepository.findByName(PlanTier.FREE)
                .orElseThrow(() -> {
                    log.error("CRITICAL: Default FREE plan not found in database!");
                    return new IllegalStateException("System configuration error: Default subscription tier missing.");
                });

        String rawKey = ApiKeyGenerator.generateRawKey();
        String hashedkey = HashUtils.sha256(rawKey);

        String webhookSecret = UUID.randomUUID().toString().replace("-", "");

        ApiClient client = ApiClient.builder()
                .companyName(companyName)
                .webhookSecret(webhookSecret)
                .plan(freePlan)
                .status(ClientStatus.ACTIVE)
                .build();

        ApiClient saved = apiClientRepository.save(client);

        ApiKey apiKey = ApiKey.builder()
                .client(saved)
                .keyHash(hashedkey)
                .label("Default Key")
                .active(true)
                .build();

        apiKeyRepository.save(apiKey);

        log.info("Client saved to DB with ID: {}", saved.getId());


        ClientRegistrationResponse response = new ClientRegistrationResponse(
                saved.getId(),
                saved.getCompanyName(),
                rawKey,
                saved.getWebhookSecret()
        );

        return response;
    }

    @Transactional
    public void updateClientStatus(UUID clientId, ClientStatus newStatus) {
        ApiClient client = apiClientRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client", "id", clientId));

        client.setStatus(newStatus);
        apiClientRepository.save(client);

        clientCacheService.evictAllCacheForClient(client.getId());

        log.info("Client {} status uploaded to {} and cache cleared.", clientId, newStatus);
    }

    @Transactional(readOnly = true)
    public Optional<ApiClientDto> findCurrentClient(UUID clientId) {
        return apiClientRepository.findById(clientId)
                .map(client -> ApiClientDto.builder()
                        .id(client.getId())
                        .companyName(client.getCompanyName())
                        .status(client.getStatus())
                        .monthlyQuota(client.getPlan().getMonthlyQuota())
                        .rateLimitPerMin(client.getPlan().getRateLimitPerMin())
                        .apiRateLimitPerMin(client.getPlan().getApiRateLimitPerMin())
                        .planName(client.getPlan().getName())
                        .stripeCustomerId(client.getStripeCustomerId())
                        .subscribed(client.getStripeSubscriptionId() != null)
                        .build());
    }
}
