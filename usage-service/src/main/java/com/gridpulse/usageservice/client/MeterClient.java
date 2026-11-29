package com.gridpulse.usageservice.client;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

@Component
public class MeterClient {

	private final RestTemplate restTemplate;

	public MeterClient(RestTemplate restTemplate) {
		this.restTemplate = restTemplate;
	}

	public boolean verifyMeterExists(String meterId) {
		try {
			ResponseEntity<String> response = restTemplate.getForEntity(
					"http://METER-SERVICE/meters/{id}", String.class, meterId);
			return response.getStatusCode().is2xxSuccessful();
		} catch (HttpClientErrorException.NotFound ex) {
			return false;
		} catch (RestClientResponseException ex) {
			if (ex.getStatusCode().value() == 404) {
				return false;
			}
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Downstream service rejected the request", ex);
		} catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Downstream service unavailable", ex);
		}
	}

    public String requireMeterId(String meterId) {
        try {
            MeterInfo meter = restTemplate.getForObject("http://METER-SERVICE/meters/{id}", MeterInfo.class, meterId);
            if (meter == null || meter.id() == null || meter.id().isBlank()
                    || !meter.id().equalsIgnoreCase(meterId)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Meter service returned invalid meter information");
            }
            return meter.id();
        } catch (HttpClientErrorException.NotFound exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Meter not found: " + meterId);
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Meter service rejected validation", exception);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Meter service unavailable", exception);
        }
    }
}

