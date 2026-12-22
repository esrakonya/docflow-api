package io.docflow.api.web;

import io.docflow.api.config.OpenApiConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every page a buyer or their users see calls the product by one name, "DocFlow API".
 * Older pages said "DocFlow AI", "Docflow" or "docFlow".
 */
class ProductNameTest {

    private static final String PRODUCT_NAME = "DocFlow API";
    // The word "docflow" in any case, with the word after it. Identifiers such as "docflow-api"
    // or "X-DocFlow-Signature" are not the name and do not match.
    private static final Pattern NAME = Pattern.compile("(?i)(?<![\\w-])docflow(?![\\w-])( \\w+)?");

    @Test
    @DisplayName("Page templates use the product name \"DocFlow API\" and no other spelling")
    void templatesUseOneProductName() throws IOException {
        Resource[] templates = new PathMatchingResourcePatternResolver().getResources("classpath:templates/**/*.html");
        assertThat(templates).isNotEmpty();

        List<String> offenders = new ArrayList<>();
        for (Resource template : templates) {
            String html = template.getContentAsString(StandardCharsets.UTF_8);
            Matcher matcher = NAME.matcher(html);
            while (matcher.find()) {
                if (!matcher.group().equals(PRODUCT_NAME)) {
                    offenders.add(template.getFilename() + ": " + matcher.group());
                }
            }
        }
        assertThat(offenders).isEmpty();
    }

    @Test
    @DisplayName("Swagger UI shows the product name as the API title")
    void openApiTitleIsTheProductName() {
        assertThat(new OpenApiConfig().customOpenAPI().getInfo().getTitle()).isEqualTo(PRODUCT_NAME);
    }
}
