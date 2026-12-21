package com.anno.accipere.culpae.respository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

import com.anno.accipere.culpae.model.PasskeyCredential;

/** Passkeys. Listing and deleting are always per user; sign-in looks up by credential id. */
@org.springframework.stereotype.Repository
public interface PasskeyRepository extends Repository<PasskeyCredential, UUID> {

	List<PasskeyCredential> findByUserIdOrderByCreatedAtAsc(UUID userId);

	Optional<PasskeyCredential> findByIdAndUserId(UUID id, UUID userId);

	Optional<PasskeyCredential> findByCredentialId(String credentialId);

	long countByUserId(UUID userId);

	PasskeyCredential save(PasskeyCredential credential);

	void delete(PasskeyCredential credential);
}
