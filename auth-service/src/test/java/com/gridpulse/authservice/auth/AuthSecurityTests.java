package com.gridpulse.authservice.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gridpulse.testing.JwtTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthSecurityTests extends JwtTestSupport {
    @LocalServerPort int port;
    @Autowired JwtService jwtService;

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "USER"})
    void configuredLegacyUsernamesReceiveNewRoles(String role) throws Exception {
        String username = role.equals("ADMIN") ? "operator" : "analyst";
        String password = role.equals("ADMIN") ? ADMIN_PASSWORD : USER_PASSWORD;
        var response = send(port, "POST", "/auth/login", null,
                "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(response.body(), "$.role")).isEqualTo(role);
        assertThat(JsonPath.<String>read(response.body(), "$.tokenType")).isEqualTo("Bearer");
        String jwt = JsonPath.read(response.body(), "$.token");
        // Decode only in memory. Never include credential or token values in assertion messages.
        String payload = new String(java.util.Base64.getUrlDecoder().decode(jwt.split("\\.")[1]),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(JsonPath.<String>read(payload, "$.iss")).isEqualTo("gridpulse-auth-service");
        assertThat(JsonPath.<String>read(payload, "$.sub")).isEqualTo(username);
        long issuedAt = JsonPath.<Number>read(payload, "$.iat").longValue();
        long expiresAt = JsonPath.<Number>read(payload, "$.exp").longValue();
        assertThat(expiresAt - issuedAt).isEqualTo(3600);
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    @Test void wrongOrMissingCredentialsReturn401() throws Exception {
        assertThat(send(port, "GET", "/auth/login", null, null).statusCode()).isEqualTo(401);
        assertThat(send(port, "POST", "/auth/login", null,
                "{\"username\":\"operator\",\"password\":\"" + randomValue() + "\"}").statusCode()).isEqualTo(401);
        assertThat(send(port, "POST", "/auth/login", null, "{}").statusCode()).isEqualTo(401);
    }

    @Test void tokenLifetimeConfigurationIsBounded() {
        assertThatThrownBy(() -> new JwtService(null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtService(null, 86401)).isInstanceOf(IllegalArgumentException.class);
    }
}

