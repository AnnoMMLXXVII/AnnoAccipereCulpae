package com.anno.accipere.culpae.auth;

/**
 * Sends account emails. No email provider is chosen yet, so the only
 * implementation is {@link LogOnlyMailer} for local development. Production
 * needs a real implementation (for example AWS SES or Postmark); without one
 * the app does not start.
 */
public interface AccountMailer {

	/** The link the user clicks to verify their address. */
	void sendVerification(String email, String token);

	/**
	 * Someone tried to sign up with an address that already has an account.
	 * Tells the owner instead of telling the caller, so sign-up never reveals
	 * which addresses are registered.
	 */
	void sendAlreadyRegistered(String email);

	/** A passkey was added to the account, so the owner notices one they didn't add. */
	void sendPasskeyAdded(String email, String label);
}
