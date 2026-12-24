package io.docflow.api.web;

import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * How the HTML pages print a time. Pages use it as {@code @displayTimes} through the
 * {@code localTime} fragment in fragments/layout.html.
 *
 * <p>The server writes every time in UTC and says so, like the JSON API does, so the page
 * never shows the server's own time zone. {@code /js/local-times.js} then rewrites it in the
 * reader's time zone; without JavaScript the UTC text stays.
 */
@Component("displayTimes")
public class DisplayTimes {

    // English month names, so the pages read the same whatever language the server is set to.
    private final DateTimeFormatter utcText =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm 'UTC'", Locale.ENGLISH);

    /** Readable UTC text, for example {@code 24 Dec 2026, 09:00 UTC}. */
    public String utc(OffsetDateTime time) {
        if (time == null) {
            return "—";
        }
        return time.withOffsetSameInstant(ZoneOffset.UTC).format(utcText);
    }

    /** The exact moment for the script, for example {@code 2026-12-24T09:00:00Z}; null leaves the attribute out. */
    public String iso(OffsetDateTime time) {
        if (time == null) {
            return null;
        }
        // Whole seconds: the date format every browser must read allows at most milliseconds.
        return time.toInstant().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
