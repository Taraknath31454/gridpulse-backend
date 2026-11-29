package com.gridpulse.apigateway.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
import com.gridpulse.testing.JwtTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewaySecurityTests extends JwtTestSupport {
    private static final AtomicInteger CALLS = new AtomicInteger();
    private static final HttpServer DOWNSTREAM = downstream();
    @LocalServerPort int port;

    private static HttpServer downstream() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                CALLS.incrementAndGet();
                boolean forwarded = exchange.getRequestHeaders().getFirst("Authorization") != null;
                byte[] body = ("{\"path\":\"" + exchange.getRequestURI().getPath()
                        + "\",\"bearerForwarded\":" + forwarded + "}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var stream = exchange.getResponseBody()) { stream.write(body); }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot start isolated test server", exception);
        }
    }

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry properties) {
        String[] paths = {"/api/meters", "/api/auth", "/api/usage", "/api/alerts", "/api/anomalies"};
        for (int index = 0; index < 5; index++) {
            String prefix = "spring.cloud.gateway.server.webflux.routes[" + index + "]";
            String path = paths[index];
            properties.add(prefix + ".id", () -> path);
            properties.add(prefix + ".predicates[0]", () -> "Path=" + path + "," + path + "/**");
            properties.add(prefix + ".filters[0]", () -> "StripPrefix=1");
            properties.add("spring.cloud.gateway.server.webflux.routes[" + index + "].uri",
                    () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        }
    }

    @AfterAll static void stopServer() { DOWNSTREAM.stop(0); }

    @ParameterizedTest
    @ValueSource(strings = {"/api/meters", "/api/usage", "/api/alerts", "/api/anomalies"})
    void missingTokenReturns401WithoutReachingDownstream(String path) throws Exception {
        int before = CALLS.get();
        assertThat(send(port, "GET", path, null, null).statusCode()).isEqualTo(401);
        assertThat(CALLS.get()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "ADMIN"})
    void bothRolesReadAllRoutesAndGatewayPreservesBearer(String role) throws Exception {
        for (String path : new String[]{"/api/meters", "/api/usage", "/api/alerts", "/api/anomalies"}) {
            var response = send(port, "GET", path, token(role), null);
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"path\":\"" + path.substring(4) + "\"", "\"bearerForwarded\":true");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void userWritesReturn403AndAdminWritesReachRoutes(String method) throws Exception {
        int before = CALLS.get();
        assertThat(send(port, method, "/api/meters", token("USER"), "{}").statusCode()).isEqualTo(403);
        assertThat(CALLS.get()).isEqualTo(before);
        assertThat(send(port, method, "/api/meters", token("ADMIN"), "{}").statusCode()).isEqualTo(200);
    }

    @Test void adminUsageIngestionPostReachesUsageRoute() throws Exception {
        var response = send(port, "POST", "/api/usage", token("ADMIN"), "{}");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"path\":\"/usage\"", "\"bearerForwarded\":true");
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "wrong-issuer", "missing-issuer", "missing-expiration", "missing-issued-at", "future-issued-at", "future-not-before", "missing-subject", "blank-subject", "missing-role", "unknown-role", "wrong-signature", "wrong-algorithm"})
    void invalidSecurityClaimsOrSignaturesReturn401(String variant) throws Exception {
        String role = variant.equals("unknown-role") ? "ANALYST" : "USER";
        assertThat(send(port, "GET", "/api/meters", token(role, variant), null).statusCode()).isEqualTo(401);
    }

    @Test void malformedTokenReturns401AndLoginRemainsPublic() throws Exception {
        assertThat(send(port, "GET", "/api/meters", randomValue(), null).statusCode()).isEqualTo(401);
        assertThat(send(port, "POST", "/api/auth/login", null, "{}").statusCode()).isEqualTo(200);
    }

    @Test void weakSigningConfigurationFailsClosed() {
        assertThatThrownBy(() -> SecurityConfig.signingKey("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SecurityConfig.signingKey("short")).isInstanceOf(IllegalArgumentException.class);
    }
}

