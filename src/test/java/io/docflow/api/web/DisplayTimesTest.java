package io.docflow.api.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class DisplayTimesTest {

    private final DisplayTimes times = new DisplayTimes();

    // 12:00 in Istanbul (UTC+3) is 09:00 UTC.
    private final OffsetDateTime noonInIstanbul =
            OffsetDateTime.of(2026, 12, 24, 12, 0, 0, 0, ZoneOffset.ofHours(3));

    @Test
    @DisplayName("The page text is in UTC and says so, whatever offset the value came with")
    void textIsUtcWithALabel() {
        assertThat(times.utc(noonInIstanbul)).isEqualTo("24 Dec 2026, 09:00 UTC");
    }

    @Test
    @DisplayName("The machine-readable value is ISO-8601 UTC ending in Z, so every browser can read it")
    void isoIsUtcWithZ() {
        assertThat(times.iso(noonInIstanbul)).isEqualTo("2026-12-24T09:00:00Z");
    }

    @Test
    @DisplayName("Fractions of a second are dropped, as browsers only read up to milliseconds")
    void isoDropsFractionsOfASecond() {
        OffsetDateTime withNanos = OffsetDateTime.of(2026, 12, 24, 9, 0, 5, 123_456_789, ZoneOffset.UTC);

        assertThat(times.iso(withNanos)).isEqualTo("2026-12-24T09:00:05Z");
    }

    @Test
    @DisplayName("Month names are English whatever the server's language is")
    void monthNamesAreEnglish() {
        Locale before = Locale.getDefault();
        try {
            // In Turkish, December is "Ara".
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            // A new instance, so nothing it builds can come from before the language changed.
            assertThat(new DisplayTimes().utc(noonInIstanbul)).isEqualTo("24 Dec 2026, 09:00 UTC");
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    @DisplayName("A missing time shows a dash and has no machine-readable value")
    void missingTime() {
        assertThat(times.utc(null)).isEqualTo("—");
        assertThat(times.iso(null)).isNull();
    }
}
