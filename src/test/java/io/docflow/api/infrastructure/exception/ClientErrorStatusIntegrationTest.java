package io.docflow.api.infrastructure.exception;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.infrastructure.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Mistakes in the request are the client's fault and must return 4xx, not 500.
class ClientErrorStatusIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private JwtService jwtService;

    @Value("${app.admin.username}")
    private String adminUsername;

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                        .header("Authorization", "Bearer " + jwtService.generateToken(adminUsername))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vendorName\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void wrongContentType_returns415() throws Exception {
        mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                        .header("Authorization", "Bearer " + jwtService.generateToken(adminUsername))
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void invalidUuidInPath_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/documents/not-a-uuid/correction")
                        .header("Authorization", "Bearer " + jwtService.generateToken(adminUsername))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }
}
