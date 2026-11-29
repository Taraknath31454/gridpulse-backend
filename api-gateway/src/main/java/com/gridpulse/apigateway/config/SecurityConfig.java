package com.gridpulse.apigateway.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.Arrays;
import java.util.List;


import org.springframework.http.HttpHeaders;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {

	@Bean
	CorsWebFilter corsWebFilter() {
		CorsConfiguration config = new CorsConfiguration();
		config.setAllowedOrigins(List.of("http://localhost:3000"));
		config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
		config.setAllowedHeaders(Arrays.asList(
				HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, HttpHeaders.ACCEPT));
		config.setAllowCredentials(false);
		config.setMaxAge(3600L);
		config.setExposedHeaders(List.of("X-GridPulse-Instance"));

		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return new CorsWebFilter(source);
	}

	@Bean
	SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
		return http
				.csrf(ServerHttpSecurity.CsrfSpec::disable)
				.securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
				.httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
				.formLogin(ServerHttpSecurity.FormLoginSpec::disable)
				.logout(ServerHttpSecurity.LogoutSpec::disable)
				.authorizeExchange(exchanges -> exchanges
						.pathMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
						.pathMatchers(HttpMethod.OPTIONS).permitAll()
						.pathMatchers(HttpMethod.GET, "/api/meters", "/api/meters/**", "/api/usage", "/api/usage/**", "/api/alerts", "/api/alerts/**", "/api/anomalies", "/api/anomalies/**").hasAnyRole("USER", "ADMIN")
						.pathMatchers(HttpMethod.HEAD, "/api/meters", "/api/meters/**", "/api/usage", "/api/usage/**", "/api/alerts", "/api/alerts/**", "/api/anomalies", "/api/anomalies/**").hasAnyRole("USER", "ADMIN")
						.pathMatchers(HttpMethod.POST, "/api/meters", "/api/meters/**", "/api/usage", "/api/usage/**", "/api/alerts", "/api/alerts/**", "/api/anomalies", "/api/anomalies/**").hasRole("ADMIN")
						.pathMatchers(HttpMethod.PUT, "/api/meters", "/api/meters/**", "/api/usage", "/api/usage/**", "/api/alerts", "/api/alerts/**", "/api/anomalies", "/api/anomalies/**").hasRole("ADMIN")
						.pathMatchers(HttpMethod.PATCH, "/api/meters", "/api/meters/**", "/api/usage", "/api/usage/**", "/api/alerts", "/api/alerts/**", "/api/anomalies", "/api/anomalies/**").hasRole("ADMIN")
						.pathMatchers(HttpMethod.DELETE, "/api/meters", "/api/meters/**", "/api/usage", "/api/usage/**", "/api/alerts", "/api/alerts/**", "/api/anomalies", "/api/anomalies/**").hasRole("ADMIN")
						.anyExchange().denyAll())
				.oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt ->
						jwt.jwtAuthenticationConverter(new ReactiveJwtAuthenticationConverterAdapter(authenticationConverter()))))
				.build();
	}

    @Bean
    ReactiveJwtDecoder jwtDecoder(@Value("${gridpulse.jwt.secret}") String secret) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withSecretKey(signingKey(secret))
                .macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(tokenValidator());
        return decoder;
    }

    static SecretKey signingKey(String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank() || bytes.length < 32) {
            throw new IllegalArgumentException("GRIDPULSE_JWT_SECRET must contain at least 32 UTF-8 bytes");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    static OAuth2TokenValidator<Jwt> tokenValidator() {
        OAuth2TokenValidator<Jwt> requiredClaims = jwt -> {
            Object subject = jwt.getClaims().get("sub");
            Object role = jwt.getClaims().get("role");
            boolean valid = subject instanceof String name && !name.isBlank()
                    && ("USER".equals(role) || "ADMIN".equals(role))
                    && jwt.getExpiresAt() != null && jwt.getIssuedAt() != null
                    && jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
                    && !jwt.getIssuedAt().isAfter(Instant.now().plusSeconds(30));
            return valid ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token",
                            "Required JWT claims are missing or invalid", null));
        };
        return new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(Duration.ZERO),
                new JwtIssuerValidator("gridpulse-auth-service"), requiredClaims);
    }

    static JwtAuthenticationConverter authenticationConverter() {
        JwtGrantedAuthoritiesConverter roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("role");
        roles.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
