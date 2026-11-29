package com.gridpulse.usageservice.model;

import java.util.List;

public record UsageIngestionResult(Usage reading, String alertEvaluation, List<String> alertIds,
        boolean replayed, String message) {
}

