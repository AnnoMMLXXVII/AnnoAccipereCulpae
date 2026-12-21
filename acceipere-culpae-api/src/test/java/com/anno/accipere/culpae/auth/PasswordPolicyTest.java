package com.anno.accipere.culpae.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordPolicyTest {

	final PasswordPolicy policy = new PasswordPolicy();

	@Test
	void longPassphrasesPassWithoutCompositionRules() {
		assertThat(policy.problems("correct horse battery staple", "a@example.test")).isEmpty();
		assertThat(policy.problems("ünïcödé pässwörd çhärs ✓", "a@example.test")).isEmpty();
	}

	@Test
	void shortCommonRepetitiveAndEmailBasedAreRejected() {
		assertThat(policy.problems("Sh0rt!pass", null)).isNotEmpty();
		assertThat(policy.problems("aaaaaaaaaaaaaaaaaaaa", null)).isNotEmpty();
		assertThat(policy.problems("qwertyuiopasdfghjkl", null)).isNotEmpty();
		assertThat(policy.problems("myname.smith rocks forever", "myname.smith@example.test")).isNotEmpty();
		assertThat(policy.problems("x".repeat(60) + "abcdefghijklmnopqrstuvwxyz".repeat(3), null)).isNotEmpty();
		assertThat(policy.problems(null, null)).isNotEmpty();
	}
}
