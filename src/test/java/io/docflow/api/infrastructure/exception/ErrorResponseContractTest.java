package io.docflow.api.infrastructure.exception;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/**
 * Pins the error body promised in the README "Error Responses" section.
 * Errors are written in two places (security filters and GlobalExceptionHandler),
 * so both paths are checked.
 */
class ErrorResponseContractTest extends BaseIntegrationTest {

    private static final String ISO_UTC = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z";

    @Test
    void errorFromSecurityFilterFollowsTheDocumentedShape() throws Exception {
        assertDocumentedShape(mockMvc.perform(get("/api/v1/documents")));
    }

    @Test
    void errorFromExceptionHandlerFollowsTheDocumentedShape() throws Exception {
        assertDocumentedShape(mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ not json")));
    }

    private void assertDocumentedShape(ResultActions result) throws Exception {
        result.andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.timestamp", matchesPattern(ISO_UTC)))
                .andExpect(jsonPath("$.details").isArray());
    }
}
