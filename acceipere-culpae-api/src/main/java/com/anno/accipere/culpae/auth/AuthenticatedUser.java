package com.anno.accipere.culpae.auth;

import java.io.Serializable;
import java.util.UUID;

/**
 * What the session remembers about the signed-in user. Kept tiny on purpose:
 * no password hash or other secrets are ever stored in the session.
 */
public record AuthenticatedUser(UUID id, String email) implements Serializable {
}
