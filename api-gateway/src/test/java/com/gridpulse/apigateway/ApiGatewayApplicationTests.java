package com.gridpulse.apigateway;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "eureka.client.enabled=false")
class ApiGatewayApplicationTests extends com.gridpulse.testing.JwtTestSupport {

	@Test
	void contextLoads() {
	}
}
