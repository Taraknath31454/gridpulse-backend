package com.gridpulse.testing;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import javax.crypto.spec.SecretKeySpec;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

public abstract class JwtTestSupport {
    protected static final String SECRET = randomValue();
    protected static final String ADMIN_PASSWORD = randomValue();
    protected static final String USER_PASSWORD = randomValue();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public static String randomValue() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry properties) {
        properties.add("debug", () -> false);
        properties.add("logging.level.root", () -> "WARN");
        properties.add("gridpulse.jwt.secret", () -> SECRET);
        properties.add("gridpulse.jwt.expiration-seconds", () -> 3600);
        properties.add("gridpulse.accounts.admin.username", () -> "operator");
        properties.add("gridpulse.accounts.admin.password", () -> ADMIN_PASSWORD);
        properties.add("gridpulse.accounts.user.username", () -> "analyst");
        properties.add("gridpulse.accounts.user.password", () -> USER_PASSWORD);
        properties.add("eureka.client.enabled", () -> false);
    }

    protected static String token(String role) {
        return token(role, "valid");
    }

    protected static String token(String role, String variant) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder();
        if (!variant.equals("missing-issuer")) {
            claims.issuer(variant.equals("wrong-issuer") ? "untrusted-issuer" : "gridpulse-auth-service");
        }
        if (!variant.equals("missing-subject")) claims.subject(variant.equals("blank-subject") ? " " : "security-test");
        if (!variant.equals("missing-role")) claims.claim("role", role);
        if (!variant.equals("missing-issued-at")) {
            claims.issuedAt(variant.equals("expired") ? now.minusSeconds(300)
                    : variant.equals("future-issued-at") ? now.plusSeconds(300) : now.minusSeconds(1));
        }
        if (!variant.equals("missing-expiration")) {
            claims.expiresAt(variant.equals("expired") ? now.minusSeconds(120) : now.plusSeconds(3600));
        }
        if (variant.equals("future-not-before")) claims.notBefore(now.plusSeconds(300));
        MacAlgorithm algorithm = variant.equals("wrong-algorithm") ? MacAlgorithm.HS512 : MacAlgorithm.HS256;
        String key = variant.equals("wrong-signature") || variant.equals("wrong-algorithm") ? randomValue() : SECRET;
        NimbusJwtEncoder encoder = NimbusJwtEncoder.withSecretKey(
                new SecretKeySpec(key.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"))
                .algorithm(algorithm).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(algorithm).build(), claims.build())).getTokenValue();
    }

    protected static HttpResponse<String> send(int port, String method, String path, String bearer, String body)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15)).header("Content-Type", "application/json");
        if (bearer != null) request.header("Authorization", "Bearer " + bearer);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}

