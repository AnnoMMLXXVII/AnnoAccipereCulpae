package com.anno.accipere.culpae.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class LoginThrottleTest {

	static class MovableClock extends Clock {
		Instant now = Instant.parse("2026-01-01T00:00:00Z");

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@Test
	void blocksAtTheLimitAndResetsAfterTheWindow() {
		MovableClock clock = new MovableClock();
		LoginThrottle t = new LoginThrottle(clock, Duration.ofMinutes(15));
		for (int i = 0; i < 3; i++) {
			assertThat(t.isBlocked("k", 3)).isFalse();
			t.record("k");
		}
		assertThat(t.isBlocked("k", 3)).isTrue();
		assertThat(t.isBlocked("other", 3)).isFalse();
		clock.now = clock.now.plus(Duration.ofMinutes(15));
		assertThat(t.isBlocked("k", 3)).isFalse();
	}
}
