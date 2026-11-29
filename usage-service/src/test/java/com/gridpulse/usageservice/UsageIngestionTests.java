package com.gridpulse.usageservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import com.gridpulse.testing.JwtTestSupport;
import com.gridpulse.usageservice.client.AlertClient;
import com.gridpulse.usageservice.client.MeterClient;
import com.gridpulse.usageservice.repository.UsageRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.datasource.url=jdbc:h2:mem:usage-ingestion-test;DB_CLOSE_DELAY=-1",
                "debug=false", "logging.level.root=WARN"})
class UsageIngestionTests extends JwtTestSupport {
    static final String ID = "PHASE2-HTTP-1";
    static final String BODY = """
            {"id":"PHASE2-HTTP-1","meterId":"mtr-1001","timestamp":"2026-01-01T12:00:00Z",
             "powerKw":120,"energyKwh":12.5,"voltage":230,"frequency":50,"powerFactor":0.95}
            """;
    @LocalServerPort int port;
    @Autowired UsageRepository repository;
    @Autowired Environment environment;
    @MockitoBean MeterClient meters;
    @MockitoBean AlertClient alerts;

    @BeforeEach void setup() {
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
        when(meters.requireMeterId(anyString())).thenReturn("MTR-1001");
        when(meters.verifyMeterExists(anyString())).thenReturn(true);
        when(alerts.evaluate(anyString())).thenReturn(List.of());
    }

    @AfterEach void cleanupFixtures() {
        repository.deleteAll(repository.findAll().stream().filter(row -> row.getId().startsWith("PHASE2-HTTP")).toList());
    }

