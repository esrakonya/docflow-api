package io.docflow.api.docs;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * packaging/BUYER-LICENSE.txt is the LICENSE a buyer finds in the package (scripts/release.sh
 * copies it there). The same package is sold on more than one marketplace, so the file does
 * not restate the rules: it points at the marketplace license the buyer bought.
 */
class BuyerLicenseTest {

    private static final Path BUYER_LICENSE = Path.of("packaging/BUYER-LICENSE.txt");
    private static final Path PORTFOLIO_LICENSE = Path.of("LICENSE");

    private static String buyerLicense;

    @BeforeAll
    static void readLicense() throws IOException {
        buyerLicense = Files.readString(BUYER_LICENSE);
    }

    @Test
    @DisplayName("It names the copyright holder exactly as the repository's LICENSE does")
    void sameCopyrightLineAsThePortfolioLicense() throws IOException {
        String copyrightLine = Files.readAllLines(PORTFOLIO_LICENSE).getFirst();
        assertThat(copyrightLine).startsWith("Copyright (c) ");

        assertThat(buyerLicense.lines()).contains(copyrightLine);
    }

    @Test
    @DisplayName("It sends the buyer to the marketplace license they bought, which wins where the two differ")
    void pointsAtTheMarketplaceLicense() {
        assertThat(buyerLicense)
                .contains("Regular License")
                .contains("Extended License")
                .contains("the marketplace license applies");
    }

    @Test
    @DisplayName("It is not the portfolio license, which grants no right to use the software")
    void isNotThePortfolioLicense() throws IOException {
        assertThat(buyerLicense).doesNotContain("portfolio and evaluation purposes only");
        assertThat(buyerLicense).isNotEqualTo(Files.readString(PORTFOLIO_LICENSE));
    }

    @Test
    @DisplayName("It points at the third-party license list, and that file is in the package")
    void pointsAtThirdPartyNotices() {
        assertThat(buyerLicense).contains("THIRD-PARTY-NOTICES.txt");
        assertThat(Path.of("THIRD-PARTY-NOTICES.txt")).isRegularFile();
    }
}
