package com.anno.accipere.culpae.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A single-use link token sent by email. Only the SHA-256 of the token is
 * stored, so a database leak does not give working links.
 * <p>
 * A verification token carries the password chosen at sign-up. The password
 * only becomes the account's password when that exact token is used, so
 * someone who signs up again with another person's address cannot plant their
 * own password: their token is mailed to the real owner, not to them.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "EMAIL_TOKEN")
public class EmailToken {

	public enum Purpose {
		VERIFY_EMAIL
	}

	@Id
	@Column(name = "ID", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "USER_ID", nullable = false, updatable = false)
	private UUID userId;

	@Column(name = "TOKEN_HASH", nullable = false, unique = true, length = 64)
	private String tokenHash;

	@Enumerated(EnumType.STRING)
	@Column(name = "PURPOSE", nullable = false, length = 32)
	private Purpose purpose;

	@Column(name = "PENDING_PASSWORD_HASH", length = 255)
	private String pendingPasswordHash;

	@Column(name = "CREATED_AT", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "EXPIRES_AT", nullable = false)
	private Instant expiresAt;

	@Column(name = "USED_AT")
	private Instant usedAt;
}
