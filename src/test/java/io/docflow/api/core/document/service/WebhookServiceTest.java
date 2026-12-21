package io.docflow.api.core.document.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.infrastructure.exception.InvalidRequestException;
import io.docflow.api.infrastructure.exception.WebhookDeliveryException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.InjectMocks;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/**
 * Advanced security and delivery tests for Webhooks.
 * Covers HMAC signature generation, SSRF protection via DNS Pinning,
 * network isolation, and end-to-end TLS handshake verification using WireMock.
 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
public class WebhookServiceTest {

    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks @Spy private WebhookService webhookService;
    @RegisterExtension
    static WireMockExtension wm = WireMockExtension.newInstance()
            .options(wireMockConfig()
                    .httpDisabled(true)
                    .dynamicHttpsPort()
                    .keystorePath("src/test/resources/wiremock-keystore.jks")
                    .keystorePassword("password")
                    .keyManagerPassword("password"))
            .build();

    // The pom's surefire argLine already sets these for every test class in the JVM.
    // They are set here too so the class also works when run from an IDE without that
    // argLine. Whatever was there before is put back afterwards: clearing the properties
    // would remove the pom's settings for every test class that runs after this one.
    private static final List<String> SSL_PROPERTIES = List.of(
            "javax.net.ssl.trustStore", "javax.net.ssl.trustStorePassword", "javax.net.ssl.trustStoreType");
    private static final Map<String, String> previousSslProperties = new HashMap<>();

    @BeforeAll
    static void setupSslTrust() {
        SSL_PROPERTIES.forEach(name -> previousSslProperties.put(name, System.getProperty(name)));

        Path trustStoreFile = Paths.get("src/test/resources/wiremock-keystore.jks");
        System.setProperty("javax.net.ssl.trustStore", trustStoreFile.toAbsolutePath().toString());
        System.setProperty("javax.net.ssl.trustStorePassword", "password");
        System.setProperty("javax.net.ssl.trustStoreType", "JKS");
    }

    @AfterAll
    static void restoreSslTrust() {
        previousSslProperties.forEach((name, value) -> {
            if (value == null) {
                System.clearProperty(name);
            } else {
                System.setProperty(name, value);
            }
        });
    }


    @Test
    @DisplayName("HAPPY PATH: Real DNS Pinning + Real TLS Handshake (System-Level Trust)")
    void shouldDeliverWebhookSuccessfullyWithRealTls() throws Exception {
        String host = "trusted-webhook.com";
        String secureUrl = "https://" + host + ":" + wm.getHttpsPort() + "/callback";
        DocumentWebhookEvent event = new DocumentWebhookEvent(UUID.randomUUID(), DocumentStatus.PROCESSED, null, List.of());

        wm.stubFor(post(urlEqualTo("/callback")).willReturn(aResponse().withStatus(200)));

        InetAddress realLocalhost = InetAddress.getByName("127.0.0.1");

        try (MockedStatic<InetAddress> mockedInet = mockStatic(InetAddress.class)) {
            mockedInet.when(() -> InetAddress.getAllByName(host))
                    .thenReturn(new InetAddress[]{realLocalhost});

            doReturn(false).when(webhookService).isBlockedAddress(any());

            assertDoesNotThrow(() ->
                    webhookService.sendCallback(secureUrl, "secret-key", event)
            );

            wm.verify(postRequestedFor(urlEqualTo("/callback"))
                    .withHeader("X-DocFlow-Signature", matching(".+")));

            // The README tells clients how to verify the signature: hex-encoded HMAC-SHA256 of
            // the raw request body, keyed with the webhookSecret. Computed here independently.
            LoggedRequest received = wm.findAll(postRequestedFor(urlEqualTo("/callback"))).getFirst();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec("secret-key".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = HexFormat.of().formatHex(mac.doFinal(received.getBody()));
            assertEquals(expected, received.getHeader("X-DocFlow-Signature"));
        }
    }

    @Test
    @DisplayName("Error Handling: Connection failure to closed port (Network Isolation)")
    void shouldThrowExceptionOnConnectionFailure() throws Exception {
        String unreachableUrl = "https://trusted-host.com:1/webhook";
        DocumentWebhookEvent event = new DocumentWebhookEvent(UUID.randomUUID(), DocumentStatus.PROCESSED, null, List.of());
        InetAddress localIp = InetAddress.getByName("127.0.0.1");

        try (MockedStatic<InetAddress> mockedInet = mockStatic(InetAddress.class)) {
            mockedInet.when(() -> InetAddress.getAllByName("trusted-host.com"))
                    .thenReturn(new InetAddress[]{localIp});

            assertThrows(WebhookDeliveryException.class, () ->
                    webhookService.sendCallback(unreachableUrl, "secret", event));
        }
    }

    @Test
    @DisplayName("SSRF Protection: Detection and blocking of forbidden IP (Localhost)")
    void shouldBlockUnsafeIp() throws Exception {
        String host = "malicious-host.com";
        String url = "http://" + host + "/hack";
        DocumentWebhookEvent event = new DocumentWebhookEvent(UUID.randomUUID(), DocumentStatus.PROCESSED, null, List.of());
        InetAddress localIp = InetAddress.getByName("127.0.0.1");

        try (MockedStatic<InetAddress> mockedInet = mockStatic(InetAddress.class)) {
            mockedInet.when(() -> InetAddress.getAllByName(host))
                    .thenReturn(new InetAddress[]{localIp});

            assertThrows(RuntimeException.class, () ->
                    webhookService.sendCallback(url, "secret", event));
        }
    }

    @Test
    void publicIpCallbackUrlIsAccepted() {

        assertDoesNotThrow(() -> webhookService.validateCallbackUrl("https://203.0.113.10/hook"));
    }

    @Test
    void nonHttpCallbackUrlIsRejected() {

        assertThrows(InvalidRequestException.class,
                () -> webhookService.validateCallbackUrl("ftp://203.0.113.10/file"));
    }

    @Test
    void unresolvableCallbackHostIsNotLoggedAsError(CapturedOutput output) {
        try (MockedStatic<InetAddress> mockedInet = mockStatic(InetAddress.class)) {
            mockedInet.when(() -> InetAddress.getAllByName("no-such-host.invalid"))
                    .thenThrow(new UnknownHostException("no-such-host.invalid"));

            assertThrows(InvalidRequestException.class,
                    () -> webhookService.validateCallbackUrl("https://no-such-host.invalid/hook"));
        }

        assertThat(output).containsPattern("WARN.*DNS Resolution failed for host: no-such-host.invalid");
        assertThat(output).doesNotContainPattern("ERROR.*DNS Resolution failed");
    }
}
