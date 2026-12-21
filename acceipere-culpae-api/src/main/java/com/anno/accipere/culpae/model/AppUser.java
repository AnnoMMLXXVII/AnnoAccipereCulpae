package com.anno.accipere.culpae.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * An account. The id is a random UUID (not a counter) so ids reveal nothing
 * about how many users exist. The email is stored lower-cased and is unique.
 * <p>
 * The password hash is only set once the email address is verified: the hash
 * waits on the verification token until then (see {@link EmailToken}).
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "APP_USER")
public class AppUser {

	@Id
	@Column(name = "ID", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "EMAIL", nullable = false, unique = true, length = 254)
	private String email;

	@Column(name = "EMAIL_VERIFIED_AT")
	private Instant emailVerifiedAt;

	/** Argon2id hash (encoded with its own salt and parameters). Null until verified. */
	@Column(name = "PASSWORD_HASH", length = 255)
	private String passwordHash;

	@Column(name = "CREATED_AT", nullable = false, updatable = false)
	private Instant createdAt;

	/**
	 * Random, opaque WebAuthn user handle (base64url of 32 random bytes), given to
	 * authenticators instead of the email or database id. Created with the first passkey.
	 */
	@Column(name = "WEBAUTHN_USER_HANDLE", unique = true, length = 64)
	private String webauthnUserHandle;

	/** Set to block sign-in without deleting the account or its data. */
	@Column(name = "DISABLED_AT")
	private Instant disabledAt;

	/** Verified and not disabled: may sign in with a passkey. */
	public boolean isActive() {
		return emailVerifiedAt != null && disabledAt == null;
	}

	public boolean canSignIn() {
		return emailVerifiedAt != null && disabledAt == null && passwordHash != null;
	}
}
