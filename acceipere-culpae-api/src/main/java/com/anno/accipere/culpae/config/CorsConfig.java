package com.anno.accipere.culpae.config;

import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

import com.anno.accipere.culpae.controller.ExpenseController;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Allows the browser UI (Angular) to call this API from a different origin.
 * <p>
 * Locked down on purpose: only the exact origins listed in
 * {@code app.cors.allowed-origins}, only the HTTP methods the API actually
 * serves, only the Content-Type header, and no cookies/credentials.
 * Wildcard origins are rejected at startup.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

	private final String[] allowedOrigins;

	public CorsConfig(@Value("${app.cors.allowed-origins}") String allowedOrigins) {
		this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
				.map(String::trim)
				.filter(s -> !s.isEmpty())
				.toArray(String[]::new);
		for (String origin : this.allowedOrigins) {
			if (origin.contains("*")) {
				throw new IllegalStateException(
						"Wildcard CORS origins are not allowed: '" + origin + "'. List exact origins instead.");
			}
		}
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/expense/**")
				.allowedOrigins(allowedOrigins)
				.allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE")
				.allowedHeaders("Content-Type")
				.exposedHeaders(ExpenseController.SKIPPED_HEADER)
				.allowCredentials(false)
				.maxAge(3600);
		registry.addMapping("/breakdowns/**")
				.allowedOrigins(allowedOrigins)
				.allowedMethods("GET")
				.allowedHeaders("Content-Type")
				.allowCredentials(false)
				.maxAge(3600);
	}
}
