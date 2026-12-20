package io.docflow.api.web.admin;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Swagger UI opens with the admin browser session, and offers both ways to authorize
// "Try it out" requests: an API key for client endpoints, a JWT for admin endpoints.
class SwaggerBrowserAccessTest extends BaseIntegrationTest {


    @Test
    void apiDocsWithoutLogin_redirectsToLoginPage() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/admin/login"));
    }

    @Test
    void apiDocsWithAdminSession_offersBothAuthMethods() throws Exception {
        mockMvc.perform(get("/v3/api-docs")
                .with(seededAdminSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.ApiKeyAuth").exists())
                .andExpect(jsonPath("$.components.securitySchemes.BearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/admin/clients'].post.security[0].BearerAuth").exists());
    }
}
