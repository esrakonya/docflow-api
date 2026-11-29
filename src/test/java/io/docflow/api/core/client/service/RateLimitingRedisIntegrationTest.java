package io.docflow.api.core.client.service;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// RateLimitingServiceTest Redis'i taklit ediyor (mock). Bu test ise GERÇEK bir Redis'e karşı çalışıyor,
// çünkü "zamanlayıcı var mı yok mu" sorusunu ancak gerçek Redis doğru cevaplayabilir.
// Spring'i hiç başlatmıyoruz: sadece Redis + RateLimitingService. Bu yüzden çok hızlı.
@Testcontainers
class RateLimitingRedisIntegrationTest {

    // Test başlarken Docker'da gerçek bir Redis ayağa kalkar, test bitince kapanır.
    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redisTemplate;

    // Normalde Spring bu bağlantıyı bizim için kurar. Spring'i başlatmadığımız için elle kuruyoruz.
    @BeforeAll
    static void connect() {
        connectionFactory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redisTemplate = new StringRedisTemplate(connectionFactory);
        redisTemplate.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        connectionFactory.destroy();
    }

    @Test
    void counterLeftWithoutExpiry_getsExpiryOnNextRequest() {
        ApiClientDto client = ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Stuck Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .rateLimitPerMin(5)
                .build();
        String key = "ratelimit:" + client.getId();

        // TODO 1: "Görevli bayıldı" durumunu kur: bu key'e "3" değerini yaz, ama zamanlayıcı KOYMA.
        //         İpucu: redisTemplate.opsForValue().set(...) iki parametre alır: key ve değer.
        redisTemplate.opsForValue().set(key, "3");


        // TODO 2: Müşteri yeni bir istek atıyor. RateLimitingService oluştur ve checkRateLimit'i çağır.
        //         İpucu: new RateLimitingService(redisTemplate) — Spring yok, nesneyi kendimiz yaratıyoruz.
        RateLimitingService rateLimitingService = new RateLimitingService(redisTemplate);
        rateLimitingService.checkRateLimit(client);


        // TODO 3: Bu key'in kalan süresini (TTL, saniye olarak) Redis'ten oku.
        //         İpucu: redisTemplate.getExpire(key) bir Long döner. -1 = "zamanlayıcı yok" demek.
        Long secondsUntilReset = redisTemplate.getExpire(key);


        // TODO 4: Kalan sürenin pozitif olduğunu doğrula (yani artık bir zamanlayıcı var).
        //         İpucu: assertThat(...).isPositive()
        assertThat(secondsUntilReset).isPositive();

    }
}
