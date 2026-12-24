package io.docflow.api.docs;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.infrastructure.util.FileValidator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringBootVersion;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/marketplace/listing.md is the text pasted into the marketplace's item page. A buyer
 * decides on it, so every figure in it must be what the code does. When a limit changes in
 * the code, this test fails until the listing says the same.
 */
class MarketplaceListingTest extends BaseIntegrationTest {

    private static final Path LISTING = Path.of("docs/marketplace/listing.md");
    // A row of the plan table: | FREE | 100 | 5 | 60 |
    private static final Pattern PLAN_ROW = Pattern.compile("(?m)^\\| ([A-Z]+) \\| ([\\d,]+) \\| ([\\d,]+) \\| ([\\d,]+) \\|$");
    private static final Map<String, String> FILE_TYPE_NAMES = Map.of(
            "application/pdf", "PDF",
            "image/png", "PNG",
            "image/jpeg", "JPEG");

    private static String listing;

    @Value("${spring.servlet.multipart.max-file-size}") private DataSize maxFileSize;
    @Value("${spring.servlet.multipart.max-request-size}") private DataSize maxRequestSize;

    @BeforeAll
    static void readListing() throws IOException {
        listing = Files.readString(LISTING);
    }

    @Test
    @DisplayName("The plan table lists every plan with its real monthly quota and per-minute limit")
    void planTableMatchesThePlans() {
        // The plans the product ships with, as the migrations create them. Other tests add
        // their own plans to the shared database; those are not part of the product.
        Set<String> expected = Stream.of(PlanTier.FREE, PlanTier.PRO, PlanTier.ENTERPRISE)
                .map(name -> planRepository.findByName(name).orElseThrow())
                .map(p -> row(p.getName(), p.getMonthlyQuota(), p.getRateLimitPerMin(), p.getApiRateLimitPerMin()))
                .collect(Collectors.toSet());

        List<String> listed = new ArrayList<>();
        Matcher matcher = PLAN_ROW.matcher(listing);
        while (matcher.find()) {
            listed.add(matcher.group());
        }

        assertThat(listed).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    @DisplayName("The file types and size limits are the ones uploads are checked against")
    void fileLimitsMatchTheUploadChecks() {
        Set<String> expectedTypes = FileValidator.ALLOWED_TYPES.stream()
                .map(FILE_TYPE_NAMES::get)
                .collect(Collectors.toSet());
        assertThat(expectedTypes).doesNotContainNull();

        Matcher line = Pattern.compile("(?m)^- File types: (.+)$").matcher(listing);
        assertThat(line.find()).as("listing has a '- File types:' line").isTrue();
        Set<String> listedTypes = Arrays.stream(line.group(1).split(",\\s*"))
                .map(String::strip)
                .collect(Collectors.toSet());
        assertThat(listedTypes).isEqualTo(expectedTypes);

        assertThat(listing)
                .contains("- Size limits: " + maxFileSize.toMegabytes() + " MB per file, "
                        + maxRequestSize.toMegabytes() + " MB per request");
    }

    @Test
    @DisplayName("The listing names the Java and Spring Boot versions the project is built with")
    void versionsMatchTheBuild() throws IOException {
        String pom = Files.readString(Path.of("pom.xml"));
        Matcher java = Pattern.compile("<java.version>(\\d+)</java.version>").matcher(pom);
        assertThat(java.find()).isTrue();

        String[] boot = SpringBootVersion.getVersion().split("\\.");
        assertThat(listing)
                .contains("Java " + java.group(1))
                .contains("Spring Boot " + boot[0] + "." + boot[1]);
    }

    @Test
    @DisplayName("Every image and file the listing links to exists in the repository")
    void localLinksExist() {
        Matcher link = Pattern.compile("\\]\\(([^)\\s]+)\\)").matcher(listing);
        List<String> missing = new ArrayList<>();
        int local = 0;
        while (link.find()) {
            String target = link.group(1);
            if (target.startsWith("http") || target.startsWith("#")) {
                continue;
            }
            local++;
            if (!Files.exists(LISTING.getParent().resolve(target).normalize())) {
                missing.add(target);
            }
        }
        assertThat(local).as("the listing shows the screenshots").isPositive();
        assertThat(missing).isEmpty();
    }

    @Test
    @DisplayName("The listing promises no live demo, because there is none")
    void noLiveDemoIsPromised() {
        assertThat(listing).doesNotContainPattern("(?i)live (demo|preview)|demo (site|url|link)");
    }

    private static String row(String plan, int quota, int uploadsPerMinute, int apiCallsPerMinute) {
        NumberFormat number = NumberFormat.getIntegerInstance(Locale.US);
        return "| " + plan + " | " + number.format(quota) + " | " + number.format(uploadsPerMinute)
                + " | " + number.format(apiCallsPerMinute) + " |";
    }
}
