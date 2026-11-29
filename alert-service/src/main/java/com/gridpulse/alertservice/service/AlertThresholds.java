package com.gridpulse.alertservice.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.web.server.ResponseStatusException;
import com.gridpulse.alertservice.model.Alert;
import com.gridpulse.alertservice.model.AlertSeverity;
import com.gridpulse.alertservice.model.AlertStatus;
import com.gridpulse.alertservice.model.StoredUsageReading;

@Component
public class AlertThresholds {
    private final double maxPower;
    private final double minVoltage;
    private final double maxVoltage;
    private final double minFrequency;
    private final double maxFrequency;
    private final double minPowerFactor;

    public AlertThresholds(
            @Value("${gridpulse.alert.max-power-kw:100}") double maxPower,
            @Value("${gridpulse.alert.min-voltage:207}") double minVoltage,
            @Value("${gridpulse.alert.max-voltage:253}") double maxVoltage,
            @Value("${gridpulse.alert.min-frequency:49}") double minFrequency,
            @Value("${gridpulse.alert.max-frequency:51}") double maxFrequency,
            @Value("${gridpulse.alert.min-power-factor:0.9}") double minPowerFactor) {
        Assert.isTrue(Double.isFinite(maxPower) && maxPower > 0, "Maximum power must be finite and positive");
        Assert.isTrue(Double.isFinite(minVoltage) && Double.isFinite(maxVoltage)
                && minVoltage >= 0 && maxVoltage > minVoltage, "Invalid voltage thresholds");
        Assert.isTrue(Double.isFinite(minFrequency) && Double.isFinite(maxFrequency)
                && minFrequency >= 0 && maxFrequency > minFrequency, "Invalid frequency thresholds");
        Assert.isTrue(Double.isFinite(minPowerFactor) && minPowerFactor >= 0 && minPowerFactor <= 1,
                "Power factor threshold must be between zero and one");
        this.maxPower = maxPower;
        this.minVoltage = minVoltage;
        this.maxVoltage = maxVoltage;
        this.minFrequency = minFrequency;
        this.maxFrequency = maxFrequency;
        this.minPowerFactor = minPowerFactor;
    }

    public List<Alert> evaluate(StoredUsageReading reading) {
        if (reading == null || reading.id() == null || reading.id().isBlank()
                || reading.meterId() == null || reading.meterId().isBlank() || reading.timestamp() == null
                || !validNumber(reading.powerKw()) || !validNumber(reading.energyKwh())
                || !validNumber(reading.voltage()) || !validNumber(reading.frequency())
                || !validNumber(reading.powerFactor()) || reading.powerFactor() > 1) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Usage returned an invalid stored reading");
        }
        List<Alert> alerts = new ArrayList<>();
        if (reading.powerKw() > maxPower) add(alerts, reading, "OVERLOAD_WARNING", maxPower, reading.powerKw(),
                AlertSeverity.HIGH, "Inspect active loads and balance the feeder.");
        if (reading.voltage() < minVoltage) add(alerts, reading, "VOLTAGE_SAG", minVoltage, reading.voltage(),
                AlertSeverity.HIGH, "Inspect supply voltage and transformer loading.");
        if (reading.voltage() > maxVoltage) add(alerts, reading, "VOLTAGE_SURGE", maxVoltage, reading.voltage(),
                AlertSeverity.HIGH, "Inspect supply voltage and protection settings.");
        if (reading.frequency() < minFrequency) add(alerts, reading, "FREQUENCY_LOW", minFrequency, reading.frequency(),
                AlertSeverity.MEDIUM, "Inspect grid frequency stability.");
        if (reading.frequency() > maxFrequency) add(alerts, reading, "FREQUENCY_HIGH", maxFrequency, reading.frequency(),
                AlertSeverity.MEDIUM, "Inspect grid frequency stability.");
        if (reading.powerFactor() < minPowerFactor) add(alerts, reading, "POWER_FACTOR_WARNING", minPowerFactor,
                reading.powerFactor(), AlertSeverity.MEDIUM, "Inspect reactive loads and power factor correction.");
        return List.copyOf(alerts);
    }

    private static boolean validNumber(double value) {
        return Double.isFinite(value) && value >= 0;
    }

    private static void add(List<Alert> alerts, StoredUsageReading reading, String rule,
            double threshold, double actual, AlertSeverity severity, String action) {
        String id = "ALT-AUTO-" + UUID.nameUUIDFromBytes((reading.id() + "|" + rule).getBytes(StandardCharsets.UTF_8));
        Alert alert = new Alert(id, reading.meterId(), rule, severity,
                rule + ": measured " + actual + ", threshold " + threshold,
                AlertStatus.OPEN, reading.timestamp(), threshold, actual, action);
        alert.setReadingId(reading.id());
        alerts.add(alert);
    }
}

