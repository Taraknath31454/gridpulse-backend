package com.gridpulse.alertservice.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gridpulse.testing.JwtTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.Environment;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityTests extends JwtTestSupport {
    @LocalServerPort int port;
    @Autowired Environment environment;

    @Test
    void directBackendRejectsMissingAndMalformedTokens() throws Exception {
        assertThat(send(port, "GET", "/alerts", null, null).statusCode()).isEqualTo(401);
        assertThat(send(port, "GET", "/alerts", randomValue(), null).statusCode()).isEqualTo(401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "ADMIN"})
    void configuredRolesCanRead(String role) throws Exception {
        assertThat(send(port, "GET", "/alerts", token(role), null).statusCode()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "wrong-issuer", "missing-issuer", "missing-expiration", "missing-issued-at", "future-issued-at", "future-not-before", "missing-subject", "blank-subject", "missing-role", "unknown-role", "wrong-signature", "wrong-algorithm"})
    void invalidTokensAreRejected(String variant) throws Exception {
        String role = variant.equals("unknown-role") ? "OPERATOR" : "USER";
        assertThat(send(port, "GET", "/alerts", token(role, variant), null).statusCode()).isEqualTo(401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void userCannotManage(String method) throws Exception {
        assertThat(send(port, method, "/alerts/PHASE1-NO-SUCH/resolve", token("USER"), "{}").statusCode()).isEqualTo(403);
    }

    @Test
    void adminPassesTheManagementSecurityBoundary() throws Exception {
        assertThat(send(port, "POST", "/alerts/PHASE1-NO-SUCH/resolve", token("ADMIN"), "{}").statusCode()).isEqualTo(404);
    }

    @Test
    void h2ConsoleIsNotPublicAndTestsUseMemoryOnly() throws Exception {
        assertThat(environment.getProperty("spring.datasource.url")).startsWith("jdbc:h2:mem:");
        assertThat(send(port, "GET", "/h2-console/", null, null).statusCode()).isEqualTo(401);
        assertThat(send(port, "GET", "/h2-console/", token("USER"), null).statusCode()).isEqualTo(403);
    }

    @Test
    void weakOrBlankSigningConfigurationFailsClosed() {
        assertThatThrownBy(() -> SecurityConfig.signingKey("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SecurityConfig.signingKey("short")).isInstanceOf(IllegalArgumentException.class);
    }
}

