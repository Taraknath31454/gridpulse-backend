package com.gridpulse.usageservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.gridpulse.usageservice.client.AlertClient;
import com.gridpulse.usageservice.client.MeterClient;
import com.gridpulse.usageservice.model.Usage;
import com.gridpulse.usageservice.model.UsageRequest;
import com.gridpulse.usageservice.repository.UsageRepository;
import com.gridpulse.usageservice.repository.UsageWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class UsageWorkflowTests {
    @Mock UsageRepository repository;
    @Mock MeterClient meters;
    @Mock AlertClient alerts;
    @Mock UsageWriter writer;
    UsageService service;

    @BeforeEach void setup() { service = new UsageService(repository, meters, alerts, writer); }

    UsageRequest request() {
        return new UsageRequest("PHASE2-UNIT", "mtr-1001", Instant.parse("2026-01-01T12:00:00Z"),
                120.0, 10.0, 230.0, 50.0, 0.95);
    }

    Usage stored() {
        return new Usage("PHASE2-UNIT", "MTR-1001", request().timestamp(), 120, 10, 230, 50, 0.95);
    }

    @Test void validatesMeterAndCommitsBeforeAlertEvaluation() {
        when(meters.requireMeterId("mtr-1001")).thenReturn("MTR-1001");
        when(repository.findById("PHASE2-UNIT")).thenReturn(Optional.empty());
        when(writer.insert(any())).thenAnswer(call -> call.getArgument(0));
        when(alerts.evaluate("PHASE2-UNIT")).thenReturn(List.of("ALT-UNIT"));
        var result = service.ingest(request());
        assertThat(result.alertEvaluation()).isEqualTo("COMPLETED");
        assertThat(result.reading().getMeterId()).isEqualTo("MTR-1001");
        assertThat(result.replayed()).isFalse();
        var order = inOrder(meters, writer, alerts);
        order.verify(meters).requireMeterId("mtr-1001");
        order.verify(writer).insert(any());
        order.verify(alerts).evaluate("PHASE2-UNIT");
    }

    @Test void missingOrUnavailableMeterDoesNotSaveOrEvaluate() {
        when(meters.requireMeterId(any())).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.ingest(request())).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode().value()).isEqualTo(404));
        verifyNoInteractions(writer, alerts);
    }

    @Test void alertFailureKeepsTheCommittedReadingAndReportsPending() {
        when(meters.requireMeterId(any())).thenReturn("MTR-1001");
        when(repository.findById(any())).thenReturn(Optional.empty());
        when(writer.insert(any())).thenAnswer(call -> call.getArgument(0));
        when(alerts.evaluate(any())).thenThrow(new ResourceAccessException("Isolated outage"));
        var result = service.ingest(request());
        assertThat(result.alertEvaluation()).isEqualTo("PENDING");
        assertThat(result.reading().getId()).isEqualTo("PHASE2-UNIT");
        verify(writer).insert(any());
    }

    @Test void identicalIdReplaysWithoutAnotherInsert() {
        when(meters.requireMeterId(any())).thenReturn("MTR-1001");
        when(repository.findById(any())).thenReturn(Optional.of(stored()));
        when(alerts.evaluate(any())).thenReturn(List.of("ALT-UNIT"));
        assertThat(service.ingest(request()).replayed()).isTrue();
        verifyNoInteractions(writer);
    }

    @Test void conflictingIdNeverOverwritesStoredData() {
        when(meters.requireMeterId(any())).thenReturn("MTR-1001");
        Usage other = stored();
        other.setPowerKw(99);
        when(repository.findById(any())).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.ingest(request())).isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode().value()).isEqualTo(409));
        verifyNoInteractions(writer, alerts);
        assertThat(other.getPowerKw()).isEqualTo(99);
    }

    @Test void retryUsesStoredReadingAndDoesNotAddUsage() {
        when(repository.findById(any())).thenReturn(Optional.of(stored()));
        when(alerts.evaluate(any())).thenReturn(List.of("ALT-UNIT"));
        assertThat(service.retryEvaluation("PHASE2-UNIT").alertIds()).containsExactly("ALT-UNIT");
        verifyNoInteractions(writer, meters);
    }

    @Test void reportAggregatesOnlyRepositoryResultsWithoutFakeSamples() {
        when(meters.verifyMeterExists(any())).thenReturn(true);
        Instant from = request().timestamp();
        Instant to = from.plusSeconds(300);
        when(repository.findReadings("MTR-1001", from, to)).thenReturn(List.of(
                stored(), new Usage("PHASE2-UNIT-2", "MTR-1001", to, 80, 5, 232, 50, 0.98)));
        var report = service.getUsageReport("MTR-1001", from, to);
        assertThat(report.summary().readingCount()).isEqualTo(2);
        assertThat(report.summary().totalEnergy()).isEqualTo(15);
        assertThat(report.summary().averagePower()).isEqualTo(100);
        assertThat(report.summary().currentPower()).isEqualTo(80);
        assertThat(report.summary().peakPower()).isEqualTo(120);
        assertThat(report.summary().averageVoltage()).isEqualTo(231);
    }

    @Test void reversedRangeIs400WithoutCallingMeter() {
        assertThatThrownBy(() -> service.getUsageReport("MTR-1001", Instant.MAX, Instant.MIN))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(400));
        verifyNoInteractions(meters);
    }

    @Test void emptyReportContainsNoReadings() {
        when(meters.verifyMeterExists(any())).thenReturn(true);
        when(repository.findReadings(any(), any(), any())).thenReturn(List.of());
        var report = service.getUsageReport("MTR-1001", null, null);
        assertThat(report.readings()).isEmpty();
        assertThat(report.summary().readingCount()).isZero();
        assertThat(report.summary().totalEnergy()).isZero();
    }
}

