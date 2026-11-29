package com.gridpulse.usageservice.model;

import java.time.Instant;
import java.util.List;

public record UsageReport(String meterId, Instant from, Instant to, UsageSummary summary, List<Usage> readings) {
}

