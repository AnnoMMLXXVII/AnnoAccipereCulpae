package com.anno.accipere.culpae.auth;

import java.time.Clock;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Slows down password guessing and sign-up spam. Counts attempts per key (an
 * IP address, or an email address) in a fixed window and refuses once the
 * limit is reached, until the window ends.
 * <p>
 * In memory, so limits reset on restart and are per server instance. That is
 * enough for one instance; several instances would need a shared store.
 */
@Component
public class LoginThrottle {

	/** Caps memory. When full of live windows, new keys are refused (fail closed). */
	private static final int MAX_KEYS = 100_000;

	private final Clock clock;
	private final Duration window;
	private final Map<String, Window> counters = new ConcurrentHashMap<>();

	@org.springframework.beans.factory.annotation.Autowired
	public LoginThrottle(@Value("${app.auth.throttle-window:PT15M}") Duration window) {
		this(Clock.systemUTC(), window);
	}

	LoginThrottle(Clock clock, Duration window) {
		this.clock = clock;
		this.window = window;
	}

	private record Window(long startMillis, int count) {
	}

	/** True if the key has already used up its attempts in this window. */
	public boolean isBlocked(String key, int limit) {
		Window w = counters.get(key);
		if (w == null && counters.size() >= MAX_KEYS) {
			sweep();
			// Fail closed: under a flood of new keys, refuse rather than stop counting.
			return counters.size() >= MAX_KEYS;
		}
		return w != null && !expired(w) && w.count() >= limit;
	}

	/** Counts one attempt against the key. */
	public void record(String key) {
		if (counters.size() >= MAX_KEYS && !counters.containsKey(key)) {
			sweep();
			if (counters.size() >= MAX_KEYS) {
				return;
			}
		}
		long now = clock.millis();
		counters.compute(key, (k, w) -> (w == null || expired(w)) ? new Window(now, 1) : new Window(w.startMillis(), w.count() + 1));
	}

	/** Forgets the key (after a successful sign-in). */
	public void reset(String key) {
		counters.remove(key);
	}

	/** Forgets every counter. For tests. */
	void clearAll() {
		counters.clear();
	}

	private boolean expired(Window w) {
		return clock.millis() - w.startMillis() >= window.toMillis();
	}

	private void sweep() {
		for (Iterator<Window> it = counters.values().iterator(); it.hasNext();) {
			if (expired(it.next())) {
				it.remove();
			}
		}
	}
}
