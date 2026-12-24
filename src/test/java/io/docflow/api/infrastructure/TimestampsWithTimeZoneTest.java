package io.docflow.api.infrastructure;

import io.docflow.api.BaseIntegrationTest;
import jakarta.persistence.Entity;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every stored time is a moment (timestamptz / OffsetDateTime), never a clock reading
 * in the server's time zone, so moving the server to another zone changes nothing.
 */
class TimestampsWithTimeZoneTest extends BaseIntegrationTest {

    private static final String CHECK_SCHEMA = "tz_migration_check";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("No table column stores a time without its time zone")
    void everyTimestampColumnHasATimeZone() {
        List<String> columns = jdbcTemplate.queryForList("""
                SELECT table_name || '.' || column_name
                FROM information_schema.columns
                WHERE table_schema = 'public' AND data_type = 'timestamp without time zone'
                  -- Flyway's own bookkeeping table, not part of the app's data.
                  AND table_name <> 'flyway_schema_history'
                ORDER BY 1
                """, String.class);

        assertThat(columns).isEmpty();
    }

    @Test
    @DisplayName("No entity keeps a time as LocalDateTime, which has no time zone")
    void noEntityUsesLocalDateTime() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));

        List<String> entities = new ArrayList<>();
        List<String> localDateTimeFields = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents("io.docflow.api")) {
            Class<?> entity = Class.forName(definition.getBeanClassName());
            entities.add(entity.getSimpleName());
            for (Field field : entity.getDeclaredFields()) {
                if (field.getType() == LocalDateTime.class) {
                    localDateTimeFields.add(entity.getSimpleName() + "." + field.getName());
                }
            }
        }

        // The scan really finds the entities, so an empty result means something.
        assertThat(entities).contains("OutboxMessage", "ExtractedData", "AdminUser", "ProcessedStripeEvent");
        assertThat(localDateTimeFields).isEmpty();
    }

    @Test
    @DisplayName("A row written before the change keeps its moment: it is read in the zone the server wrote it in")
    void oldRowsKeepTheirMoment() {
        // The app's database connection uses the server's time zone, and so does Flyway,
        // which runs on that connection. Here the server is in Tokyo (UTC+9).
        String tokyo = "SET TIME ZONE 'Asia/Tokyo'";
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + CHECK_SCHEMA + " CASCADE");
        try {
            flyway(tokyo).target("19").load().migrate();

            // What the old code wrote at 09:00 UTC: Tokyo's clock reading, 18:00, with no zone.
            jdbcTemplate.execute("INSERT INTO " + CHECK_SCHEMA + ".outbox_messages (id, topic, payload, created_at) "
                    + "VALUES (gen_random_uuid(), 'check', '{}', '2026-12-24 18:00:00')");

            flyway(tokyo).load().migrate();

            String type = jdbcTemplate.queryForObject("""
                    SELECT data_type FROM information_schema.columns
                    WHERE table_schema = ? AND table_name = 'outbox_messages' AND column_name = 'created_at'
                    """, String.class, CHECK_SCHEMA);
            String utc = jdbcTemplate.queryForObject("SELECT to_char(created_at AT TIME ZONE 'UTC', "
                    + "'YYYY-MM-DD HH24:MI') FROM " + CHECK_SCHEMA + ".outbox_messages", String.class);

            assertThat(type).isEqualTo("timestamp with time zone");
            assertThat(utc).isEqualTo("2026-12-24 09:00");
        } finally {
            jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + CHECK_SCHEMA + " CASCADE");
        }
    }

    private org.flywaydb.core.api.configuration.FluentConfiguration flyway(String initSql) {
        return Flyway.configure()
                .dataSource(dataSource)
                .schemas(CHECK_SCHEMA)
                .locations("classpath:db/migration")
                .initSql(initSql);
    }
}
