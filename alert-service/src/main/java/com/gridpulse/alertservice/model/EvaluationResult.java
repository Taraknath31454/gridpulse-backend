package com.gridpulse.alertservice.model;

import java.util.List;

public record EvaluationResult(String readingId, List<String> alertIds) {
}

