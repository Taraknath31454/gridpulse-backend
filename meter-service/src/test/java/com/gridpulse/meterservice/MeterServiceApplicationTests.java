package com.gridpulse.meterservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "eureka.client.enabled=false")
class MeterServiceApplicationTests extends com.gridpulse.testing.JwtTestSupport {

	@Test
	void contextLoads() {
	}
}
