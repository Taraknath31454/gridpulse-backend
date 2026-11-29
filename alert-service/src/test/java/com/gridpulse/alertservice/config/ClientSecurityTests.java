package com.gridpulse.alertservice.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.time.Instant;
import java.util.List;
import com.gridpulse.testing.JwtTestSupport;
import com.gridpulse.alertservice.client.UsageClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

class ClientSecurityTests extends JwtTestSupport {
    @AfterEach void clearCaller() { SecurityContextHolder.clearContext(); }

    @Test void internalCallForwardsTheValidatedUserToken() {
        String bearer = token("USER");
        Jwt jwt = Jwt.withTokenValue(bearer).header("alg", "HS256").subject("caller")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).claim("role", "USER").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,
                List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        RestTemplate rest = new ClientConfig().restTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("http://USAGE-SERVICE/usage/meter/MTR-1001/summary"))
                .andExpect(request -> assertThat(("Bearer " + bearer)
                        .equals(request.getHeaders().getFirst("Authorization"))).isTrue())
                .andRespond(withSuccess("{\"meterId\":\"MTR-1001\",\"currentPower\":182.4,\"averagePower\":182.28,"
                        + "\"peakPower\":188.0,\"totalEnergy\":75.9,\"averageVoltage\":230.22,"
                        + "\"averageFrequency\":49.99,\"readingCount\":5}", MediaType.APPLICATION_JSON));
        UsageClient client = new UsageClient(rest);
        assertThat(client.getUsageSummary("MTR-1001")).isPresent();
        server.verify();
    }

    @Test void missingIdentityDoesNotInventAnInternalCredential() {
        RestTemplate rest = new ClientConfig().restTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("http://USAGE-SERVICE/usage/meter/MTR-1001/summary"))
                .andExpect(request -> assertThat(request.getHeaders().getFirst("Authorization") == null).isTrue())
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        UsageClient client = new UsageClient(rest);
        assertThatThrownBy(() -> client.getUsageSummary("MTR-1001"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(502));
        server.verify();
    }

    @Test void networkFailuresRemainErrorsInsteadOfFakeData() {
        RestTemplate rest = new ClientConfig().restTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("http://USAGE-SERVICE/usage/meter/MTR-1001/summary")).andRespond(request -> {
            throw new java.io.IOException("Isolated connection failure");
        });
        UsageClient client = new UsageClient(rest);
        assertThatThrownBy(() -> client.getUsageSummary("MTR-1001"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        error -> assertThat(error.getStatusCode().value()).isEqualTo(503));
    }
}

