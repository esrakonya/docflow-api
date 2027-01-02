package io.docflow.api.web;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The headings use Source Serif 4, served by the application itself, so the pages look the same
 * on every computer and nothing is loaded from another site. The font is under the SIL Open Font
 * License, which asks for the license to travel with the font.
 */
class BundledFontTest extends BaseIntegrationTest {

    private static final Path STATIC = Path.of("src/main/resources/static");
    // Relative to /css/app.css, so the fonts are found under any context path.
    private static final Pattern FONT_URL = Pattern.compile("url\\(\"?\\.\\./(fonts/[^\")]+)\"?\\)");

    @Test
    @DisplayName("Every font the stylesheet names is in the application and is served without logging in")
    void everyFontInTheStylesheetIsServed() throws Exception {
        List<String> fonts = FONT_URL.matcher(Files.readString(STATIC.resolve("css/app.css")))
                .results().map(m -> m.group(1)).toList();
        assertThat(fonts).isNotEmpty();

        for (String font : fonts) {
            assertThat(STATIC.resolve(font)).isRegularFile();
            mockMvc.perform(get("/" + font))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith("font/woff2"));
        }
    }

    @Test
    @DisplayName("The font's license ships next to the font")
    void fontLicenseShipsWithTheFont() throws IOException {
        String license = Files.readString(STATIC.resolve("fonts/OFL.txt"));
        assertThat(license)
                .contains("Source Serif 4")
                .contains("SIL OPEN FONT LICENSE Version 1.1");
    }

    @Test
    @DisplayName("The third-party list names the font and its license")
    void thirdPartyNoticesNameTheFont() throws IOException {
        assertThat(Files.readString(Path.of("THIRD-PARTY-NOTICES.txt")))
                .contains("Source Serif 4")
                .contains("SIL Open Font License 1.1");
    }
}
