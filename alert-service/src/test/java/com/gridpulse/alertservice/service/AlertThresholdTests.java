package com.gridpulse.alertservice.service;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.List;
import com.gridpulse.alertservice.model.Alert;
import com.gridpulse.alertservice.model.StoredUsageReading;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.server.ResponseStatusException;

class AlertThresholdTests {
    private final AlertThresholds rules = new AlertThresholds(100, 207, 253, 49, 51, 0.9);

    StoredUsageReading reading(double power, double voltage, double frequency, double factor) {
        return new StoredUsageReading("PHASE2-RULE", "MTR-1001", Instant.parse("2026-01-01T12:00:00Z"),
                power, 10, voltage, frequency, factor);
    }

    @Test void normalAndBoundaryReadingsCreateNoAlerts() {
        assertThat(rules.evaluate(reading(100, 207, 49, 0.9))).isEmpty();
        assertThat(rules.evaluate(reading(20, 253, 51, 1))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"101,230,50,0.95,OVERLOAD_WARNING", "20,206,50,0.95,VOLTAGE_SAG",
            "20,254,50,0.95,VOLTAGE_SURGE", "20,230,48.9,0.95,FREQUENCY_LOW",
            "20,230,51.1,0.95,FREQUENCY_HIGH", "20,230,50,0.89,POWER_FACTOR_WARNING"})
    void eachDefinedRuleUsesMeasuredValues(double power, double voltage, double frequency, double factor, String type) {
        List<Alert> result = rules.evaluate(reading(power, voltage, frequency, factor));
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getType()).isEqualTo(type);
        assertThat(result.get(0).getReadingId()).isEqualTo("PHASE2-RULE");
        assertThat(result.get(0).getTimestamp()).isEqualTo(Instant.parse("2026-01-01T12:00:00Z"));
    }

    @Test void identifiersAreStableAcrossEvaluationRetries() {
        var reading = reading(120, 260, 52, 0.8);
        assertThat(rules.evaluate(reading)).hasSize(4);
        assertThat(rules.evaluate(reading).stream().map(Alert::getId).toList())
                .isEqualTo(rules.evaluate(reading).stream().map(Alert::getId).toList());
    }

    @Test void invalidStoredDataAndBadThresholdsFail() {
        assertThatThrownBy(() -> rules.evaluate(reading(Double.NaN, 230, 50, 0.95)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> new AlertThresholds(0, 207, 253, 49, 51, 0.9))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AlertThresholds(100, 253, 207, 49, 51, 0.9))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AlertThresholds(100, 207, 253, 51, 49, 0.9))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AlertThresholds(100, 207, 253, 49, 51, 2))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

