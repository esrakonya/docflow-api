package io.docflow.api.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every page is styled by one stylesheet, /css/app.css, served by the application itself.
 * Pages used to carry their own CSS, and the admin pages loaded Bootstrap from a CDN, so the
 * two halves of the product looked different and the admin pages broke without internet.
 */
class SharedStylesheetTest {

    private static final Pattern EXTERNAL_ASSET = Pattern.compile("(?:href|src)=\"(?:https?:)?//");

    @Test
    @DisplayName("No template has its own <style> block")
    void noInlineStyleBlocks() throws IOException {
        assertThat(templatesContaining(Pattern.compile("<style"))).isEmpty();
    }

    @Test
    @DisplayName("No template loads a stylesheet or script from another site")
    void noExternalAssets() throws IOException {
        assertThat(templatesContaining(EXTERNAL_ASSET)).isEmpty();
    }

    @Test
    @DisplayName("Every page uses the shared <head>, which links /css/app.css")
    void everyPageUsesTheSharedHead() throws IOException {
        List<String> withoutSharedHead = new ArrayList<>();
        for (Resource template : templates()) {
            String html = template.getContentAsString(StandardCharsets.UTF_8);
            boolean isFragmentFile = template.getURL().getPath().contains("/templates/fragments/");
            if (isFragmentFile) {
                assertThat(html).contains("@{/css/app.css}");
            } else if (!html.contains("~{fragments/layout :: head(")) {
                withoutSharedHead.add(template.getFilename());
            }
        }
        assertThat(withoutSharedHead).isEmpty();
    }

    private static List<String> templatesContaining(Pattern pattern) throws IOException {
        List<String> hits = new ArrayList<>();
        for (Resource template : templates()) {
            if (pattern.matcher(template.getContentAsString(StandardCharsets.UTF_8)).find()) {
                hits.add(template.getFilename());
            }
        }
        return hits;
    }

    private static Resource[] templates() throws IOException {
        Resource[] templates = new PathMatchingResourcePatternResolver().getResources("classpath:templates/**/*.html");
        assertThat(templates).isNotEmpty();
        return templates;
    }
}
