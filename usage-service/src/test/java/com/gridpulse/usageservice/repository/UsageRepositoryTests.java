package com.gridpulse.usageservice.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import com.gridpulse.testing.JwtTestSupport;
import com.gridpulse.usageservice.model.Usage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:usage-range-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@Transactional
class UsageRepositoryTests extends JwtTestSupport {
    private static final Instant START = Instant.parse("2026-01-01T12:00:00Z");
    @Autowired UsageRepository repository;
    @Autowired Environment environment;

    @BeforeEach void isolatedReadings() {
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
        repository.saveAll(List.of(reading("RANGE-0", START.minusSeconds(1)), reading("RANGE-B", START),
                reading("RANGE-A", START), reading("RANGE-3", START.plusSeconds(60))));
    }

    @Test void absentBoundsReturnAllReadingsWithStableOrdering() {
        assertIds(null, null, "RANGE-0", "RANGE-A", "RANGE-B", "RANGE-3");
    }

    @Test void lowerBoundIsInclusive() {
        assertIds(START, null, "RANGE-A", "RANGE-B", "RANGE-3");
    }

    @Test void upperBoundIsInclusive() {
        assertIds(null, START, "RANGE-0", "RANGE-A", "RANGE-B");
    }

    @Test void bothBoundsAreInclusiveAndMeterLookupIgnoresCase() {
        assertIds(START, START, "RANGE-A", "RANGE-B");
    }

    @Test void unknownMeterReturnsNoReadings() {
        assertThat(repository.findReadings("NOT-A-METER", null, null)).isEmpty();
    }

    private void assertIds(Instant from, Instant to, String... expected) {
        assertThat(repository.findReadings("range-meter", from, to)).extracting(Usage::getId).containsExactly(expected);
    }

    private static Usage reading(String id, Instant timestamp) {
        return new Usage(id, "RANGE-METER", timestamp, 10, 1, 230, 50, 0.95);
    }
}
