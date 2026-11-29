package com.gridpulse.usageservice.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;
import java.util.function.ToDoubleFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.client.RestClientException;
import com.gridpulse.usageservice.client.AlertClient;
import com.gridpulse.usageservice.model.UsageRequest;
import com.gridpulse.usageservice.model.UsageReport;
import com.gridpulse.usageservice.model.UsageIngestionResult;
import com.gridpulse.usageservice.repository.UsageWriter;

import org.springframework.boot.CommandLineRunner;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.gridpulse.usageservice.client.MeterClient;
import com.gridpulse.usageservice.model.Usage;
import com.gridpulse.usageservice.model.UsageSummary;
import com.gridpulse.usageservice.repository.UsageRepository;

@Service
public class UsageService implements CommandLineRunner {

	private final UsageRepository usageRepository;
	private final MeterClient meterClient;
	private final AlertClient alertClient;
	private final UsageWriter usageWriter;
	private static final Logger LOG = LoggerFactory.getLogger(UsageService.class);

	public UsageService(UsageRepository usageRepository, MeterClient meterClient, AlertClient alertClient, UsageWriter usageWriter) {
		this.usageRepository = usageRepository;
		this.meterClient = meterClient;
		this.alertClient = alertClient;
		this.usageWriter = usageWriter;
	}

	@Override
	public void run(String... args) {
		if (usageRepository.count() == 0) {
			usageRepository.saveAll(List.of(
					// MTR-1001 readings
					new Usage("USG-1001-1", "MTR-1001", Instant.parse("2026-09-20T12:00:00Z"), 175.5, 14.6, 230.1, 50.01, 0.95),
					new Usage("USG-1001-2", "MTR-1001", Instant.parse("2026-09-20T12:05:00Z"), 180.2, 15.0, 230.4, 49.99, 0.96),
					new Usage("USG-1001-3", "MTR-1001", Instant.parse("2026-09-20T12:10:00Z"), 188.0, 15.7, 229.8, 50.00, 0.94),
					new Usage("USG-1001-4", "MTR-1001", Instant.parse("2026-09-20T12:15:00Z"), 185.3, 15.4, 230.2, 49.98, 0.95),
					new Usage("USG-1001-5", "MTR-1001", Instant.parse("2026-09-20T12:20:00Z"), 182.4, 15.2, 230.6, 49.98, 0.96),

					// MTR-1002 readings
					new Usage("USG-1002-1", "MTR-1002", Instant.parse("2026-09-20T12:00:00Z"), 92.4, 7.7, 228.1, 49.90, 0.91),
					new Usage("USG-1002-2", "MTR-1002", Instant.parse("2026-09-20T12:05:00Z"), 98.1, 8.2, 228.5, 49.93, 0.92),
					new Usage("USG-1002-3", "MTR-1002", Instant.parse("2026-09-20T12:10:00Z"), 105.6, 8.8, 227.9, 49.88, 0.89),
					new Usage("USG-1002-4", "MTR-1002", Instant.parse("2026-09-20T12:15:00Z"), 101.2, 8.4, 228.4, 49.92, 0.90),
					new Usage("USG-1002-5", "MTR-1002", Instant.parse("2026-09-20T12:20:00Z"), 96.8, 8.1, 228.9, 49.91, 0.91),

					// MTR-1003 readings
					new Usage("USG-1003-1", "MTR-1003", Instant.parse("2026-09-20T12:00:00Z"), 70.1, 5.8, 231.0, 50.01, 0.98),
					new Usage("USG-1003-2", "MTR-1003", Instant.parse("2026-09-20T12:10:00Z"), 76.5, 6.4, 231.5, 50.03, 0.97),
					new Usage("USG-1003-3", "MTR-1003", Instant.parse("2026-09-20T12:20:00Z"), 74.3, 6.2, 231.2, 50.02, 0.98),

					// MTR-1004 readings
					new Usage("USG-1004-1", "MTR-1004", Instant.parse("2026-09-20T11:50:00Z"), 12.0, 1.0, 220.0, 49.50, 0.85),
					new Usage("USG-1004-2", "MTR-1004", Instant.parse("2026-09-20T11:55:00Z"), 0.0, 0.0, 0.0, 0.0, 0.0)
			));
		}
	}

	public List<Usage> getAllUsage() {
		return usageRepository.findAll();
	}

