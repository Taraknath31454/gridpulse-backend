package com.gridpulse.alertservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.time.Instant;
import com.gridpulse.testing.JwtTestSupport;
import com.gridpulse.alertservice.repository.AlertRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:alert-legacy-schema-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=update", "debug=false", "logging.level.root=WARN"})
class AlertLegacySchemaTests extends JwtTestSupport {
    static {
        // This is an isolated synthetic copy of the old table shape, without reading_id.
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:alert-legacy-schema-test;DB_CLOSE_DELAY=-1", "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("create table alerts (id varchar(255) primary key, meter_id varchar(255), "
                    + "type varchar(255), severity varchar(255), description varchar(255), status varchar(255), "
                    + "timestamp timestamp(6) with time zone, threshold float(53), current_value float(53), recommended_action varchar(255))");
            statement.execute("insert into alerts values ('ALT-LEGACY-FIXTURE','MTR-1001','OVERLOAD_WARNING',"
                    + "'HIGH','Preserve legacy fixture','RESOLVED',TIMESTAMP WITH TIME ZONE '2026-01-01 12:00:00+00:00',"
                    + "100,120,'Keep existing state')");
        } catch (java.sql.SQLException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    @Autowired AlertRepository repository;

    @Test void addingReadingProvenancePreservesExistingRowsAndState() {
        var alert = repository.findById("ALT-LEGACY-FIXTURE").orElseThrow();
        assertThat(repository.count()).isEqualTo(1);
        assertThat(alert.getReadingId()).isNull();
        assertThat(alert.getDescription()).isEqualTo("Preserve legacy fixture");
        assertThat(alert.getStatus().name()).isEqualTo("RESOLVED");
        assertThat(alert.getTimestamp()).isEqualTo(Instant.parse("2026-01-01T12:00:00Z"));
        assertThat(alert.getThreshold()).isEqualTo(100);
        assertThat(alert.getCurrentValue()).isEqualTo(120);
    }
}
