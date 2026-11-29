package com.gridpulse.alertservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import com.gridpulse.testing.JwtTestSupport;
import com.gridpulse.alertservice.client.UsageClient;
import com.gridpulse.alertservice.model.StoredUsageReading;
import com.gridpulse.alertservice.model.AlertStatus;
import com.gridpulse.alertservice.repository.AlertRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.datasource.url=jdbc:h2:mem:alert-evaluation-test;DB_CLOSE_DELAY=-1",
                "debug=false", "logging.level.root=WARN"})
class AlertEvaluationTests extends JwtTestSupport {
    static final String ID = "PHASE2-EVALUATION";
    static final String BODY = "{\"readingId\":\"PHASE2-EVALUATION\"}";
    @LocalServerPort int port;
    @Autowired AlertRepository repository;
    @Autowired Environment environment;
    @MockitoBean UsageClient usage;

    StoredUsageReading reading(double power) {
        return new StoredUsageReading(ID, "MTR-1001", Instant.parse("2026-01-01T12:00:00Z"), power, 10, 230, 50, 0.95);
    }

    @BeforeEach void setup() {
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
        when(usage.getReading(anyString())).thenReturn(reading(120));
    }

    @AfterEach void cleanupFixtures() { repository.deleteAll(repository.findByReadingId(ID)); }

    @Test void evaluatesOnlyTheStoredReadingAndPersistsMeasuredAlert() throws Exception {
        var response = send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY);
        assertThat(response.statusCode()).isEqualTo(200);
        var alerts = repository.findByReadingId(ID);
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).getCurrentValue()).isEqualTo(120);
        assertThat(alerts.get(0).getThreshold()).isEqualTo(100);
        assertThat(alerts.get(0).getTimestamp()).isEqualTo(reading(120).timestamp());
        verify(usage).getReading(ID);
        var retrieved = send(port, "GET", "/alerts/reading/" + ID, token("USER"), null);
        assertThat(retrieved.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<List<?>>read(retrieved.body(), "$")).hasSize(1);
    }

    @Test void normalReadingCreatesNoAlert() throws Exception {
        when(usage.getReading(anyString())).thenReturn(reading(20));
        assertThat(send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY).statusCode()).isEqualTo(200);
        assertThat(repository.findByReadingId(ID)).isEmpty();
    }

    @Test void repeatedEvaluationKeepsOneAlertAndPreservesResolvedState() throws Exception {
        send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY);
        String alertId = repository.findByReadingId(ID).get(0).getId();
        assertThat(send(port, "POST", "/alerts/" + alertId + "/resolve", token("ADMIN"), null).statusCode()).isEqualTo(200);
        assertThat(send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY).statusCode()).isEqualTo(200);
        assertThat(repository.findByReadingId(ID)).hasSize(1);
        assertThat(repository.findById(alertId).orElseThrow().getStatus()).isEqualTo(AlertStatus.RESOLVED);
    }

    @Test void userCannotEvaluateAndAnonymousCannotReadAlerts() throws Exception {
        assertThat(send(port, "POST", "/alerts/evaluate", token("USER"), BODY).statusCode()).isEqualTo(403);
        assertThat(send(port, "GET", "/alerts/reading/" + ID, null, null).statusCode()).isEqualTo(401);
        verifyNoInteractions(usage);
    }

    @Test void missingReadingAndDependencyOutageDoNotCreateAlerts() throws Exception {
        when(usage.getReading(anyString())).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThat(send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY).statusCode()).isEqualTo(404);
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)).when(usage).getReading(anyString());
        assertThat(send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY).statusCode()).isEqualTo(503);
        assertThat(repository.findByReadingId(ID)).isEmpty();
    }

    @Test void invalidEvaluationBodyIs400() throws Exception {
        assertThat(send(port, "POST", "/alerts/evaluate", token("ADMIN"), "{}").statusCode()).isEqualTo(400);
        assertThat(send(port, "POST", "/alerts/evaluate", token("ADMIN"), "{\"readingId\":\"bad/id\"}").statusCode()).isEqualTo(400);
        verifyNoInteractions(usage);
    }

    @Test void unavailableEvidenceDoesNotFabricatePowerReadings() throws Exception {
        when(usage.getUsageSummary("MTR-1002")).thenReturn(java.util.Optional.empty());
        assertThat(send(port, "GET", "/alerts/ALT-1001/evidence", token("USER"), null).statusCode()).isEqualTo(404);
    }

    @Test void concurrentEvaluationDoesNotCreateDuplicateAlerts() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY));
            var second = pool.submit(() -> send(port, "POST", "/alerts/evaluate", token("ADMIN"), BODY));
            assertThat(first.get().statusCode()).isEqualTo(200);
            assertThat(second.get().statusCode()).isEqualTo(200);
            assertThat(repository.findByReadingId(ID)).hasSize(1);
        } finally { pool.shutdownNow(); }
    }
}