	public List<Usage> getUsageByMeterId(String meterId) {
		validateMeterExists(meterId);
		return usageRepository.findByMeterIdIgnoreCaseOrderByTimestampAsc(meterId);
	}

	public UsageSummary getUsageSummaryByMeterId(String meterId) {
		return getUsageReport(meterId, null, null).summary();
	}

    public Usage getReading(String id) {
        return usageRepository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Usage reading not found: " + id));
    }

    public UsageReport getUsageReport(String meterId, Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must be earlier than or equal to to");
        }
        validateMeterExists(meterId);
        List<Usage> readings = usageRepository.findReadings(meterId, from, to);
        return new UsageReport(meterId, from, to, summarize(meterId, readings), readings);
    }

    public UsageIngestionResult ingest(UsageRequest request) {
        String meterId = meterClient.requireMeterId(request.meterId());
        Usage proposed = new Usage(request.id(), meterId, request.timestamp().truncatedTo(ChronoUnit.MICROS),
                request.powerKw(), request.energyKwh(), request.voltage(), request.frequency(), request.powerFactor());
        Usage stored = usageRepository.findById(request.id()).orElse(null);
        boolean replayed = stored != null;
        if (stored == null) {
            try {
                stored = usageWriter.insert(proposed);
            } catch (DataIntegrityViolationException conflict) {
                stored = usageRepository.findById(request.id()).orElseThrow(() -> conflict);
                replayed = true;
            }
        }
        if (!sameReading(stored, proposed)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Reading ID already belongs to different data");
        }
        return evaluate(stored, replayed);
    }

    public UsageIngestionResult retryEvaluation(String id) {
        return evaluate(getReading(id), true);
    }

    private UsageIngestionResult evaluate(Usage reading, boolean replayed) {
        try {
            List<String> alertIds = alertClient.evaluate(reading.getId());
            return new UsageIngestionResult(reading, "COMPLETED", alertIds, replayed,
                    replayed ? "Stored reading evaluated again without adding usage" : "Reading saved and evaluated");
        } catch (RestClientException exception) {
            LOG.warn("Alert evaluation pending for stored reading {}", reading.getId());
            return new UsageIngestionResult(reading, "PENDING", List.of(), replayed,
                    "Reading saved. Retry POST /api/usage/" + reading.getId() + "/evaluate when Alert is available");
        }
    }

    private boolean sameReading(Usage left, Usage right) {
        return left.getMeterId().equalsIgnoreCase(right.getMeterId())
                && left.getTimestamp().equals(right.getTimestamp())
                && left.getPowerKw() == right.getPowerKw()
                && left.getEnergyKwh() == right.getEnergyKwh()
                && left.getVoltage() == right.getVoltage()
                && left.getFrequency() == right.getFrequency()
                && left.getPowerFactor() == right.getPowerFactor();
    }

    private UsageSummary summarize(String meterId, List<Usage> readings) {

		if (readings.isEmpty()) {
			return new UsageSummary(meterId, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0);
		}

		double currentPower = readings.get(readings.size() - 1).getPowerKw();
		double averagePower = average(readings, Usage::getPowerKw);
		double peakPower = round(readings.stream().mapToDouble(Usage::getPowerKw).max().orElse(0.0));
		double totalEnergy = sum(readings, Usage::getEnergyKwh).setScale(2, RoundingMode.HALF_UP).doubleValue();
		double averageVoltage = average(readings, Usage::getVoltage);
		double averageFrequency = average(readings, Usage::getFrequency);
		long readingCount = readings.size();

		return new UsageSummary(
				meterId,
				currentPower,
				averagePower,
				peakPower,
				totalEnergy,
				averageVoltage,
				averageFrequency,
				readingCount);
	}

	private void validateMeterExists(String meterId) {
		boolean exists = meterClient.verifyMeterExists(meterId);
		if (!exists) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter not found: " + meterId);
		}
	}

	private double round(double value) {
		return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
	}

    private BigDecimal sum(List<Usage> readings, ToDoubleFunction<Usage> metric) {
        return readings.stream().map(reading -> BigDecimal.valueOf(metric.applyAsDouble(reading)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private double average(List<Usage> readings, ToDoubleFunction<Usage> metric) {
        return sum(readings, metric).divide(BigDecimal.valueOf(readings.size()), 2, RoundingMode.HALF_UP).doubleValue();
    }
}
