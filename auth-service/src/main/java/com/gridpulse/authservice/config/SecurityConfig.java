package com.gridpulse.authservice.config;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.util.Assert;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

@Configuration
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		return http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
				.authorizeHttpRequests(requests -> requests
						.requestMatchers(HttpMethod.POST, "/auth/login").permitAll()
						.anyRequest().denyAll())
				.httpBasic(basic -> basic.disable())
				.formLogin(form -> form.disable())
				.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

    @Bean
    UserDetailsService userDetailsService(PasswordEncoder passwordEncoder,
            @Value("${gridpulse.accounts.admin.username}") String adminUsername,
            @Value("${gridpulse.accounts.admin.password}") String adminPassword,
            @Value("${gridpulse.accounts.user.username}") String userUsername,
            @Value("${gridpulse.accounts.user.password}") String userPassword) {
        Assert.hasText(adminUsername, "Set GRIDPULSE_ADMIN_USERNAME");
        Assert.hasText(userUsername, "Set GRIDPULSE_USER_USERNAME");
        Assert.isTrue(!adminUsername.equalsIgnoreCase(userUsername), "Account usernames must differ");
        validatePassword(adminPassword);
        validatePassword(userPassword);
        return new InMemoryUserDetailsManager(
                User.withUsername(adminUsername).password(passwordEncoder.encode(adminPassword)).roles("ADMIN").build(),
                User.withUsername(userUsername).password(passwordEncoder.encode(userPassword)).roles("USER").build());
    }

    private static void validatePassword(String password) {
        Assert.isTrue(password != null && !password.isBlank() && password.length() >= 12
                && password.getBytes(StandardCharsets.UTF_8).length <= 72,
                "Account passwords must have at least 12 characters and at most 72 UTF-8 bytes");
    }

	@Bean
	AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
		return configuration.getAuthenticationManager();
	}

	@Bean
	SecretKey jwtSigningKey(@Value("${gridpulse.jwt.secret}") String secret) {
		byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        Assert.isTrue(!secret.isBlank() && bytes.length >= 32,
                "GRIDPULSE_JWT_SECRET must contain at least 32 UTF-8 bytes");
        return new SecretKeySpec(bytes, "HmacSHA256");
	}

	@Bean
	JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
		return NimbusJwtEncoder.withSecretKey(jwtSigningKey)
				.algorithm(MacAlgorithm.HS256)
				.build();
	}
}
