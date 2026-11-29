package com.gridpulse.alertservice.client;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.gridpulse.alertservice.model.UsageSummaryDto;
import com.gridpulse.alertservice.model.StoredUsageReading;

@Component
public class UsageClient {

	private final RestTemplate restTemplate;

	public UsageClient(RestTemplate restTemplate) {
		this.restTemplate = restTemplate;
	}

	public Optional<UsageSummaryDto> getUsageSummary(String meterId) {
		try {
			ResponseEntity<UsageSummaryDto> response = restTemplate.getForEntity(
					"http://USAGE-SERVICE/usage/meter/{meterId}/summary",
					UsageSummaryDto.class,
					meterId);

			if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
				return Optional.of(response.getBody());
			}
			return Optional.empty();
		} catch (HttpClientErrorException.NotFound ex) {
			return Optional.empty();
		} catch (RestClientResponseException ex) {
			if (ex.getStatusCode().value() == 404) {
				return Optional.empty();
			}
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Downstream service rejected the request", ex);
		} catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Downstream service unavailable", ex);
		}
	}

    public StoredUsageReading getReading(String id) {
        try {
            StoredUsageReading reading = restTemplate.getForObject("http://USAGE-SERVICE/usage/{id}", StoredUsageReading.class, id);
            if (reading == null || !id.equals(reading.id())) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Usage returned an invalid stored reading");
            }
            return reading;
        } catch (HttpClientErrorException.NotFound exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Stored usage reading not found: " + id);
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Usage rejected the reading lookup", exception);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Usage service unavailable", exception);
        }
    }
}
