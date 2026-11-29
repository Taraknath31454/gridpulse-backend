package com.gridpulse.authservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "eureka.client.enabled=false")
class AuthServiceApplicationTests extends com.gridpulse.testing.JwtTestSupport {

	@Test
	void contextLoads() {
	}
}
