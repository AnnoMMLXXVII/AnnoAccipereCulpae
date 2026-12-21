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
 * A passkey registered to an account. Holds only public material: the
 * credential id and the public key (inside the attested credential data). The
 * private key never leaves the user's device.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "PASSKEY_CREDENTIAL")
public class PasskeyCredential {

	@Id
	@Column(name = "ID", nullable = false, updatable = false)
	private UUID id;

	@Column(name = "USER_ID", nullable = false, updatable = false)
	private UUID userId;

	/** base64url credential id, as the browser reports it. */
	@Column(name = "CREDENTIAL_ID", nullable = false, unique = true, length = 1400, updatable = false)
	private String credentialId;

	/** AAGUID + credential id + COSE public key, as WebAuthn encodes it. */
	@Column(name = "ATTESTED_CREDENTIAL_DATA", nullable = false, length = 4096, updatable = false)
	private byte[] attestedCredentialData;

	/** Last signature counter seen; a counter that goes backwards suggests a cloned key. */
	@Column(name = "SIGN_COUNT", nullable = false)
	private long signCount;

	/** Comma-separated transports (internal, hybrid, usb...), a hint for the browser. */
	@Column(name = "TRANSPORTS", length = 200)
	private String transports;

	@Column(name = "UV_INITIALIZED", nullable = false)
	private boolean uvInitialized;

	@Column(name = "BACKUP_ELIGIBLE", nullable = false)
	private boolean backupEligible;

	@Column(name = "BACKUP_STATE", nullable = false)
	private boolean backupState;

	@Column(name = "LABEL", nullable = false, length = 60)
	private String label;

	@Column(name = "CREATED_AT", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "LAST_USED_AT")
	private Instant lastUsedAt;
}
