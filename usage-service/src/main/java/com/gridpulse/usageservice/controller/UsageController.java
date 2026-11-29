package com.gridpulse.usageservice.controller;

import java.util.List;
import java.time.Instant;
import java.net.URI;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import com.gridpulse.usageservice.model.UsageRequest;
import com.gridpulse.usageservice.model.UsageReport;
import com.gridpulse.usageservice.model.UsageIngestionResult;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.gridpulse.usageservice.model.Usage;
import com.gridpulse.usageservice.model.UsageSummary;
import com.gridpulse.usageservice.service.UsageService;

@RestController
@RequestMapping("/usage")
public class UsageController {

	private final UsageService usageService;

	public UsageController(UsageService usageService) {
		this.usageService = usageService;
	}

	@GetMapping
	public List<Usage> getAllUsage() {
		return usageService.getAllUsage();
	}

	@GetMapping("/meter/{meterId}")
	public List<Usage> getUsageByMeter(@PathVariable String meterId) {
		return usageService.getUsageByMeterId(meterId);
	}

	@GetMapping("/meter/{meterId}/summary")
	public UsageSummary getUsageSummary(@PathVariable String meterId,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
		return usageService.getUsageReport(meterId, from, to).summary();
	}

    @GetMapping("/{id}")
    public Usage getReading(@PathVariable String id) {
        return usageService.getReading(id);
    }

    @GetMapping("/meter/{meterId}/report")
    public UsageReport getReport(@PathVariable String meterId,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to) {
        return usageService.getUsageReport(meterId, from, to);
    }

    @PostMapping
    public ResponseEntity<UsageIngestionResult> ingest(@Valid @RequestBody UsageRequest request) {
        UsageIngestionResult result = usageService.ingest(request);
        int status = result.alertEvaluation().equals("PENDING") ? 202 : result.replayed() ? 200 : 201;
        return ResponseEntity.status(status).location(URI.create("/api/usage/" + result.reading().getId())).body(result);
    }

    @PostMapping("/{id}/evaluate")
    public ResponseEntity<UsageIngestionResult> retryEvaluation(@PathVariable String id) {
        UsageIngestionResult result = usageService.retryEvaluation(id);
        return ResponseEntity.status(result.alertEvaluation().equals("PENDING") ? 202 : 200).body(result);
    }
}

