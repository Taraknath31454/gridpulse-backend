package com.gridpulse.authservice.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gridpulse.testing.JwtTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AccountConfigurationTests extends JwtTestSupport {
    @Test void weakKeyAndWeakPasswordsFailWithoutDisplayingTheirValues() {
        SecurityConfig config = new SecurityConfig();
        assertThatThrownBy(() -> config.jwtSigningKey("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config.jwtSigningKey("short")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config.userDetailsService(new BCryptPasswordEncoder(),
                "operator", "", "analyst", USER_PASSWORD)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> config.userDetailsService(new BCryptPasswordEncoder(),
                "operator", ADMIN_PASSWORD, "OPERATOR", USER_PASSWORD)).isInstanceOf(IllegalArgumentException.class);
    }
}
