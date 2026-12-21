package io.docflow.api.infrastructure.exception;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Mistakes in the request are the client's fault and must return 4xx, not 500.
class ClientErrorStatusIntegrationTest extends BaseIntegrationTest {

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                        .header("Authorization", "Bearer " + seededAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vendorName\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void wrongContentType_returns415() throws Exception {
        mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                        .header("Authorization", "Bearer " + seededAdminToken())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void invalidUuidInPath_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/documents/not-a-uuid/correction")
                        .header("Authorization", "Bearer " + seededAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    // A wrong HTTP method is the client's mistake, not an unexpected server error.
    @Test
    void wrongHttpMethod_returns405WithAllowedMethods() throws Exception {
        mockMvc.perform(get("/api/v1/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(header().string("Allow", "POST"));
    }

    @Test
    void missingRequiredQueryParameter_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/admin/clients/" + UUID.randomUUID() + "/status")
                        .header("Authorization", "Bearer " + seededAdminToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MISSING_PARAMETER"))
                .andExpect(jsonPath("$.message").value("Required parameter 'status' is missing."));
    }
}
