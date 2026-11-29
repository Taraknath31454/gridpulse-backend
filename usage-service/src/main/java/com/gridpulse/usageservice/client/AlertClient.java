package com.gridpulse.usageservice.client;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.RestClientException;

@Component
public class AlertClient {
    private final RestTemplate restTemplate;

    public AlertClient(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public List<String> evaluate(String readingId) {
        Evaluation result = restTemplate.postForObject("http://ALERT-SERVICE/alerts/evaluate",
                Map.of("readingId", readingId), Evaluation.class);
        if (result == null || !readingId.equals(result.readingId()) || result.alertIds() == null) {
            throw new RestClientException("Alert service returned an invalid evaluation response");
        }
        return List.copyOf(result.alertIds());
    }

    public record Evaluation(String readingId, List<String> alertIds) {
    }
}

