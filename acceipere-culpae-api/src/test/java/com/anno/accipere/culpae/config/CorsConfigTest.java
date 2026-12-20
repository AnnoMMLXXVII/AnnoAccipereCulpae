package com.anno.accipere.culpae.config;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

@SpringJUnitWebConfig(CorsConfigTest.TestConfig.class)
@TestPropertySource(properties = "app.cors.allowed-origins=http://localhost:4200, https://tracker.example.com")
class CorsConfigTest {

	@Configuration
	@EnableWebMvc
	@Import({ CorsConfig.class, Stub.class })
	static class TestConfig {
	}

	@RestController
	static class Stub {
		@GetMapping("/expense/")
		String expense() { return "[]"; }
		@GetMapping("/breakdowns/")
		String breakdowns() { return "[]"; }
	}

	@Autowired
	private WebApplicationContext context;

	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
	}

	@Test
	void allowedOriginGetsCorsHeaders() throws Exception {
		mvc.perform(options("/expense/")
				.header(HttpHeaders.ORIGIN, "http://localhost:4200")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH"))
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"))
				.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
	}

	@Test
	void unknownOriginIsRejected() throws Exception {
		mvc.perform(options("/expense/")
				.header(HttpHeaders.ORIGIN, "https://evil.example.com")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
				.andExpect(status().isForbidden());
	}

	@Test
	void breakdownsAreReadOnly() throws Exception {
		mvc.perform(options("/breakdowns/")
				.header(HttpHeaders.ORIGIN, "http://localhost:4200")
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH"))
				.andExpect(status().isForbidden());
	}

	@Test
	void wildcardOriginFailsFast() {
		assertThrows(IllegalStateException.class, () -> new CorsConfig("*"));
		assertThrows(IllegalStateException.class, () -> new CorsConfig("https://*.example.com"));
	}
}
