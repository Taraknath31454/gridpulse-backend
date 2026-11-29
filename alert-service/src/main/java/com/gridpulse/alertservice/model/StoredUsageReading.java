package com.gridpulse.alertservice.model;

import java.time.Instant;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record StoredUsageReading(String id, String meterId, Instant timestamp, double powerKw,
        double energyKwh, double voltage, double frequency, double powerFactor) {
}