    @Test void storesRealInputBeforeCallingAlertAndSupportsReads() throws Exception {
        when(alerts.evaluate(ID)).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(repository.findById(ID)).isPresent();
            return List.of("ALT-HTTP");
        });
        var response = send(port, "POST", "/usage", token("ADMIN"), BODY);
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(JsonPath.<String>read(response.body(), "$.alertEvaluation")).isEqualTo("COMPLETED");
        assertThat(JsonPath.<List<String>>read(response.body(), "$.alertIds")).containsExactly("ALT-HTTP");
        assertThat(JsonPath.<String>read(response.body(), "$.reading.meterId")).isEqualTo("MTR-1001");
        assertThat(repository.findById(ID).orElseThrow().getEnergyKwh()).isEqualTo(12.5);
        assertThat(send(port, "GET", "/usage/" + ID, token("USER"), null).statusCode()).isEqualTo(200);
    }

    @Test void duplicateIdIsIdempotentAndConflictingPayloadCannotOverwrite() throws Exception {
        assertThat(send(port, "POST", "/usage", token("ADMIN"), BODY).statusCode()).isEqualTo(201);
        var replay = send(port, "POST", "/usage", token("ADMIN"), BODY);
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(replay.body(), "$.replayed")).isTrue();
        String conflict = JsonPath.parse(BODY).set("$.powerKw", 999).jsonString();
        assertThat(send(port, "POST", "/usage", token("ADMIN"), conflict).statusCode()).isEqualTo(409);
        assertThat(repository.findById(ID).orElseThrow().getPowerKw()).isEqualTo(120);
    }

    @ParameterizedTest
    @MethodSource("badValues")
    void invalidReadingsReturn400BeforeAnyNetworkCall(String field, Object value) throws Exception {
        String bad = JsonPath.parse(BODY).set("$." + field, value).jsonString();
        assertThat(send(port, "POST", "/usage", token("ADMIN"), bad).statusCode()).isEqualTo(400);
        assertThat(repository.existsById(ID)).isFalse();
        verifyNoInteractions(meters, alerts);
    }

    static Stream<Arguments> badValues() {
        return Stream.of(Arguments.of("id", null), Arguments.of("id", "bad/id"), Arguments.of("id", "x".repeat(129)),
                Arguments.of("meterId", " "), Arguments.of("timestamp", null), Arguments.of("timestamp", "invalid-time"),
                Arguments.of("timestamp", "3000-01-01T12:00:00Z"),
                Arguments.of("powerKw", -1), Arguments.of("powerKw", null), Arguments.of("energyKwh", -1),
                Arguments.of("voltage", -1), Arguments.of("frequency", -1), Arguments.of("powerFactor", -0.1),
                Arguments.of("powerFactor", 1.01), Arguments.of("powerKw", 1e20));
    }

    @Test void malformedOrMissingBodyReturns400() throws Exception {
        assertThat(send(port, "POST", "/usage", token("ADMIN"), "{").statusCode()).isEqualTo(400);
        assertThat(send(port, "POST", "/usage", token("ADMIN"), null).statusCode()).isEqualTo(400);
    }

    @Test void meterFailuresDoNotSaveReading() throws Exception {
        when(meters.requireMeterId(anyString())).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThat(send(port, "POST", "/usage", token("ADMIN"), BODY).statusCode()).isEqualTo(404);
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)).when(meters).requireMeterId(anyString());
        assertThat(send(port, "POST", "/usage", token("ADMIN"), BODY).statusCode()).isEqualTo(503);
        assertThat(repository.existsById(ID)).isFalse();
        verifyNoInteractions(alerts);
    }

    @Test void alertOutageReturns202AndRetryDoesNotDuplicateUsage() throws Exception {
        when(alerts.evaluate(anyString())).thenThrow(new ResourceAccessException("Isolated outage"));
        var response = send(port, "POST", "/usage", token("ADMIN"), BODY);
        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(JsonPath.<String>read(response.body(), "$.alertEvaluation")).isEqualTo("PENDING");
        assertThat(repository.findById(ID)).isPresent();
        doReturn(List.of("ALT-HTTP")).when(alerts).evaluate(anyString());
        assertThat(send(port, "POST", "/usage/" + ID + "/evaluate", token("ADMIN"), null).statusCode()).isEqualTo(200);
        assertThat(repository.findAll().stream().filter(row -> row.getId().equals(ID)).count()).isEqualTo(1);
    }

    @Test void userRemainsReadOnlyAndAnonymousRemainsUnauthorized() throws Exception {
        assertThat(send(port, "POST", "/usage", token("USER"), BODY).statusCode()).isEqualTo(403);
        assertThat(send(port, "POST", "/usage/" + ID + "/evaluate", token("USER"), null).statusCode()).isEqualTo(403);
        assertThat(send(port, "POST", "/usage", null, BODY).statusCode()).isEqualTo(401);
        assertThat(repository.existsById(ID)).isFalse();
    }

    @Test void reportsAndSummariesUseTheRequestedStoredWindow() throws Exception {
        send(port, "POST", "/usage", token("ADMIN"), BODY);
        String next = JsonPath.parse(BODY).set("$.id", "PHASE2-HTTP-2")
                .set("$.timestamp", "2026-01-01T12:05:00Z").set("$.powerKw", 80).set("$.energyKwh", 2.5).jsonString();
        assertThat(send(port, "POST", "/usage", token("ADMIN"), next).statusCode()).isEqualTo(201);
        String range = "?from=2026-01-01T12:00:00Z&to=2026-01-01T12:05:00Z";
        var report = send(port, "GET", "/usage/meter/MTR-1001/report" + range, token("USER"), null);
        assertThat(report.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(report.body(), "$.summary.readingCount").intValue()).isEqualTo(2);
        assertThat(JsonPath.<Number>read(report.body(), "$.summary.totalEnergy").doubleValue()).isEqualTo(15);
        assertThat(JsonPath.<Number>read(report.body(), "$.summary.averagePower").doubleValue()).isEqualTo(100);
        assertThat(JsonPath.<List<?>>read(report.body(), "$.readings")).hasSize(2);
        var summary = send(port, "GET", "/usage/meter/MTR-1001/summary" + range, token("USER"), null);
        assertThat(JsonPath.<Number>read(summary.body(), "$.readingCount").intValue()).isEqualTo(2);
        assertThat(send(port, "GET", "/usage/meter/MTR-1001/report?from=bad", token("USER"), null).statusCode()).isEqualTo(400);
        assertThat(send(port, "GET", "/usage/meter/MTR-1001/report?from=2026-02-01T00:00:00Z&to=2026-01-01T00:00:00Z",
                token("USER"), null).statusCode()).isEqualTo(400);
    }

    @Test void unknownReadingAndRetryReturn404() throws Exception {
        assertThat(send(port, "GET", "/usage/PHASE2-NOT-FOUND", token("USER"), null).statusCode()).isEqualTo(404);
        assertThat(send(port, "POST", "/usage/PHASE2-NOT-FOUND/evaluate", token("ADMIN"), null).statusCode()).isEqualTo(404);
    }

    @Test void concurrentConflictingIdsCannotOverwriteEachOther() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            String other = JsonPath.parse(BODY).set("$.powerKw", 121).jsonString();
            var first = pool.submit(() -> send(port, "POST", "/usage", token("ADMIN"), BODY));
            var second = pool.submit(() -> send(port, "POST", "/usage", token("ADMIN"), other));
            int firstStatus = first.get().statusCode();
            int secondStatus = second.get().statusCode();
            assertThat(List.of(firstStatus, secondStatus)).containsExactlyInAnyOrder(201, 409);
            assertThat(repository.findById(ID).orElseThrow().getPowerKw()).isEqualTo(firstStatus == 201 ? 120 : 121);
        } finally { pool.shutdownNow(); }
    }
}

